package com.kymissis.threeduino;

public final class Longify {
public static final long[] longify(byte[] input) {
long[] output = new long[4];
for(int i = 0;i<4;i++) {
output[i] = (((long)input[0+i])<<12)+(((long)input[1+i])<<8)+(((long)input[2+i])<<4)+(((long)input[3+i])<<0);
}

return output;
}
}
