
import java.util.zip.CRC32;

public class CartridgeCRC {

    public static void main(String[] args) {

        // Paste your 512-byte hexadecimal block here.
        String hex =
            "f5dc9c3ac306649f5dc8639aae3f418720ec97e859b8592a70ba79d5498b47e1b3ee34d598ee2ebc2f578f71938d435e8b67b8ab5d3bb4070dae29631cbb2606a70e56ec6b7bd6c2cd148769554ed74be1022a4ad0ddc7aaa2fb260ced385d7f764551028a830b81dec1ad6a0f70236e1ef7b028d286b36431392248457cca73dad9caaf7e010bc79119b834a58af827b84069de311d110be5710f3a19ec1efdab891391891239aa894d7c59756f957d32d32b490db6c3b7e2103626589fcfd0bfadcf8f61ae5747743ea02562e46881e9f15034935636b9f3944eabf4885b654587262681e22a0e1d0dabd7ca3a824b00fdc133addc1d484271bc948ebfacd64e4353440000200000080300000004000000000000000000000000000000000020000000e8ff120008001300480800005008130039ca0000000000000000000000000000000000000000000000000000000000000000000089d21300e9f0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000010101000000080300000004000008030000000500000803000000060000000000000000000000000000000000000000000000000000000000000000000008030000003110000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000";

        // Remove whitespace and validate hexadecimal input.
        hex = hex.replaceAll("\\s+", "");

        if (!hex.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException(
                "Invalid hexadecimal input."
            );
        }

        if (hex.length() != 1024) {
            throw new IllegalArgumentException(
                "Expected 512 bytes, got "
                + hex.length() / 2 + " bytes."
            );
        }

        // Convert hexadecimal string to bytes.
        byte[] data = new byte[hex.length() / 2];

        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) Integer.parseInt(
                hex.substring(i * 2, i * 2 + 2), 16
            );
        }

        // Calculate CRC-32/IEEE.
        CRC32 crc = new CRC32();
        crc.update(data);

        long value = crc.getValue();

        // Print results.
        System.out.printf("CRC-32:          %08X%n", value);

        System.out.printf(
            "Little-endian:   %02X %02X %02X %02X%n",
            value & 0xFF,
            (value >>> 8) & 0xFF,
            (value >>> 16) & 0xFF,
            (value >>> 24) & 0xFF
        );

        System.out.printf(
            "Big-endian:      %02X %02X %02X %02X%n",
            (value >>> 24) & 0xFF,
            (value >>> 16) & 0xFF,
            (value >>> 8) & 0xFF,
            value & 0xFF
        );
    }
}
