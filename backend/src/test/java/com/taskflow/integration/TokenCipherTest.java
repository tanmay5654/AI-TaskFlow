package com.taskflow.integration;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
class TokenCipherTest {
 private TokenCipher cipher(){return new TokenCipher(Base64.getEncoder().encodeToString(new byte[32]));}
 @Test void encryptsAndDecryptsTokensWithoutStoringPlaintext(){var c=cipher();String encrypted=c.encrypt("refresh-secret");assertNotEquals("refresh-secret",encrypted);assertEquals("refresh-secret",c.decrypt(encrypted));}
 @Test void usesRandomIvForEachEncryption(){var c=cipher();assertNotEquals(c.encrypt("same"),c.encrypt("same"));}
 @Test void rejectsInvalidEncryptionKey(){assertThrows(IllegalStateException.class,()->new TokenCipher("bad").encrypt("secret"));}
}
