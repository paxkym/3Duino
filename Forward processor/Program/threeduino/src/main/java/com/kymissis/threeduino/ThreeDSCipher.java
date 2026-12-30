package com.kymissis.threeduino;

import org.bouncycastle.util.Arrays;

import java.math.BigInteger;
import java.nio.ByteBuffer;

import com.dauphine.ccm.Utils;
import com.kymissis.snow.Snow;
import com.majora.RC4Encryption.RC4;

public class ThreeDSCipher {
// Ciphers
	RC4 rc4Cipher;
	Snow snowCipher;
	
// These are the secret constants!!! Please try to credit me at least a little if you publish anything with these
	final static Byte16 keyScramblerConstant = new Byte16("1FF9E9AAC5FE0408024591DC5D52768A");
	final static Byte16 keyslot3BKeyX = new Byte16("B529221CDDB5DB5A1BF26EFF2041E875");
	final static Byte16 rc4Key0 = new Byte16("48B95208FEA8EEB0033571185B0B4E27");
	final static Byte16 rc4Key1 = new Byte16("3958E6425BB61817F26B5620FF45EA99");
	final static Byte16 rc4Key2 = new Byte16("00000000000000000000000000000000");
	final static Byte16 rc4Key3 = new Byte16("74318AF38D5B7088C256F5D97C907F0C");
	final static Byte16 snowKey0 = new Byte16("D83BA5D21A49189A94BEE23D3F29F0A4");
	final static Byte16 snowKey1 = new Byte16("D83BA5D21A49189A94BEE23D3F29F0A4");
	final static Byte16 snowKey2 = new Byte16("00000000000000000000000000000000");
	final static Byte16 snowKey3 = new Byte16("0BD018778241A33CA72DE18B0EB9E10A");
	final static Byte16[][] keyPairs = { { rc4Key0, snowKey0 }, { rc4Key1, snowKey1 }, { rc4Key2, snowKey2 },
			{ rc4Key3, snowKey3 } };

	Byte16 titleKey;
	Byte8 titleKeyHalf1;
	Byte8 titleKeyHalf2;
	final int type = 0;
	
	/**
	 * Initializes a new 3DS Cipher instance. Each cipher is for one gamecard
	 * @param encTitleKey the encrypted title key
	 * @param MAC the verification tag
	 * @param nonce the nonce
	 * @param keyY the keyY
	 */
	public ThreeDSCipher(byte[] encTitleKey, byte[] MAC, byte[] nonce, byte[] keyY) throws Exception {
		Byte16 normalKey = KeyCalculator.calculateNormalKey(keyslot3BKeyX, new Byte16(keyY));
		titleKey = CCM.decrypt(normalKey.bytes, nonce, MAC, encTitleKey);
		titleKeyHalf1 = new Byte8(Arrays.copyOfRange(titleKey.bytes, 0, 8));
		titleKeyHalf2 = new Byte8(Arrays.copyOfRange(titleKey.bytes, 8, 16));

		snowCipher = new Snow(titleKey.longs, keyPairs[type][1].longs);

		for (int i = 0; i < 32; i++) {
			snowCipher.next();
		}

		byte[] key = keyPairs[type][0].bytes;
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));

		rc4Cipher = new RC4(key);

		byte[] b = { 0 };

		for (int i = 0; i < 256; i++) {
			rc4Cipher.encrypt(b);
			// r.next();
		}

	}
	
	/**
	 * Decrypts an encrypted command. Rekeying is performed automatically based off of the decrypted command
	 * @param ciphertext the encrypted command
	 * @return the decrypted command
	 */
	public byte[] decryptCommand(byte[] ciphertext) {
		return process(ciphertext, true);
	}
	
	/**
	 * Decrypts an encrypted command. Rekeying is performed automatically based off of the given command
	 * @param plaintext the command to encrypt
	 * @return the encrypted command
	 */
	public byte[] encryptCommand(byte[] plaintext) {
		return process(plaintext, false);
	}

	/**
	 * Decrypts encrypted command return data. Works the same way as encryptData
	 * @param ciphertext the encrypted data
	 * @return the decrypted data
	 */
	public byte[] decryptData(byte[] ciphertext) {
		byte[] output = (rc4Cipher.encrypt(ciphertext));

		return output;
	}

	public byte[] decryptRomBlockAndVerify(byte[] encryptedData, byte[] encryptedCrc) {
		if (encryptedData.length != 512 || encryptedCrc.length != 4) {
			throw new IllegalArgumentException("A gamecard ROM block is 512 bytes plus a 4-byte CRC");
		}

		byte[] encryptedDataAndCrc = new byte[516];
		System.arraycopy(encryptedData, 0, encryptedDataAndCrc, 0, 512);
		System.arraycopy(encryptedCrc, 0, encryptedDataAndCrc, 512, 4);
		// Decrypt together so the CRC uses the response stream immediately after the payload.
		byte[] decryptedDataAndCrc = decryptData(encryptedDataAndCrc);
		byte[] data = Arrays.copyOf(decryptedDataAndCrc, 512);
		byte[] crc = Arrays.copyOfRange(decryptedDataAndCrc, 512, 516);
		if (GamecardCrc32.isZeroTrailer(encryptedCrc)) {
			System.err.println(
					"Warning: raw gamecard CRC trailer is 00000000; accepting this block without CRC verification.");
			return data;
		}
		try {
			GamecardCrc32.verify(data, crc);
		} catch (IllegalStateException ex) {
			throw new IllegalStateException(
					ex.getMessage() + "; raw trailer "
							+ java.util.HexFormat.of().formatHex(encryptedCrc),
					ex);
		}
		return data;
	}
	
	/**
	 * Encrypts command return data. Works the same way as decryptData
	 * @param plaintext the command to encrypt
	 * @return the encrypted data
	 */
	public byte[] encryptData(byte[] plaintext) {
		return decryptData(plaintext);
	}

	private long f(String in) {
		return Long.parseUnsignedLong(in, 16);
	}

	private void rekey(byte[] seed) {

		byte[] key = keyPairs[type][0].bytes;
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		rc4Cipher = new RC4(key);

	}

	private byte[] long2bytes(long x) {
		ByteBuffer buffer = ByteBuffer.allocate(4);
		buffer.putInt((int) x);
		return buffer.array();
	}

	private byte[] process(byte[] ciphertext, boolean isDecrypting) {
		byte[] output = (rc4Cipher.encrypt(ciphertext));

		if ((isDecrypting ? output[0] : ciphertext[0]) == -125/* 0x83 command */) {
			byte[] snowKey = titleKeyHalf1.bytes;
			snowKey = Arrays.concatenate(snowKey, Arrays.copyOfRange(isDecrypting ? output : ciphertext, 8, 16));
			snowCipher = new Snow((new Byte16(snowKey)).longs, keyPairs[type][1].longs);
			for (int i = 0; i < 32; i++) {
				snowCipher.next();
			}
		}

		byte[] key = keyPairs[type][0].bytes;
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));
		key = Arrays.concatenate(key, long2bytes(snowCipher.next()));

		rc4Cipher = new RC4(key);

		byte[] b = { 0 };

		for (int i = 0; i < 256; i++) {
			rc4Cipher.encrypt(b);
		}
		return output;
	}

}
