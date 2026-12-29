package com.kymissis.threeduino;

import java.util.Arrays;

public class TitleKeyExtractor {

    public static class TitleKeyComponents {
        public final byte[] encryptedTitleKey;
        public final byte[] mac;
        public final byte[] nonce;
        public final byte[] keyY;

        public TitleKeyComponents(
            byte[] encryptedTitleKey,
            byte[] mac,
            byte[] nonce,
            byte[] keyY
        ) {
            this.encryptedTitleKey = encryptedTitleKey;
            this.mac = mac;
            this.nonce = nonce;
            this.keyY = keyY;
        }
    }

    public static TitleKeyComponents extract(String hex) {

        // Remove whitespace and common separators.
        hex = hex.replaceAll("[\\s,:-]", "");

        if (hex.length() % 2 != 0) {
            throw new IllegalArgumentException(
                "Hexadecimal string must contain complete bytes."
            );
        }

        byte[] data = new byte[hex.length() / 2];

        for (int i = 0; i < data.length; i++) {
            int value = Integer.parseInt(
                hex.substring(i * 2, i * 2 + 2), 16
            );
            data[i] = (byte) value;
        }

        if (data.length < 0x3C) {
            throw new IllegalArgumentException(
                "Initial data must contain at least 60 bytes."
            );
        }

        return new TitleKeyComponents(
            Arrays.copyOfRange(data, 0x10, 0x20),
            Arrays.copyOfRange(data, 0x20, 0x30),
            Arrays.copyOfRange(data, 0x30, 0x3C),
            Arrays.copyOfRange(data, 0x00, 0x10)
        );
    }

}
