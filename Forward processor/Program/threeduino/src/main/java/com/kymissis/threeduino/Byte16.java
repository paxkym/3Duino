package com.kymissis.threeduino;

import java.io.UnsupportedEncodingException;

import com.dauphine.ccm.Utils;

public final class Byte16 {
public byte[] bytes;
long[] longs;
public Byte16(byte[] bytes){
this.bytes = normalize16(bytes);
String bytess = Utils.byteArrayToHexadecimalString(this.bytes);
longs = new long[4];
longs[0] = Long.parseUnsignedLong(bytess.substring(0, 8), 16);
longs[1] = Long.parseUnsignedLong(bytess.substring(8, 16), 16);
longs[2] = Long.parseUnsignedLong(bytess.substring(16, 24), 16);
longs[3] = Long.parseUnsignedLong(bytess.substring(24, 32), 16);
}

public Byte16(String bytes){
this.bytes = normalize16(Utils.hexadecimalStringToByteArray(bytes));
longs = new long[4];
String normalized = Utils.byteArrayToHexadecimalString(this.bytes);
longs[0] = Long.parseUnsignedLong(normalized.substring(0, 8), 16);
longs[1] = Long.parseUnsignedLong(normalized.substring(8, 16), 16);
longs[2] = Long.parseUnsignedLong(normalized.substring(16, 24), 16);
longs[3] = Long.parseUnsignedLong(normalized.substring(24, 32), 16);

}

private static byte[] normalize16(byte[] input) {
byte[] output = new byte[16];
if (input == null) return output;
int sourceStart = Math.max(0, input.length - 16);
int destinationStart = Math.max(0, 16 - input.length);
int length = Math.min(input.length, 16);
System.arraycopy(input, sourceStart, output, destinationStart, length);
return output;
}

}

