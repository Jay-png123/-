package com.leave.approval.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 原因相似度算法不变量：相同文本全同、语序/格式扰动小幅下降、无关文本接近零、
 * 空文本不产生 NaN、规范化使格式差异不参与判定。
 */
class ReasonSimilarityServiceTest {

    private final ReasonSimilarityService service = new ReasonSimilarityService();

    @Test
    @DisplayName("S-01 完全相同文本相似度为 1")
    void identicalTextScoresOne() {
        String text = "感冒发热，校医院建议休息两天，诊断证明见附件。";
        assertEquals(1.0, service.similarity(text, text), 1e-9);
    }

    @Test
    @DisplayName("S-02 逐字复制仅改个别字仍为高相似")
    void copyWithMinorEditsStaysHigh() {
        String a = "感冒发热，校医院建议休息两天，诊断证明见附件。";
        String b = "感冒发烧，校医院建议休息三天，诊断证明见附件。";
        double s = service.similarity(a, b);
        assertTrue(s >= ReasonSimilarityService.DEFAULT_THRESHOLD,
                "改两三个字的复制粘贴不应低于阈值，实际 " + ReasonSimilarityService.round(s));
    }

    @Test
    @DisplayName("S-03 同一事实换措辞后相似度明显下降但仍高于无关文本")
    void paraphraseDropsButStaysAboveUnrelated() {
        String a = "感冒发热，校医院建议休息两天，诊断证明见附件。";
        String b = "身体不适前往医院就诊，医生要求在家休养两日。";
        double paraphrase = service.similarity(a, b);
        double unrelated = service.similarity(a, "家中有急事需要本人回家处理，特此请假。");
        assertTrue(paraphrase > unrelated,
                "同事实换措辞（" + ReasonSimilarityService.round(paraphrase)
                        + "）应高于无关文本（" + ReasonSimilarityService.round(unrelated) + "）");
    }

    @Test
    @DisplayName("S-04 无关文本相似度接近零且低于阈值")
    void unrelatedTextNearZero() {
        double s = service.similarity(
                "感冒发热，校医院建议休息两天，诊断证明见附件。",
                "家中有急事需要本人回家处理，特此请假。");
        assertTrue(s < 0.4, "无关文本不应有实质相似度，实际 " + ReasonSimilarityService.round(s));
    }

    @Test
    @DisplayName("S-05 空文本与任意文本相似度为 0，不抛异常不产生 NaN")
    void emptyTextScoresZero() {
        assertEquals(0.0, service.similarity(null, "家中有事"));
        assertEquals(0.0, service.similarity("   ", "家中有事"));
        assertEquals(0.0, service.similarity("感冒发热", "。！？"));
        assertTrue(Double.isFinite(service.similarity("", "")));
    }

    @Test
    @DisplayName("S-06 标点与空白差异不影响分值（规范化口径）")
    void punctuationAndWhitespaceIgnored() {
        String a = "感冒发热，校医院建议休息两天。";
        String b = "感冒发热 校医院建议休息两天";
        assertEquals(1.0, service.similarity(a, b), 1e-9);
        assertEquals(1.0, service.similarity("ＡＢＣ上午", "abc上午"), 1e-9, "全角应折算为半角");
    }

    @Test
    @DisplayName("S-07 对称性：similarity(a,b) == similarity(b,a)")
    void symmetric() {
        double ab = service.similarity("感冒发热需要休息", "家中有事需要回家");
        double ba = service.similarity("家中有事需要回家", "感冒发热需要休息");
        assertEquals(ab, ba, 1e-9);
    }

    @Test
    @DisplayName("S-08 指纹不含原文，且相同文本指纹一致")
    void fingerprintHidesContent() {
        String text = "感冒发热，校医院建议休息两天。";
        String fp = service.fingerprint(text);
        assertTrue(!fp.contains("感冒") && !fp.contains("校医院"), "指纹不得泄露原因内容");
        assertEquals(fp, service.fingerprint("感冒发热，校医院建议休息两天。"));
        assertEquals("", service.fingerprint(null));
    }
}
