package com.kymissis.threeduino;

import java.math.BigInteger;

public class KeyCalculator {

	
public static Byte16 rotateLeft128(Byte16 input, int amount) {
byte[] output = new byte[16];

for (int i = 0; i < 128; i++) {
int sourceByte = i/8;
int sourceBit = 7-(i%8);
int bit = (input.bytes[sourceByte] >>> sourceBit) & 1;
int destination = (i + amount)%128;
int destByte = destination/8;
int destBit = 7-(destination%8);
output[destByte] |= (byte) (bit << destBit);
}

return new Byte16(output);
}

static Byte16 calculateNormalKey(Byte16 keyX, Byte16 keyY) {
BigInteger output = new BigInteger(KeyCalculator.rotateLeft128(ThreeDSCipher.keyslot3BKeyX, 126).bytes);
output = output.xor(new BigInteger(keyY.bytes));
output = output.add(new BigInteger(ThreeDSCipher.keyScramblerConstant.bytes));
output = new BigInteger(KeyCalculator.rotateLeft128(new Byte16(output.toByteArray()), 41).bytes);

return new Byte16(output.toByteArray());
}

}
