package com.kymissis.threeduino;

import com.dauphine.ccm.Utils;
import com.kymissis.threeduino.TitleKeyExtractor.TitleKeyComponents;

import javax.crypto.AEADBadTagException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.function.Consumer;

public class CartridgeCli {
    private static final int MAX_ROM_BLOCK_ATTEMPTS = 10;

    static record RomBlockRead(RomHandshake.Result handshake, byte[] plaintext) {}
    static record ResumeState(RomHandshake.Result handshake, long offset, long discardedBytes) {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equalsIgnoreCase("--crc-probe")) {
            String port = args.length > 1 ? args[1] : System.getenv("THREEDUINO_PORT");
            if (port == null || port.isBlank()) throw new IllegalArgumentException("Missing CRC probe port");
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                RomHandshake.CrcProbe probe = RomHandshake.probeCrc(serial);
                System.out.println("PLAINTEXT512=" + toHex(probe.plaintext()));
                System.out.println("CRC_RAW=" + toHex(probe.rawCrc()));
                System.out.println("CRC_DECRYPTED=" + toHex(probe.decryptedCrc()));
                System.out.printf("CRC_CALCULATED=%08X%n", probe.calculatedCrc());
            }
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("--monitor")) {
            SerialMonitor.run(java.util.Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("--test-rom")) {
            String port = args.length > 1 ? args[1] : null;
            if (port == null) port = System.getenv("THREEDUINO_PORT");
            if (port == null || port.isBlank()) throw new IllegalArgumentException("Missing --test-rom port");
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                RomHandshake.Result result = RomHandshake.perform(serial);
                System.out.println("ROMHEX=" + java.util.HexFormat.of().formatHex(result.romBlock()).toUpperCase());
            }
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("--read-first-4k")) {
            String port = args.length > 1 ? args[1] : System.getenv("THREEDUINO_PORT");
            if (port == null || port.isBlank()) throw new IllegalArgumentException("Missing cartridge port");
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                readFirstBytes(serial, 4096);
            }
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("--read-first-8k")) {
            String port = args.length > 1 ? args[1] : System.getenv("THREEDUINO_PORT");
            if (port == null || port.isBlank()) throw new IllegalArgumentException("Missing cartridge port");
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                readFirstBytes(serial, 8192);
            }
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("--read-rom-block")) {
            String port = args.length > 1 ? args[1] : System.getenv("THREEDUINO_PORT");
            if (port == null || port.isBlank()) throw new IllegalArgumentException("Missing cartridge port");
            if (args.length < 3) throw new IllegalArgumentException("Missing ROM byte offset");
            long offset = Long.decode(args[2]);
            if (offset < 0 || offset % 512 != 0) {
                throw new IllegalArgumentException("ROM byte offset must be a non-negative multiple of 512");
            }
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                RomHandshake.Result handshake = RomHandshake.perform(serial);
                serial.sendCommand(toHex(handshake.cipher().encryptCommand(
                        Utils.hexadecimalStringToByteArray(
                                "C500000000000000708DF1A731717D0B"))), 0);
                serial.sendBinaryCommand(toHex(handshake.cipher().encryptCommand(
                        Utils.hexadecimalStringToByteArray(
                                "BF" + romAddress(offset) + "0000000000000000"))), 512);
                CartridgeSerial.BinaryBlock response = serial.readBinaryBlockWithCrc(15000);
                byte[] plaintext = handshake.cipher()
                        .decryptRomBlockAndVerify(response.data(), response.crc());
                printHexBlock((int) offset, plaintext);
            }
            return;
        }
        if (args.length > 0 &&
                (args[0].equalsIgnoreCase("--read-all") ||
                 args[0].equalsIgnoreCase("--info"))) {
            String port = args.length > 1 ? args[1] : System.getenv("THREEDUINO_PORT");
            if (port == null) throw new IllegalArgumentException("Missing cartridge port");
            Path output = args.length > 2
                    ? Path.of(args[2])
                    : Path.of(System.getProperty("user.home"), "cartridge.3ds");
            try (CartridgeSerial serial = new CartridgeSerial(port)) {
                serial.open();
                CartridgeCli cli = new CartridgeCli();
                cli.serial = serial;
                if (args[0].equalsIgnoreCase("--read-all")) {
                    cli.readFull(output);
                } else {
                    cli.resetAndReadInitialData();
                    cli.printInfo();
                }
            }
            return;
        }

        CartridgeCli cli = new CartridgeCli();
        cli.run(args);
    }

    private static void readFirstBytes(CartridgeSerial serial, int byteCount) throws Exception {
        RomHandshake.Result handshake = RomHandshake.perform(serial);
        long firstPartitionOffset = ncsdFirstPartitionOffsetBytes(handshake.romBlock());
        System.out.println("ROM data received (512-byte blocks):");
        printHexBlock(0, handshake.romBlock());

        for (int offset = 512; offset < byteCount; offset += 512) {
            System.out.printf("Reading ROM block at 0x%04X%n", offset);
            if (offset == 0x1000) {
                byte[] initialData = liveInitialDataBlock(handshake);
                System.out.println("Using live 0x82 InitialData at ROM offset 0x1000");
                printHexBlock(offset, initialData);
                continue;
            }
            if (offset >= 0x1200 && offset < firstPartitionOffset) {
                System.out.printf("NCSD reserved gap at 0x%04X; filling with zeroes%n", offset);
                printHexBlock(offset, new byte[512]);
                continue;
            }
            RomBlockRead read = readVerifiedRomBlock(serial, handshake, offset);
            handshake = read.handshake();
            printHexBlock(offset, read.plaintext());
        }
    }

    private static void printHexBlock(int offset, byte[] block) {
        System.out.printf("ROM bytes at 0x%04X:%n", offset);
        for (int index = 0; index < 512; index += 16) {
            System.out.printf("%04X: ", offset + index);
            for (int i = index; i < index + 16; i++) {
                System.out.printf("%02X ", block[i] & 0xFF);
            }
            System.out.println();
        }
    }

    private CartridgeSerial serial;
    private byte[] initialData;
    private ThreeDSCipher cipher;

    private void run(String[] args) throws Exception {
        String port = null;
        Path output = Path.of(System.getProperty("user.home"), "cartridge.3ds");
        for (int i = 0; i < args.length; i++) {
            if ("--port".equals(args[i]) && i + 1 < args.length) port = args[++i];
            if ("--output".equals(args[i]) && i + 1 < args.length)
                output = Path.of(args[++i]);
            if ("--help".equals(args[i])) {
                printHelp();
                return;
            }
        }

        System.out.println("3DS Cartridge CLI");
        printPorts();

        if (port == null) {
            Scanner scanner = new Scanner(System.in);
            System.out.print("Port name (or press Enter to exit): ");
            String line = scanner.nextLine().trim();
            if (line.isEmpty()) return;
            port = line;
        }

        try (CartridgeSerial connection = new CartridgeSerial(port)) {
            serial = connection;
            serial.open();
            System.out.println("Connected: " + port);

            Scanner scanner = new Scanner(System.in);
            while (true) {
                System.out.print("\nCLI> ");
                String line = scanner.nextLine().trim();
                if (line.isEmpty()) continue;
                if (line.equalsIgnoreCase("quit") || line.equalsIgnoreCase("exit")) break;
                if (line.equalsIgnoreCase("ports")) printPorts();
                else if (line.equalsIgnoreCase("reset")) resetAndReadInitialData();
                else if (line.equalsIgnoreCase("info")) printInfo();
                else if (line.equalsIgnoreCase("test")) testRomRead();
                else if (line.equalsIgnoreCase("read")) readFull(output);
                else if (line.equalsIgnoreCase("help")) printHelp();
                else System.out.println("Unknown command");
            }
        }
    }

    private void printPorts() {
        List<String> ports = CartridgeSerial.availablePorts();
        if (ports.isEmpty()) System.out.println("No USB serial devices found");
        else {
            System.out.println("Available ports:");
            for (String port : ports) System.out.println("  " + port);
        }
    }

    private void resetAndReadInitialData() throws Exception {
        if (serial == null) throw new IllegalStateException("Not connected");
        System.out.println("Physically resetting cartridge...");
        serial.flushInput();
        serial.sendText("RESET\r\n");
        initialData = serial.readResponse(512, 20000);
        TitleKeyComponents components = TitleKeyExtractor.extract(toHex(initialData));
        try {
            cipher = new ThreeDSCipher(
                    components.encryptedTitleKey,
                    components.mac,
                    components.nonce,
                    components.keyY);
        } catch (javax.crypto.AEADBadTagException ex) {
            cipher = null;
            System.out.println("Live CCM MAC check failed; live InitialData retained.");
        }
        System.out.println("0x82 InitialData live response: " + initialData.length + " bytes");
        if (initialData.length >= 0x160) {
            System.out.println("Live product bytes: " +
                    toHex(java.util.Arrays.copyOfRange(initialData, 0x150, 0x160)));
        }
        printHexInitialData(initialData);
    }

    private void printInfo() {
        if (initialData == null) {
            System.out.println("Run reset first");
            return;
        }
        System.out.println("Product: " + ascii(initialData, 0x150, 10));
        System.out.println("NCSD title ID: " + hexLittleEndian(initialData, 0x108, 8));
        long contentSize = initialDataContentSizeBytes();
        if (contentSize > 0) {
            System.out.println("NCCH content size: " + formatSize(contentSize));
        } else {
            System.out.println("NCCH content size: unavailable");
        }
    }

    private void testRomRead() throws Exception {
        if (cipher == null) {
            System.out.println("Run reset first");
            return;
        }
        RomHandshake.Result result = RomHandshake.perform(serial);
        System.out.println("Encrypted ID1 response: " + toHex(result.id1()));
        System.out.println("ROM block 0: " + result.romBlock().length + " bytes");
        System.out.println("ROMHEX=" + toHex(result.romBlock()));
        System.out.println(toHex(result.romBlock()).substring(0, 64));
    }

    private void readFull(Path output) throws Exception {
        readFull(output, true);
    }

    private void readFull(Path output, boolean resume) throws Exception {
        RomHandshake.Result result = RomHandshake.perform(serial);
        initialData = result.initialData();
        cipher = result.cipher();
        printInfo();
        long cartridgeSize = ncsdImageSizeBytes(result.romBlock());
        long firstPartitionOffset = ncsdFirstPartitionOffsetBytes(result.romBlock());
        ResumeState resumeState = prepareResume(
                serial, output, resume, result, cartridgeSize, firstPartitionOffset);
        result = resumeState.handshake();
        if (resumeState.discardedBytes() > 0) {
            System.out.printf(
                    "Discarded %d incomplete or invalid trailing bytes before resuming.%n",
                    resumeState.discardedBytes());
        }

        long written = resumeState.offset();
        if (written > 0) {
            System.out.printf("Resuming at ROM offset 0x%X%n", written);
        }
        StandardOpenOption outputMode =
                resume ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING;
        try (java.io.OutputStream stream = new java.io.BufferedOutputStream(
                Files.newOutputStream(
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE,
                        outputMode))) {
            if (written == 0) {
                stream.write(result.romBlock(), 0, 512);
                written = 512;
            }

            while (written < cartridgeSize) {
                if (written == 0x1000) {
                    byte[] initialData = liveInitialDataBlock(result);
                    System.out.println("Using live 0x82 InitialData at ROM offset 0x1000");
                    stream.write(initialData);
                    written += initialData.length;
                    continue;
                }
                if (written >= 0x1200 && written < firstPartitionOffset) {
                    long gapBytes = Math.min(512, firstPartitionOffset - written);
                    stream.write(new byte[(int) gapBytes]);
                    written += gapBytes;
                    continue;
                }

                RomBlockRead read = readVerifiedRomBlock(serial, result, written);
                result = read.handshake();
                byte[] plaintext = read.plaintext();
                int count = (int) Math.min(512, cartridgeSize - written);
                stream.write(plaintext, 0, count);
                written += count;

                if (written % (1024 * 1024) == 0 || written == cartridgeSize) {
                    System.out.printf("Downloaded %d / %d MiB (%.1f%%)%n",
                            written / (1024 * 1024),
                            cartridgeSize / (1024 * 1024),
                            written * 100.0 / cartridgeSize);
                }
            }
        }

        System.out.println("Saved: " + output.toAbsolutePath());
    }

    static ResumeState prepareResume(
            CartridgeSerial serial,
            Path output,
            boolean resume,
            RomHandshake.Result handshake,
            long cartridgeSize,
            long firstPartitionOffset) throws Exception {
        if (!resume || !Files.exists(output)) {
            return new ResumeState(handshake, 0, 0);
        }

        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(output.toFile(), "rw")) {
            long originalLength = file.length();
            if (originalLength == 0) {
                return new ResumeState(handshake, 0, 0);
            }
            if (originalLength > cartridgeSize) {
                throw new IllegalStateException(
                        "Existing output is larger than this cartridge image");
            }

            int headerLength = (int) Math.min(512, originalLength);
            byte[] existingHeader = new byte[headerLength];
            file.seek(0);
            file.readFully(existingHeader);
            if (!Arrays.equals(
                    existingHeader, Arrays.copyOf(handshake.romBlock(), headerLength))) {
                throw new IllegalStateException(
                        "Existing output header does not match this cartridge; restart instead");
            }

            long alignedLength = originalLength - originalLength % 512;
            if (alignedLength != originalLength) {
                file.setLength(alignedLength);
            }
            if (alignedLength == 0) {
                return new ResumeState(handshake, 0, originalLength);
            }

            long lastBlockOffset = alignedLength - 512;
            byte[] existingLastBlock = new byte[512];
            file.seek(lastBlockOffset);
            file.readFully(existingLastBlock);

            RomHandshake.Result currentHandshake = handshake;
            byte[] expectedLastBlock;
            if (lastBlockOffset == 0) {
                expectedLastBlock = handshake.romBlock();
            } else if (lastBlockOffset == 0x1000) {
                expectedLastBlock = liveInitialDataBlock(handshake);
            } else if (lastBlockOffset >= 0x1200 &&
                    lastBlockOffset < firstPartitionOffset) {
                expectedLastBlock = new byte[512];
            } else {
                RomBlockRead verified = readVerifiedRomBlock(
                        serial, currentHandshake, lastBlockOffset);
                currentHandshake = verified.handshake();
                expectedLastBlock = verified.plaintext();
            }

            if (Arrays.equals(existingLastBlock, expectedLastBlock)) {
                return new ResumeState(
                        currentHandshake, alignedLength, originalLength - alignedLength);
            }

            file.setLength(lastBlockOffset);
            if (lastBlockOffset != 0 &&
                    lastBlockOffset != 0x1000 &&
                    !(lastBlockOffset >= 0x1200 &&
                            lastBlockOffset < firstPartitionOffset)) {
                currentHandshake = RomHandshake.perform(serial);
            }
            return new ResumeState(
                    currentHandshake, lastBlockOffset, originalLength - lastBlockOffset);
        }
    }

    static byte[] liveInitialDataBlock(RomHandshake.Result result) {
        byte[] initialData = result.initialData();
        if (initialData.length != 512) {
            throw new IllegalStateException(
                    "Expected 512 bytes of live InitialData, got " + initialData.length);
        }
        return initialData;
    }

    static RomBlockRead readVerifiedRomBlock(
            CartridgeSerial serial,
            RomHandshake.Result handshake,
            long offset) throws Exception {
        return readVerifiedRomBlock(
                serial, handshake, offset, message -> System.err.println(message));
    }

    static RomBlockRead readVerifiedRomBlock(
            CartridgeSerial serial,
            RomHandshake.Result handshake,
            long offset,
            Consumer<String> status) throws Exception {
        RomHandshake.Result currentHandshake = handshake;
        while (true) {
            Exception lastFailure = null;
            for (int attempt = 1; attempt <= MAX_ROM_BLOCK_ATTEMPTS; attempt++) {
                try {
                    CartridgeSerial.BinaryBlock response = requestRomBlock(
                            serial, currentHandshake.cipher(), offset);
                    return new RomBlockRead(
                            currentHandshake,
                            currentHandshake.cipher().decryptRomBlockAndVerify(
                                    response.data(), response.crc()));
                } catch (Exception failure) {
                    if (failure instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                        throw failure;
                    }
                    if (lastFailure != null) {
                        failure.addSuppressed(lastFailure);
                    }
                    lastFailure = failure;
                    if (attempt == MAX_ROM_BLOCK_ATTEMPTS) {
                        break;
                    }
                    status.accept(String.format(
                            "Read failed at ROM offset 0x%X (attempt %d/%d); resetting the card and retrying: %s",
                            offset, attempt, MAX_ROM_BLOCK_ATTEMPTS, failure.getMessage()));
                    currentHandshake = RomHandshake.perform(serial);
                }
            }
            status.accept(String.format(
                    "All %d read attempts failed at ROM offset 0x%X; disconnecting and reconnecting.",
                    MAX_ROM_BLOCK_ATTEMPTS, offset));
            serial.reconnect();
            status.accept("Serial device reconnected; restarting the cartridge handshake.");
            currentHandshake = RomHandshake.perform(serial);
            status.accept(String.format(
                    "Handshake restored; resuming at ROM offset 0x%X.", offset));
        }
    }

    private static CartridgeSerial.BinaryBlock requestRomBlock(
            CartridgeSerial serial,
            ThreeDSCipher cipher,
            long offset) throws Exception {
        serial.sendCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray(
                        "C500000000000000708DF1A731717D0B"))), 0);
        serial.sendBinaryCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray(
                        "BF" + romAddress(offset) + "0000000000000000"))), 512);
        return serial.readBinaryBlockWithCrc(15000);
    }

    static String romAddress(long offset) {
        return String.format("%014X", offset & 0xFFFFFFFFFFFFFFL);
    }

    static long ncsdImageSizeBytes(byte[] header) {
        if (header.length < 0x108 ||
                header[0x100] != 'N' || header[0x101] != 'C' ||
                header[0x102] != 'S' || header[0x103] != 'D') {
            throw new IllegalArgumentException("ROM block does not contain an NCSD header");
        }
        long mediaUnits = java.nio.ByteBuffer.wrap(header, 0x104, 4)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
        if (mediaUnits == 0) {
            throw new IllegalArgumentException("NCSD header contains an empty image size");
        }
        return mediaUnits * 512L;
    }

    static long ncsdFirstPartitionOffsetBytes(byte[] header) {
        if (header.length < 0x160 ||
                header[0x100] != 'N' || header[0x101] != 'C' ||
                header[0x102] != 'S' || header[0x103] != 'D') {
            throw new IllegalArgumentException("ROM block does not contain an NCSD header");
        }

        long firstPartitionSector = Long.MAX_VALUE;
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(header)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int partition = 0; partition < 8; partition++) {
            long sector = Integer.toUnsignedLong(buffer.getInt(0x120 + partition * 8));
            if (sector != 0 && sector < firstPartitionSector) {
                firstPartitionSector = sector;
            }
        }
        if (firstPartitionSector == Long.MAX_VALUE) {
            throw new IllegalArgumentException("NCSD header contains no partition");
        }
        return firstPartitionSector * 512L;
    }

    private long initialDataContentSizeBytes() {
        if (initialData == null || initialData.length < 0x108) {
            return -1;
        }
        long sectors = java.nio.ByteBuffer.wrap(initialData, 0x104, 4)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
        return sectors * 512L;
    }

    private static void printHelp() {
        System.out.println("Commands:");
        System.out.println("  ports  List USB serial devices");
        System.out.println("  reset  Physically reset cartridge and read 0x82 InitialData");
        System.out.println("  info   Show title/product/size metadata");
        System.out.println("  test   Read and decrypt 512 bytes at ROM address 0");
        System.out.println("  --read-first-4k [PORT]  Read and print the first 4096 ROM bytes");
        System.out.println("  --read-first-8k [PORT]  Read and print the first 8192 ROM bytes");
        System.out.println("  --read-rom-block [PORT] [OFFSET]  Read one aligned 512-byte ROM block");
        System.out.println("  read   Download cartridge to cartridge.3ds");
        System.out.println("  help   Show commands");
        System.out.println("  quit   Exit");
    }

    private static void printHexInitialData(byte[] data) {
        for (int offset = 0; offset < data.length; offset += 16) {
            System.out.printf("%08X: ", offset);
            for (int i = offset; i < Math.min(offset + 16, data.length); i++) {
                System.out.printf("%02X ", data[i] & 0xff);
            }
            System.out.println();
        }
    }

    private static String ascii(byte[] data, int offset, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = offset; i < Math.min(data.length, offset + length); i++) {
            if (data[i] == 0) break;
            sb.append((char) data[i]);
        }
        return sb.toString();
    }

    private static String hexLittleEndian(byte[] data, int offset, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = offset + length - 1; i >= offset; i--)
            sb.append(String.format("%02X", data[i] & 0xff));
        return sb.toString();
    }

    private static String formatSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024)
            return String.format("%.2f GiB", bytes / (1024.0 * 1024 * 1024));
        return String.format("%.1f MiB", bytes / (1024.0 * 1024));
    }

    private static String toHex(byte[] data) {
        return java.util.HexFormat.of().formatHex(data).toUpperCase();
    }
}
