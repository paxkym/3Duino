package com.kymissis.threeduino;

import com.dauphine.ccm.Utils;
import com.kymissis.threeduino.TitleKeyExtractor.TitleKeyComponents;

public final class RomHandshake {
    public static record Result(byte[] initialData, byte[] id1, byte[] romBlock, ThreeDSCipher cipher) {}
    public static record CrcProbe(byte[] plaintext, byte[] rawCrc, byte[] decryptedCrc, long calculatedCrc) {}
    private static record Exchange(byte[] initialData, byte[] id1, ThreeDSCipher cipher,
                                   CartridgeSerial.BinaryBlock response) {}

    public static Result perform(CartridgeSerial serial) throws Exception {
        Exchange exchange = exchange(serial);
        byte[] romBlock = exchange.cipher().decryptRomBlockAndVerify(
                exchange.response().data(), exchange.response().crc());
        return new Result(exchange.initialData(), exchange.id1(), romBlock, exchange.cipher());
    }

    public static CrcProbe probeCrc(CartridgeSerial serial) throws Exception {
        Exchange exchange = exchange(serial);
        byte[] plaintext = exchange.cipher().decryptData(exchange.response().data());
        byte[] decryptedCrc = exchange.cipher().decryptData(exchange.response().crc());
        return new CrcProbe(
                plaintext,
                exchange.response().crc(),
                decryptedCrc,
                GamecardCrc32.calculate(plaintext));
    }

    private static Exchange exchange(CartridgeSerial serial) throws Exception {
        serial.flushInput();
        serial.sendText("RESET\r\n");
        byte[] initialData = serial.readResponse(512, 20000);
        TitleKeyComponents components = TitleKeyExtractor.extract(toHex(initialData));
        ThreeDSCipher cipher = new ThreeDSCipher(
                components.encryptedTitleKey,
                components.mac,
                components.nonce,
                components.keyY);

        serial.sendCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray("8300000000000000708DF1A731717D0B"))), 0);
        serial.sendCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray("A200000000000000708DF1A731717D0B"))), 4);
        byte[] id1 = serial.readResponse(4, 10000);
        cipher.decryptData(id1.clone());
        serial.sendCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray("A300000000000000708DF1A731717D0B"))), 4);
        byte[] id2 = serial.readResponse(4, 10000);
        cipher.decryptData(id2);
        serial.sendCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray("C500000000000000708DF1A731717D0B"))), 0);
        serial.sendBinaryCommand(toHex(cipher.encryptCommand(
                Utils.hexadecimalStringToByteArray("BF000000000000000000000000000000"))), 512);
        CartridgeSerial.BinaryBlock response = serial.readBinaryBlockWithCrc(15000);
        return new Exchange(initialData, id1, cipher, response);
    }

    private static String toHex(byte[] data) {
        return java.util.HexFormat.of().formatHex(data).toUpperCase();
    }
}
