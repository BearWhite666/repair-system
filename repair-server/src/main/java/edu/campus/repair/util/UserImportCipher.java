package edu.campus.repair.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Protects temporarily persisted import payloads using authenticated encryption. */
@Component
public class UserImportCipher {
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    /** Use a deployment secret; the local fallback is derived in a distinct purpose domain. */
    public UserImportCipher(@Value("${app.users.import-secret:${app.jwt.secret}}") String secret) {
        this.key = new SecretKeySpec(digest(("repair-users-import-v1:" + secret)
                .getBytes(StandardCharsets.UTF_8)), "AES");
    }

    /** Compute a fingerprint for same-file retry validation. */
    public String fingerprint(byte[] bytes) {
        return HexFormat.of().formatHex(digest(bytes));
    }

    /** Encrypt with a fresh nonce, binding ciphertext to its job. */
    public byte[] seal(byte[] bytes, String id) {
        byte[] iv = new byte[12];
        random.nextBytes(iv);
        byte[] body = crypt(Cipher.ENCRYPT_MODE, iv, bytes, id);
        return ByteBuffer.allocate(iv.length + body.length).put(iv).put(body).array();
    }

    /** Authenticate and decrypt one job's stored file. */
    public byte[] open(byte[] bytes, String id) {
        ByteBuffer input = ByteBuffer.wrap(bytes);
        byte[] iv = new byte[12];
        input.get(iv);
        byte[] body = new byte[input.remaining()];
        input.get(body);
        return crypt(Cipher.DECRYPT_MODE, iv, body, id);
    }

    /** Apply authenticated encryption or decryption. */
    private byte[] crypt(int mode, byte[] iv, byte[] body, String id) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(body);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Import data unavailable", ex);
        }
    }

    /** Compute SHA-256. */
    private byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
