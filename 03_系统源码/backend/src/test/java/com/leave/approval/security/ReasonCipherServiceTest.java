package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 演示原因加密（AES-256-GCM）纯单元测试，不连接数据库。
 * 覆盖：加解密往返、nonce 随机性、篡改拒绝、AAD 绑定、密钥缺失/非法失败关闭。
 */
class ReasonCipherServiceTest {

    private static String validKey() {
        return Base64.getEncoder().encodeToString(new byte[32]);
    }

    private final ReasonCipherService service = new ReasonCipherService(validKey());

    @Test
    void encryptDecryptRoundTrip() {
        byte[] plaintext = "虚构请假原因".getBytes(StandardCharsets.UTF_8);
        ReasonCipherService.Ciphertext ct = service.encrypt(plaintext, 100L, 1);
        byte[] restored = service.decrypt(ct, 100L, 1);
        assertArrayEquals(plaintext, restored);
    }

    @Test
    void eachEncryptionUsesDifferentNonceAndCiphertext() {
        byte[] plaintext = "同一原因两次加密".getBytes(StandardCharsets.UTF_8);
        ReasonCipherService.Ciphertext first = service.encrypt(plaintext, 100L, 1);
        ReasonCipherService.Ciphertext second = service.encrypt(plaintext, 100L, 1);
        assertNotEquals(Base64.getEncoder().encodeToString(first.nonce()),
                Base64.getEncoder().encodeToString(second.nonce()));
        assertNotEquals(Base64.getEncoder().encodeToString(first.data()),
                Base64.getEncoder().encodeToString(second.data()));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        byte[] plaintext = "待篡改原因".getBytes(StandardCharsets.UTF_8);
        ReasonCipherService.Ciphertext ct = service.encrypt(plaintext, 100L, 1);
        byte[] tampered = ct.data().clone();
        tampered[0] ^= 1;
        ReasonCipherService.Ciphertext bad = new ReasonCipherService.Ciphertext(tampered, ct.nonce());
        assertThrows(BusinessException.class, () -> service.decrypt(bad, 100L, 1));
    }

    @Test
    void tamperedNonceIsRejected() {
        byte[] plaintext = "待篡改nonce原因".getBytes(StandardCharsets.UTF_8);
        ReasonCipherService.Ciphertext ct = service.encrypt(plaintext, 100L, 1);
        byte[] badNonce = ct.nonce().clone();
        badNonce[0] ^= 1;
        ReasonCipherService.Ciphertext bad = new ReasonCipherService.Ciphertext(ct.data(), badNonce);
        assertThrows(BusinessException.class, () -> service.decrypt(bad, 100L, 1));
    }

    @Test
    void aadBindingRejectsOtherRequestOrRevision() {
        byte[] plaintext = "AAD 绑定原因".getBytes(StandardCharsets.UTF_8);
        ReasonCipherService.Ciphertext ct = service.encrypt(plaintext, 100L, 1);
        assertThrows(BusinessException.class, () -> service.decrypt(ct, 101L, 1));
        assertThrows(BusinessException.class, () -> service.decrypt(ct, 100L, 2));
    }

    @Test
    void missingKeyFailsClosed() {
        assertThrows(IllegalStateException.class, () -> new ReasonCipherService(null));
        assertThrows(IllegalStateException.class, () -> new ReasonCipherService("  "));
    }

    @Test
    void malformedBase64KeyFailsClosed() {
        assertThrows(IllegalStateException.class, () -> new ReasonCipherService("not-base64!!"));
    }

    @Test
    void wrongKeyLengthFailsClosed() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class, () -> new ReasonCipherService(shortKey));
    }

    @Test
    void nullCiphertextDecryptRejected() {
        assertThrows(BusinessException.class, () -> service.decrypt(null, 100L, 1));
    }
}
