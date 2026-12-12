package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 附件静态加密：往返一致、密文不可见、篡改拒绝、历史明文兼容。 */
class AttachmentCipherServiceTest {

    private static final String KEY =
            "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="; // 32 字节演示密钥

    private AttachmentCipherService cipher;

    @BeforeEach
    void setUp() {
        cipher = new AttachmentCipherService(KEY);
    }

    @Test
    @DisplayName("A-01 加密后解密，内容完全一致")
    void encryptDecryptRoundTrip() {
        byte[] plain = "%PDF-1.4\n演示附件内容".getBytes(StandardCharsets.UTF_8);
        byte[] stored = cipher.encrypt(plain);

        assertTrue(cipher.isEncrypted(stored));
        assertFalse(Arrays.equals(plain, stored));
        assertArrayEquals(plain, cipher.decrypt(stored));
    }

    @Test
    @DisplayName("A-02 密文头部不带明文特征，且不泄露原始文件头")
    void ciphertextDoesNotLeakPlaintextHeader() {
        byte[] stored = cipher.encrypt("%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        String head = new String(stored, 0, 8, StandardCharsets.ISO_8859_1);
        assertFalse(head.contains("%PDF"));
    }

    @Test
    @DisplayName("A-03 密文被篡改后拒绝解密")
    void tamperedCiphertextIsRejected() {
        byte[] stored = cipher.encrypt("hello".getBytes(StandardCharsets.UTF_8));
        stored[stored.length - 1] ^= 0x01;

        BusinessException ex = assertThrows(BusinessException.class, () -> cipher.decrypt(stored));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("A-04 改造前上传的明文文件仍可读取（向后兼容）")
    void legacyPlaintextIsPassedThrough() {
        byte[] legacy = "历史明文附件".getBytes(StandardCharsets.UTF_8);
        assertFalse(cipher.isEncrypted(legacy));
        assertArrayEquals(legacy, cipher.decrypt(legacy));
    }

    @Test
    @DisplayName("A-05 缺少或非法密钥时构造失败关闭")
    void missingKeyFailsClosed() {
        assertThrows(IllegalStateException.class, () -> new AttachmentCipherService(""));
        assertThrows(IllegalStateException.class, () -> new AttachmentCipherService("not-base64!!!"));
    }
}
