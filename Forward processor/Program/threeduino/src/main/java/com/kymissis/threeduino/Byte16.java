package com.kymissis.threeduino;

import java.io.UnsupportedEncodingException;

import com.dauphine.ccm.Utils;

public final class Byte16 {
public byte[] bytes;
long[] longs;
public Byte16(byte[] bytes){
this.bytes = bytes;
String bytess = Utils.byteArrayToHexadecimalString(bytes);
longs = new long[4];
longs[0] = Long.parseUnsignedLong(bytess.substring(0, 8), 16);
longs[1] = Long.parseUnsignedLong(bytess.substring(8, 16), 16);
longs[2] = Long.parseUnsignedLong(bytess.substring(16, 24), 16);
longs[3] = Long.parseUnsignedLong(bytess.substring(24, 32), 16);
}

public Byte16(String bytes){
this.bytes = Utils.hexadecimalStringToByteArray(bytes);
longs = new long[4];
longs[0] = Long.parseUnsignedLong(bytes.substring(0, 8), 16);
longs[1] = Long.parseUnsignedLong(bytes.substring(8, 16), 16);
longs[2] = Long.parseUnsignedLong(bytes.substring(16, 24), 16);
longs[3] = Long.parseUnsignedLong(bytes.substring(24, 32), 16);

}

}

