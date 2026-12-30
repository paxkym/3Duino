package com.kymissis.threeduino;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;

public final class SerialMonitor {
    private static final int BAUD_RATE = 1_000_000;

    private SerialMonitor() {}

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("Usage: SerialMonitor <port> [duration-seconds]");
        }

        String portName = args[0];
        Duration duration = args.length == 2
                ? Duration.ofSeconds(Long.parseLong(args[1]))
                : null;
        if (duration != null && (duration.isZero() || duration.isNegative())) {
            throw new IllegalArgumentException("Duration must be positive");
        }

        SerialPort port = SerialPort.getCommPort(portName);
        port.setBaudRate(BAUD_RATE);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 100, 100);
        if (!port.openPort()) {
            throw new IllegalStateException("Could not open " + portName);
        }

        try {
            if (duration == null) {
                startKeyboardForwarder(port);
            }
            monitor(port, duration);
        } finally {
            port.closePort();
        }
    }

    private static void monitor(SerialPort port, Duration duration) throws IOException {
        long deadline = duration == null
                ? Long.MAX_VALUE
                : System.nanoTime() + duration.toNanos();
        byte[] buffer = new byte[4096];
        OutputStream output = System.out;

        while (System.nanoTime() < deadline) {
            int available = port.bytesAvailable();
            if (available < 0) {
                throw new IOException("Serial port disconnected");
            }
            if (available == 0) {
                sleepBriefly();
                continue;
            }

            int count = port.readBytes(buffer, Math.min(buffer.length, available));
            if (count < 0) {
                throw new IOException("Serial read failed");
            }
            if (count > 0) {
                output.write(buffer, 0, count);
                output.flush();
            }
        }
    }

    private static void startKeyboardForwarder(SerialPort port) {
        Thread inputThread = new Thread(() -> {
            try {
                InputStream input = System.in;
                byte[] buffer = new byte[256];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    if (count > 0 && port.writeBytes(buffer, count) < 0) {
                        throw new IOException("Serial write failed");
                    }
                }
            } catch (IOException ex) {
                System.err.println("Serial monitor input failed: " + ex.getMessage());
            }
        }, "serial-monitor-input");
        inputThread.setDaemon(true);
        inputThread.start();
    }

    private static void sleepBriefly() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Serial monitor interrupted", ex);
        }
    }
}
