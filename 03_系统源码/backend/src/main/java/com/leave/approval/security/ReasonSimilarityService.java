package com.leave.approval.security;

import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 请假原因相似度：字符二元组（bigram）词频向量的余弦相似度。
 *
 * <p>设计约束与理由：
 * <ul>
 *   <li><b>无外部依赖</b>：系统要求本地可重复启动演示，不接入外部 AI/分词服务；
 *       中文短文本（一句话到两句话）用字符级 bigram 已能稳定捕捉"换词不换意"
 *       与"逐字复制"两类重复形态，不需要词典分词。</li>
 *   <li><b>可解释</b>：余弦分值在 [0,1]，答辩与论文均可直接给出公式与示例；
 *       引入深度模型反而无法向非技术评委解释判定依据。</li>
 *   <li><b>只出信号不出内容</b>：本服务只负责算分，调用方（审批相似提示）
 *       必须遵守"相似但不泄露原因内容"的对象级鉴权边界。</li>
 * </ul>
 *
 * <p>相似≠抄袭判定：高分只表示文本高度雷同，可能是"复用上次的真实理由"，
 * 也可能是套模板。结果仅供审批人参考，系统不据此自动拒批或降权。
 */
@Service
public class ReasonSimilarityService {

    /** 判定"高度相似"的建议阈值：低于此值的文本对不进入提示列表。 */
    public static final double DEFAULT_THRESHOLD = 0.7;

    /**
     * 计算两段中文短文本的相似度，返回 [0,1]。
     *
     * <p>任一文本规范化后为空（空白/标点）返回 0——空文本与任何文本都谈不上相似，
     * 不能按"向量零范数"抛异常或返回 NaN 把调用方拖进边界处理。
     */
    public double similarity(String a, String b) {
        Map<String, Integer> va = termVector(a);
        Map<String, Integer> vb = termVector(b);
        if (va.isEmpty() || vb.isEmpty()) {
            return 0.0;
        }
        long dot = 0L;
        for (Map.Entry<String, Integer> e : va.entrySet()) {
            Integer other = vb.get(e.getKey());
            if (other != null) {
                dot += (long) e.getValue() * other;
            }
        }
        double na = norm(va);
        double nb = norm(vb);
        if (na == 0 || nb == 0) {
            return 0.0;
        }
        double cos = dot / (na * nb);
        return Math.max(0.0, Math.min(1.0, cos));
    }

    /**
     * 文本指纹：供日志/审计记录"比对过哪些文本"而不落原因明文。
     * 与相似度计算共用同一规范化口径，保证审计可复现。
     */
    public String fingerprint(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return "";
        }
        return Integer.toHexString(normalized.hashCode()) + ":" + normalized.length();
    }

    private double norm(Map<String, Integer> v) {
        long sum = 0L;
        for (Integer c : v.values()) {
            sum += (long) c * c;
        }
        return Math.sqrt(sum);
    }

    private Map<String, Integer> termVector(String text) {
        String normalized = normalize(text);
        Map<String, Integer> v = new HashMap<>();
        if (normalized.isEmpty()) {
            return v;
        }
        if (normalized.length() == 1) {
            // 单字符文本没有 bigram，退化为 unigram，避免被误判为空
            v.merge(normalized, 1, Integer::sum);
            return v;
        }
        for (int i = 0; i < normalized.length() - 1; i++) {
            v.merge(normalized.substring(i, i + 2), 1, Integer::sum);
        }
        return v;
    }

    /** 规范化：全角转半角、小写、去除空白与常见标点，让"格式差异"不影响分值。 */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            if (Character.isWhitespace(c) || isPunct(c)) {
                continue;
            }
            if (c >= '\uFF01' && c <= '\uFF5E') {
                // 全角 ASCII 区转半角
                c = (char) (c - 0xFEE0);
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    private boolean isPunct(char c) {
        if (c < 128) {
            return "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~".indexOf(c) >= 0;
        }
        // 中文常用标点（逗号句号顿号引号括号省略号破折号书名号等）
        return "，。、；：？！“”‘’（）《》〈〉【】〔〕—…·～".indexOf(c) >= 0
                || (c >= 0x3000 && c <= 0x303F);
    }

    static String round(double v) {
        return String.format(Locale.ROOT, "%.4f", v);
    }
}
