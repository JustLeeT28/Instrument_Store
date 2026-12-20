package com.store.be_api.cancellation;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class RefundVault {
    private final SecureRandom random = new SecureRandom();
    private final String key;

    RefundVault(@Value("${store.refund.key:${REFUND_DATA_KEY:}}") String key) {
        this.key = key;
    }

    private Cipher cipher(int mode, byte[] nonce, String purpose) throws GeneralSecurityException {
        byte[] bytes = Base64.getDecoder().decode(key);
        if (bytes.length != 32) throw new GeneralSecurityException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(bytes, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    String encrypt(byte[] data, String purpose) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, purpose).doFinal(data);
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(12 + encrypted.length)
                    .put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    byte[] decrypt(String value, String purpose) {
        try {
            var input = ByteBuffer.wrap(Base64.getDecoder().decode(value));
            if (input.remaining() < 28) throw new GeneralSecurityException();
            byte[] nonce = new byte[12];
            input.get(nonce);
            return cipher(Cipher.DECRYPT_MODE, nonce, purpose).doFinal(input.array(), 12, input.remaining());
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Không thể xử lý thông tin hoàn tiền. Vui lòng liên hệ cửa hàng.");
    }
}
