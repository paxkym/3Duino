package com.kymissis.threeduino;

import java.util.HexFormat;

import javax.crypto.AEADBadTagException;

import com.dauphine.ccm.Utils;
import com.kymissis.threeduino.TitleKeyExtractor.TitleKeyComponents;

public class ThreeDuino {

    public static void main(String[] args) throws Exception {
        new ThreeDuino();
    }

    public ThreeDuino() throws Exception {
        ThreeDSCipher cipher;
        try {
            String initialData ="00 08 03 00 00 00 04 00 00 00 00 00 00 00 00 00 \n" + //
                                "A4 5E 03 AD 07 E5 F7 1B E4 06 6B 66 A0 CE 68 4E \n" + //
                                "37 1A 60 0A 28 4E 63 85 CC 9D 31 50 DA 7E FB 30 \n" + //
                                "9E 3E 6B 92 59 92 9A 33 29 D3 7B D3 00 00 00 00 \n" + //
                                "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00" ;

        // String initialData = "00 8c 03 00 00 00 04 00 00 00 00 00 00 00 00 00" +
        //                      "b3 cf fb c6 6a b1 cb 20 32 af ce 35 d4 1c 74 c9" +
        //                      "8e 6b 27 2f 08 01 28 3b d4 30 de 44 37 f5 b0 46" +
        //                      "91 59 d7 38 33 48 df 83 fd 71 84 2c 00 00 00 00";
            TitleKeyComponents components = TitleKeyExtractor.extract(initialData);
            cipher = new ThreeDSCipher(components.encryptedTitleKey, components.mac, components.nonce, components.keyY);
        } catch (AEADBadTagException e) {
            System.out.println("Incorrect input data");
            return;
        }
        System.out.println("Begin\n\n");
        System.out.print("Rekey   Command: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("8300000000000000708DF1A731717D0B")));
        System.out.print("ID1     Command: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("A200000000000000708DF1A731717D0B")));
        System.out.print("ID1     Response: ");
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("C4AD3013")));
        System.out.print("ID2     Command: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("A300000000000000708DF1A731717D0B")));
        System.out.print("ID2     Response: ");
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("E44CE151")));
        System.out.print("Refresh Command: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("C500000000000000708DF1A731717D0B")));
        System.out.print("Read    Command 1: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("BF000000000000000000000000000000")));
        System.out.print("Read    Response 1: ");
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("58 B4 9B 7B 94 FB 6D 4F B4 0B 18 DE B9 76 78 2D \n" + //
                        "2A 2E 16 66 44 80 3D 98 B3 55 44 F0 BA 2D 4B 3D \n" + //
                        "A1 31 E5 50 91 8E 79 D1 5F 98 E3 3A 42 C2 01 24 \n" + //
                        "76 CB 59 E5 D5 9F 25 EA 66 C2 39 D7 AF 63 C6 01 \n" + //
                        "2F C3 0D 53 A3 CB 05 00 A3 46 75 31 2C 77 6D F1 \n" + //
                        "98 F2 14 0D D5 14 A4 90 AF D4 1B A1 81 66 60 CF \n" + //
                        "48 A2 4D 47 D5 6C 41 10 47 26 EA A8 A4 92 64 F0 \n" + //
                        "E2 D5 BD B3 48 23 07 90 C4 21 44 DA B3 18 5A 49 \n" + //
                        "7B 13 F1 78 8F 24 34 53 1D 27 65 76 4E 8B A8 6C \n" + //
                        "5D FD 16 41 06 6B F9 5C 3A 57 E7 3D 65 2E 2B 69 \n" + //
                        "DA 1E 3B A7 D2 72 CE B0 0B C6 84 1A 8E 3F 26 E6 \n" + //
                        "98 7B 50 31 A7 24 2E 41 DF 19 2F 2E 59 0B A7 C4 \n" + //
                        "56 89 56 CB 1A 84 6B 15 D8 3D AA D6 16 B7 FC 5A \n" + //
                        "34 AE 41 CE 09 BA FD AA 18 E9 B8 CA E3 48 4C 85 \n" + //
                        "EE 48 AD 21 3A 88 98 A8 37 F6 12 D0 0F 17 B3 6F \n" + //
                        "38 F6 58 34 70 9A 43 F1 61 74 30 08 87 E6 F8 36 \n" + //
                        "72 A1 2C BA 6E 84 E7 75 FE 4D 91 F4 3A B1 8E 7D \n" + //
                        "DB E8 42 B2 86 46 A0 B8 AE 3B 3E A2 D2 8F B8 C3 \n" + //
                        "39 33 02 F7 65 04 E9 B2 6E D7 D7 29 16 B9 AB B3 \n" + //
                        "0E 83 9D 0B C2 67 29 2C C9 0F 37 F7 63 D0 7D 2E \n" + //
                        "64 6A 09 1F 7E 45 64 A9 1E DC 05 15 87 66 9E 54 \n" + //
                        "75 F8 B8 01 4E F9 4E 1B 17 A8 EB 38 32 D7 C8 2D \n" + //
                        "4C DF CE AF CA BA B4 0F 96 E6 4B 56 17 4D 0E CD \n" + //
                        "3C 69 0D BA 32 4E 19 B4 99 CC D0 70 AE 03 0A CC \n" + //
                        "2B 72 82 DD EC DF 7B AF 9E 08 89 F9 4A 59 83 A2 \n" + //
                        "A6 AD E2 DD 77 2E 03 77 39 B9 42 2D E0 7B 1E 5A \n" + //
                        "56 45 9C CB AA 02 2D F1 D1 78 C8 C1 3A 34 A1 83 \n" + //
                        "DA F9 0F 1B 27 BB 82 2C 11 25 4B B5 0E CE 52 36 \n" + //
                        "CF D9 D9 51 F3 88 74 C5 B3 6F 15 6E 34 AE 9F 2C \n" + //
                        "02 E1 C7 15 DB 21 E0 3E 1D BD 96 26 DB 31 09 0D \n" + //
                        "60 0E 21 0B F0 BA EB 62 EF 22 E5 CC 10 A4 AC 9C \n" + //
                        "CC 70 38 12 77 3A EA 79 1D EF BC 86 21 67 45 A0 \n" + //
                        "6E A6 00 01")));


        System.out.print("Read    Command 2: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("A200000000000000708DF1A731717D0B")));
        
        System.out.print("Read    Response 2: ");
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("")));




        System.out.println("\n\nEnd");


    }

    public static void printHex(byte[] arr) {
        System.out.println(HexFormat.of().withPrefix("0x").withDelimiter(", ").formatHex(arr));
    }
}
