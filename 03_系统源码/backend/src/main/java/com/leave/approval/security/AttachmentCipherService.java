package com.leave.approval.security;

import com.leave.approval.common.BusinessException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 附件静态加密服务（AES-256-GCM）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>落盘格式为 {@code MAGIC(5) | nonce(12) | ciphertext+tag}，魔数用于识别"已加密"；</li>
 *   <li>读取时若没有魔数，按历史明文处理（兼容改造前已上传的演示文件），不做明文回退写入；</li>
 *   <li>AAD 为固定常量，与存储键、附件 ID 解耦，因此退回重提可以直接复制密文字节而无需解密；</li>
 *   <li>密钥缺失或非法时构造失败，避免"能上传但不可解密"的半可用状态。</li>
 * </ul>
 *
 * <p>本实现服务于本地虚构演示数据；生产环境的密钥托管与轮换仍属待确认事项。
 */
public class AttachmentCipherService {

    public static final String KEY_VERSION = "DEMO_AES_256_GCM_V1";

    /** 加密文件头，用于区分密文与改造前的明文文件。 */
    private static final byte[] MAGIC = {'L', 'V', 'A', 'P', '1'};
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final byte[] AAD = "attachment-v1".getBytes(StandardCharsets.UTF_8);

    private final SecretKeySpec secretKey;
    private final SecureRandom random = new SecureRandom();

    public AttachmentCipherService(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException("附件加密密钥未配置（app.attachment.key-v1 或 app.reason.key-v1）");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("附件加密密钥格式非法（需 Base64 编码的 32 字节）", e);
        }
        if (raw.length != KEY_BYTES) {
            throw new IllegalStateException("附件加密密钥长度非法：需 32 字节 AES-256，实际 " + raw.length + " 字节");
        }
        this.secretKey = new SecretKeySpec(raw, "AES");
    }

    /** 是否为本服务写出的密文（历史明文文件返回 false）。 */
    public boolean isEncrypted(byte[] data) {
        if (data == null || data.length < MAGIC.length + NONCE_LENGTH) {
            return false;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    /** 加密为落盘字节。 */
    public byte[] encrypt(byte[] plaintext) {
        if (plaintext == null) {
            throw new IllegalArgumentException("待加密附件不能为空");
        }
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(AAD);
            byte[] body = cipher.doFinal(plaintext);
            byte[] out = new byte[MAGIC.length + NONCE_LENGTH + body.length];
            System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
            System.arraycopy(nonce, 0, out, MAGIC.length, NONCE_LENGTH);
            System.arraycopy(body, 0, out, MAGIC.length + NONCE_LENGTH, body.length);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("附件加密失败", e);
        }
    }

    /**
     * 解密落盘字节。
     *
     * <p>历史明文文件（无魔数）原样返回，保证改造前上传的演示附件仍可下载；
     * 密文校验失败时抛出 403，不返回部分内容。
     */
    public byte[] decrypt(byte[] stored) {
        if (stored == null) {
            throw new BusinessException(404, "附件文件已不存在");
        }
        if (!isEncrypted(stored)) {
            return stored;
        }
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            System.arraycopy(stored, MAGIC.length, nonce, 0, NONCE_LENGTH);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(AAD);
            return cipher.doFinal(stored, MAGIC.length + NONCE_LENGTH, stored.length - MAGIC.length - NONCE_LENGTH);
        } catch (Exception e) {
            throw new BusinessException(403, "附件解密失败，文件可能已被篡改");
        }
    }
}
