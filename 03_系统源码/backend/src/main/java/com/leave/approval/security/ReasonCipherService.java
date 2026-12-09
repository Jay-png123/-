package com.leave.approval.security;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import com.leave.approval.common.BusinessException;

/**
 * 本地虚构演示数据专用的原因加密服务（AES-256-GCM）。
 *
 * <p>仅用于毕业设计本地演示；生产环境的密钥托管、轮换、恢复方案仍属待确认事项，
 * 本实现不构成生产安全认证。每次加密生成新的 12 字节随机 nonce，认证标签 128 位。
 * 密钥由环境变量 {@code DEMO_REASON_KEY_V1} 经 Base64 解码为 32 字节；缺少、格式错误或
 * 长度非法时在构造阶段失败关闭，不提供明文降级、占位密文或硬编码密钥。
 *
 * <p>AAD 以稳定、可复现的编码绑定 {@code requestId} 与 {@code revisionNo}，加解密两侧一致使用。
 */
public class ReasonCipherService {

    /** 演示密钥版本标识，写入快照的 reason_key_version 字段。 */
    public static final String KEY_VERSION = "DEMO_AES_256_GCM_V1";

    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKeySpec secretKey;
    private final SecureRandom random = new SecureRandom();

    public ReasonCipherService(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException("演示原因加密密钥未配置（DEMO_REASON_KEY_V1）");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("演示原因加密密钥格式非法（需 Base64 编码的 32 字节）", e);
        }
        if (raw.length != KEY_BYTES) {
            throw new IllegalStateException("演示原因加密密钥长度非法：需 32 字节 AES-256，实际 " + raw.length + " 字节");
        }
        this.secretKey = new SecretKeySpec(raw, "AES");
    }

    /** 加密结果：GCM 输出（含认证标签）与本次随机 nonce。 */
    public record Ciphertext(byte[] data, byte[] nonce) {
    }

    /**
     * 加密请假原因。
     *
     * @param plaintext  明文原因（UTF-8）
     * @param requestId  申请 ID，绑定进 AAD
     * @param revisionNo 版本号，绑定进 AAD
     */
    public Ciphertext encrypt(byte[] plaintext, Long requestId, int revisionNo) {
        if (plaintext == null) {
            throw new IllegalArgumentException("待加密原因不能为空");
        }
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(aad(requestId, revisionNo));
            byte[] data = cipher.doFinal(plaintext);
            return new Ciphertext(data, nonce);
        } catch (Exception e) {
            throw new IllegalStateException("原因加密失败", e);
        }
    }

    /**
     * 解密请假原因。认证标签或 AAD 校验失败时拒绝解密，不向调用方泄露内部异常细节。
     */
    public byte[] decrypt(Ciphertext ciphertext, Long requestId, int revisionNo) {
        if (ciphertext == null || ciphertext.data() == null || ciphertext.nonce() == null) {
            throw new BusinessException(403, "原因数据校验失败");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, ciphertext.nonce()));
            cipher.updateAAD(aad(requestId, revisionNo));
            return cipher.doFinal(ciphertext.data());
        } catch (Exception e) {
            throw new BusinessException(403, "原因数据校验失败");
        }
    }

    /** 稳定、可复现的 AAD 编码：requestId 与 revisionNo 两侧一致。 */
    private static byte[] aad(Long requestId, int revisionNo) {
        return ("requestId:" + requestId + ":revisionNo:" + revisionNo).getBytes(StandardCharsets.UTF_8);
    }
}
