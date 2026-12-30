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
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("D4 15 05 B7 DB A6 5A 27 C7 34 56 18 E8 85 F0 36 \n" + //
                        "DD 58 11 48 6A 9E 9A AF 86 08 88 CA 58 D4 BA 19 \n" + //
                        "17 97 0D EB B4 AE 69 38 A5 DD E1 E8 6F DD 00 52 \n" + //
                        "29 6E D0 E0 10 E9 75 72 8A 53 B2 6A 89 7E FD F0 \n" + //
                        "6F CD D3 FE 76 88 2A 1C 67 08 18 5E 5E 31 7F 1D \n" + //
                        "0F 8F 33 FB 50 10 4E 57 AB 18 F8 39 D0 5D C1 A8 \n" + //
                        "90 D4 3E 18 E0 FE 3D 40 1C 19 BF 43 CF 5E 72 64 \n" + //
                        "60 63 47 6E 3A 41 51 38 61 FD 73 FD E1 A3 E7 FF \n" + //
                        "6B 30 F2 12 47 98 EB DD 70 84 83 0E 36 C4 E2 2C \n" + //
                        "84 77 3A 3F 82 36 C2 33 F3 16 3E 0F D7 A4 00 4F \n" + //
                        "F9 7C 13 8D 6E 3E BB F6 D6 4F C1 56 72 9B 8C 6D \n" + //
                        "2E 3F 8A 39 E0 7D 5E 7F 29 1E 1B EE D4 14 18 F7 \n" + //
                        "10 C7 B8 1B 58 A2 5C E3 D6 89 B2 27 71 A3 D8 4D \n" + //
                        "87 15 B6 E8 8C 57 0E 40 A8 E4 74 36 CB 44 4B 1A \n" + //
                        "4E B8 7A 3E 3C B1 81 55 76 48 4E 7C F3 07 30 C2 \n" + //
                        "1F E0 91 69 DF 51 B7 91 E8 D4 CF 83 81 F1 E4 47 \n" + //
                        "22 4D FC 30 45 94 16 E8 83 5A E6 74 B9 97 E2 AB \n" + //
                        "51 A4 A1 5B 91 D0 2B B0 2C 4D AE 9C 83 80 B3 8A \n" + //
                        "34 25 96 14 B5 15 2D 95 14 39 C8 13 5F 9B 91 36 \n" + //
                        "A9 28 DA 64 8B 1D 69 5A 9A C6 3E BC AE 89 AA 12 \n" + //
                        "52 41 D1 85 E5 23 5A B3 C8 83 54 CC 4B EA A4 3A \n" + //
                        "40 5E 6B 69 DF 13 9D C0 AE 34 25 45 41 0B 72 B7 \n" + //
                        "72 0F 29 02 28 31 8D F9 6D BA 5B 5C 10 F6 BC 65 \n" + //
                        "EB D7 BB 19 3A 12 A2 4A DA 5C A2 42 6D E1 F1 13 \n" + //
                        "14 7A 61 E5 9D AD 9C 90 E5 CE 4D 55 7E 2B E4 C5 \n" + //
                        "BF 84 92 03 5C AD 0C CD 0C 83 F4 76 4D 83 00 DC \n" + //
                        "0A 27 69 7A 91 10 95 D4 DA 08 E9 B1 62 5A 88 F4 \n" + //
                        "88 9E 35 55 17 46 99 23 95 63 D4 A4 99 4D 16 46 \n" + //
                        "4E 0B 70 E6 30 3D 27 96 6E 9A 0F FB 11 CC 19 D1 \n" + //
                        "65 35 67 08 B7 C2 2F 9A 62 E3 FD FC 90 7B F2 46 \n" + //
                        "3F 0A BF A1 D3 07 3B 1A 4B D4 14 70 51 17 B8 BC \n" + //
                        "2E EA A9 EC AF 47 9E 49 CA 25 32 8C 68 BC BE BE 00 00 00 00")));

        System.out.print("Read    Refresh: ");
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("C500000000000000708DF1A731717D0B")));
        System.out.print("Read    Command 2: ");
        /* BF 00 00 00 00 40 00 00 00 00 00 00 00 00 00 00 00 */
        printHex(cipher.encryptCommand(Utils.hexadecimalStringToByteArray("BF000000000040000000000000000000")));
        
        System.out.print("Read    Response 2: ");
        printHex(cipher.decryptData(Utils.hexadecimalStringToByteArray("")));




        System.out.println("\n\nEnd");


    }

    public static void printHex(byte[] arr) {
        System.out.println(HexFormat.of().withPrefix("0x").withDelimiter(", ").formatHex(arr));
    }
}
