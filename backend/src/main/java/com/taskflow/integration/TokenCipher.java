package com.taskflow.integration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;
@Component public class TokenCipher {
 private final String encodedKey; private final SecureRandom random=new SecureRandom();
 public TokenCipher(@Value("${app.token-encryption-key}") String encodedKey){this.encodedKey=encodedKey;}
 private SecretKeySpec key(){try{byte[] b=Base64.getDecoder().decode(encodedKey);if(b.length!=32)throw new IllegalStateException("TOKEN_ENCRYPTION_KEY must be base64 for 32 bytes");return new SecretKeySpec(b,"AES");}catch(IllegalArgumentException e){throw new IllegalStateException("TOKEN_ENCRYPTION_KEY must be valid base64 for 32 bytes",e);}}
 public String encrypt(String plain){try{byte[] iv=new byte[12];random.nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(),new GCMParameterSpec(128,iv));byte[] data=c.doFinal(plain.getBytes(java.nio.charset.StandardCharsets.UTF_8));byte[] packed=new byte[iv.length+data.length];System.arraycopy(iv,0,packed,0,iv.length);System.arraycopy(data,0,packed,iv.length,data.length);return Base64.getEncoder().encodeToString(packed);}catch(Exception e){throw new IllegalStateException("Token encryption failed",e);}}
 public String decrypt(String encrypted){try{byte[] packed=Base64.getDecoder().decode(encrypted);byte[] iv=java.util.Arrays.copyOfRange(packed,0,12),data=java.util.Arrays.copyOfRange(packed,12,packed.length);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));return new String(c.doFinal(data),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception e){throw new IllegalStateException("Token decryption failed",e);}}
}
