package com.kymissis.threeduino;

import java.security.Security;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.util.Arrays;

public class CCM {
	
public static Byte16 decrypt(byte[] key, byte[] nonce, byte[] MAC, byte[] cipherText) throws Exception {

Security.addProvider(new BouncyCastleProvider());
Cipher cipher = Cipher.getInstance("AES/CCM/NoPadding", BouncyCastleProvider.PROVIDER_NAME);

GCMParameterSpec parameters = new GCMParameterSpec(128, nonce);
cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), parameters);
byte[] result = cipher.doFinal(Arrays.concatenate(cipherText, MAC));

return new Byte16(result);

 }
}

