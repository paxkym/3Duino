package com.kymissis.threeduino;

import com.fazecast.jSerialComm.SerialPort;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CartridgeSerial implements AutoCloseable {
    public record BinaryBlock(byte[] data, byte[] crc) {}

    private static final long DISCONNECT_DELAY_MILLIS = 5000;
    private static final long RECONNECT_TIMEOUT_MILLIS = 30000;
    private final String portName;
    private SerialPort port;
    private static final Pattern HEX = Pattern.compile("\\b([0-9A-Fa-f]{2})\\b");

    public CartridgeSerial(String portName) {
        this.portName = portName;
        port = SerialPort.getCommPort(portName);
        configure(port);
    }

    public static List<String> availablePorts() {
        List<String> ports = new ArrayList<>();
        for (SerialPort port : SerialPort.getCommPorts()) {
            String path = port.getSystemPortPath();
            if (path == null || path.isBlank()) path = port.getSystemPortName();
            ports.add(path);
        }
        return ports;
    }

    public void open() {
        if (!port.openPort()) {
            throw new IllegalStateException("Could not open " + port.getSystemPortName());
        }
        try {
            Thread.sleep(100);
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                port.readBytes(chunk, chunk.length);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public void close() {
        port.closePort();
    }

    public void reconnect() throws InterruptedException {
        try {
            port.closePort();
            Thread.sleep(DISCONNECT_DELAY_MILLIS);

            long deadline = System.nanoTime() + RECONNECT_TIMEOUT_MILLIS * 1_000_000L;
            do {
                SerialPort candidate = SerialPort.getCommPort(portName);
                configure(candidate);
                if (candidate.openPort()) {
                    port = candidate;
                    Thread.sleep(100);
                    flushInput();
                    return;
                }
                Thread.sleep(500);
            } while (System.nanoTime() < deadline);

            throw new IllegalStateException(
                    "Could not reconnect to serial device " + portName +
                    " within " + RECONNECT_TIMEOUT_MILLIS / 1000 + " seconds");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw exception;
        }
    }

    private static void configure(SerialPort port) {
        port.setBaudRate(1000000);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 100, 100);
    }

    public void flushInput() {
        try {
            Thread.sleep(100);
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                port.readBytes(chunk, chunk.length);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public void sendText(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        if (port.writeBytes(bytes, bytes.length) != bytes.length) {
            throw new IllegalStateException("Could not write complete serial command");
        }
    }

    public void sendCommand(String hexCommand, int responseBytes) {
        String line = hexCommand.replaceAll("\\s", "") + "," + responseBytes + "\r\n";
        port.writeBytes(line.getBytes(StandardCharsets.US_ASCII), line.length());
        if (responseBytes == 0) {
            awaitCommandDone(5000);
        }
    }

    public void sendBinaryCommand(String hexCommand, int responseBytes) {
        if (responseBytes != 512) {
            throw new IllegalArgumentException("Binary cartridge reads must be 512 bytes");
        }
        String line = hexCommand.replaceAll("\\s", "") + ",B" + responseBytes + "\r\n";
        port.writeBytes(line.getBytes(StandardCharsets.US_ASCII), line.length());
    }

    private void awaitCommandDone(long timeoutMillis) {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        while (System.nanoTime() < deadline) {
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                int count = port.readBytes(chunk, chunk.length);
                if (count > 0) output.write(chunk, 0, count);
            }
            if (output.toString(StandardCharsets.US_ASCII).contains("@COMMAND_DONE")) {
                return;
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted waiting for command completion", ex);
            }
        }

        throw new IllegalStateException(
                "Timed out waiting for command completion; received=" +
                output.toString(StandardCharsets.US_ASCII).replace('\r', ' '));
    }

    public byte[] readBlock(long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        while (System.nanoTime() < deadline) {
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                int count = port.readBytes(chunk, chunk.length);
                if (count > 0) {
                    output.write(chunk, 0, count);
                }
            }

            String text = output.toString(StandardCharsets.US_ASCII);
            int begin = text.lastIndexOf("@BLOCK_BEGIN");
            int end = begin >= 0 ? text.indexOf("@BLOCK_END", begin) : -1;
            if (begin >= 0 && end >= 0) {
                String block = text.substring(begin, end);
                int crcEnd = block.indexOf("@CRC_END");
                String dataText = crcEnd >= 0
                        ? block.substring(crcEnd + "@CRC_END".length())
                        : block;
                Matcher matcher = HEX.matcher(dataText);
                byte[] result = new byte[512];
                int index = 0;
                while (matcher.find() && index < result.length) {
                    result[index++] = (byte) Integer.parseInt(matcher.group(1), 16);
                }
                if (index == result.length) return result;
            }
            Thread.sleep(5);
        }
        throw new IllegalStateException(
                "Timed out waiting for cartridge block; received=" +
                output.toString(StandardCharsets.US_ASCII).replace('\r', ' '));
    }

    public byte[] readResponse(int byteCount, long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while (System.nanoTime() < deadline) {
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                int count = port.readBytes(chunk, chunk.length);
                if (count > 0) output.write(chunk, 0, count);
            }
            String text = output.toString(StandardCharsets.US_ASCII);
            int searchFrom = 0;
            while (searchFrom < text.length()) {
                int begin = text.indexOf("@BLOCK_BEGIN", searchFrom);
                int end = begin >= 0 ? text.indexOf("@BLOCK_END", begin) : -1;
                if (begin < 0 || end < 0) break;
                String block = text.substring(begin, end);
                int dataStart = block.indexOf("@CRC_END");
                if (dataStart >= 0) dataStart += "@CRC_END".length();
                else dataStart = 0;
                Matcher matcher = HEX.matcher(block.substring(dataStart));
                byte[] result = new byte[byteCount];
                int index = 0;
                while (matcher.find() && index < result.length) {
                    result[index++] = (byte) Integer.parseInt(matcher.group(1), 16);
                }
                if (index != byteCount) {
                    searchFrom = end + "@BLOCK_END".length();
                    continue;
                }
                return result;
            }
            Thread.sleep(5);
        }
        throw new IllegalStateException(
                "Timed out waiting for cartridge response; received=" +
                output.toString(StandardCharsets.US_ASCII).replace('\r', ' '));
    }

    public byte[] readBlockWithCrc(long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while (System.nanoTime() < deadline) {
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                int count = port.readBytes(chunk, chunk.length);
                if (count > 0) output.write(chunk, 0, count);
            }
            String text = output.toString(StandardCharsets.US_ASCII);
            int searchFrom = 0;
            while (searchFrom < text.length()) {
                int begin = text.indexOf("@BLOCK_BEGIN", searchFrom);
                int end = begin >= 0 ? text.indexOf("@BLOCK_END", begin) : -1;
                if (begin < 0 || end < 0) break;
                String block = text.substring(begin, end);
                int dataStart = block.indexOf("@CRC_END");
                if (dataStart >= 0) dataStart += "@CRC_END".length();
                else dataStart = 0;
                Matcher matcher = HEX.matcher(block.substring(dataStart));
                byte[] result = new byte[516];
                int index = 0;
                while (matcher.find() && index < 512) {
                    result[index++] = (byte) Integer.parseInt(matcher.group(1), 16);
                }
                if (index < 512) {
                    searchFrom = end + "@BLOCK_END".length();
                    continue;
                }
                int crcStart = block.indexOf("@CRC_BEGIN");
                if (crcStart >= 0) {
                    int crcEnd = block.indexOf("@CRC_END", crcStart);
                    Matcher crcMatcher = HEX.matcher(block.substring(crcStart, crcEnd >= 0 ? crcEnd : block.length()));
                    while (crcMatcher.find() && index < result.length) {
                        result[index++] = (byte) Integer.parseInt(crcMatcher.group(1), 16);
                    }
                }
                if (index < result.length) {
                    while (index < result.length) result[index++] = 0;
                }
                return result;
            }
            Thread.sleep(5);
        }
        throw new IllegalStateException(
                "Timed out waiting for cartridge block; received=" +
                output.toString(StandardCharsets.US_ASCII).replace('\r', ' '));
    }

    public BinaryBlock readBinaryBlockWithCrc(long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] beginMarker = "@BIN_BEGIN\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] endMarker = "@BIN_END\r\n".getBytes(StandardCharsets.US_ASCII);

        while (System.nanoTime() < deadline) {
            while (port.bytesAvailable() > 0) {
                byte[] chunk = new byte[Math.max(1, port.bytesAvailable())];
                int count = port.readBytes(chunk, chunk.length);
                if (count > 0) output.write(chunk, 0, count);
            }

            byte[] received = output.toByteArray();
            int begin = indexOf(received, beginMarker);
            if (begin >= 0) {
                int payloadStart = begin + beginMarker.length;
                int end = payloadStart + 516;
                if (received.length >= end + endMarker.length) {
                    if (!rangeEquals(received, end, endMarker)) {
                        throw new IllegalStateException("Invalid binary cartridge block terminator");
                    }
                    return new BinaryBlock(
                            java.util.Arrays.copyOfRange(received, payloadStart, payloadStart + 512),
                            java.util.Arrays.copyOfRange(received, payloadStart + 512, end));
                }
            }

            Thread.sleep(2);
        }

        throw new IllegalStateException(
                "Timed out waiting for binary cartridge block; received=" +
                output.toString(StandardCharsets.US_ASCII).replace('\r', ' '));
    }

    private static int indexOf(byte[] data, byte[] pattern) {
        outer:
        for (int i = 0; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static boolean rangeEquals(byte[] data, int offset, byte[] expected) {
        if (offset + expected.length > data.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (data[offset + i] != expected[i]) return false;
        }
        return true;
    }
}
