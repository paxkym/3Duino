package com.kymissis.threeduino;

public final class GamecardCrc32 {
    private GamecardCrc32() {}

    public static long calculate(byte[] data) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(data);
        return crc.getValue();
    }

    public static boolean isZeroTrailer(byte[] crc) {
        if (crc.length != 4) {
            throw new IllegalArgumentException("Gamecard CRC must be 4 bytes");
        }
        return crc[0] == 0 && crc[1] == 0 && crc[2] == 0 && crc[3] == 0;
    }

    public static void verify(byte[] data, byte[] receivedCrc) {
        if (receivedCrc.length != 4) {
            throw new IllegalArgumentException("Gamecard CRC must be 4 bytes");
        }

        long expected = calculate(data);
        long receivedBigEndian = (receivedCrc[0] & 0xFFL)
                << 24 | ((receivedCrc[1] & 0xFFL) << 16)
                | ((receivedCrc[2] & 0xFFL) << 8)
                | (receivedCrc[3] & 0xFFL);
        long receivedLittleEndian = (receivedCrc[0] & 0xFFL)
                | ((receivedCrc[1] & 0xFFL) << 8)
                | ((receivedCrc[2] & 0xFFL) << 16)
                | ((receivedCrc[3] & 0xFFL) << 24);
        if (receivedBigEndian != expected && receivedLittleEndian != expected) {
            throw new IllegalStateException(String.format(
                    "Gamecard CRC mismatch: expected %08X, received wire bytes %02X%02X%02X%02X",
                    expected, receivedCrc[0] & 0xFF, receivedCrc[1] & 0xFF,
                    receivedCrc[2] & 0xFF, receivedCrc[3] & 0xFF));
        }
    }
}