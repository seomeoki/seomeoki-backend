package com.seomeoki.agent.automation;

import com.seomeoki.common.ApiException;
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

@Component
class ProviderKeyCipher {
    private final String masterKey;
    private final SecureRandom random = new SecureRandom();

    ProviderKeyCipher(@Value("${app.agent.encryption-key:}") String masterKey) {
        this.masterKey = masterKey;
    }

    String encrypt(long id, AutomationSettings.Provider provider, String value) {
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        byte[] sealed = apply(Cipher.ENCRYPT_MODE, id, provider, nonce, value.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + sealed.length).put(nonce).put(sealed).array());
    }

    String decrypt(long id, AutomationSettings.Provider provider, String value) {
        ByteBuffer input = ByteBuffer.wrap(Base64.getDecoder().decode(value));
        byte[] nonce = new byte[12];
        input.get(nonce);
        byte[] sealed = new byte[input.remaining()];
        input.get(sealed);
        return new String(apply(Cipher.DECRYPT_MODE, id, provider, nonce, sealed), StandardCharsets.UTF_8);
    }

    private byte[] apply(int mode, long id, AutomationSettings.Provider provider, byte[] nonce, byte[] input) {
        try {
            byte[] key = Base64.getDecoder().decode(masterKey);
            if (key.length != 32) throw new IllegalArgumentException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD((id + "/" + provider.name()).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_KEY_STORAGE_UNAVAILABLE", "모델 키 저장소를 확인해 주세요");
        }
    }
}
