package com.leave.approval.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 关注信号规则的不变量：宁可漏判也不误判。
 *
 * <p>这些用例守护三条产品约束：
 * <ol>
 *   <li>只有"行为模式"信号才可能被判为"建议核实"，连续请长假的好学生不进可疑名单；</li>
 *   <li>同班可比样本不足时退回绝对阈值，并在理由里说明，不许拿 3 个人的均值当基准；</li>
 *   <li>每条信号都必须给出可核对的人话理由，不能只有一个分数。</li>
 * </ol>
 */
class AttentionRulesTest {

    private static AttentionRules.Baseline baseline(double avgTimes, double avgDays, double p75Days, int peers) {
        return new AttentionRules.Baseline(avgTimes, avgDays, p75Days, peers);
    }

    private static List<String> codes(List<AttentionRules.Signal> signals) {
        return signals.stream().map(AttentionRules.Signal::code).toList();
    }

    @Test
    @DisplayName("A-01 本月没请假不产生任何信号")
    void noLeaveNoSignal() {
        assertTrue(AttentionRules.evaluate(0, 0, 0, 0, 0, null, 0,
                baseline(1, 2, 2, 8), "本月").isEmpty());
        assertEquals("NORMAL", AttentionRules.levelOf(List.of()));
    }

    @Test
    @DisplayName("A-02 高频按同班倍数判定，且只有一条信号时只进「需要留意」")
    void highFrequencyAloneStaysWatch() {
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(5, 3, 2, 0, 0,
                "病假", 1, baseline(1.2, 2, 2.5, 8), "本月");
        assertEquals(List.of("HIGH_FREQ"), codes(signals));
        assertEquals("WATCH", AttentionRules.levelOf(signals));
        assertTrue(signals.get(0).reason().contains("同班平均 1.2 次"), signals.get(0).reason());
    }

    @Test
    @DisplayName("A-03 两条信号且含行为模式，判为建议核实")
    void twoSignalsWithPatternBecomeHigh() {
        // 4 次里有 3 次贴着周一/周五 → 高频 + 周末搭桥；天数不高所以不叠加累计信号
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(5, 2.5, 2, 3, 0,
                "事假", 2, baseline(1.2, 2, 2.5, 8), "本月");
        assertEquals(List.of("HIGH_FREQ", "BRIDGE"), codes(signals));
        assertEquals("HIGH", AttentionRules.levelOf(signals));
    }

    @Test
    @DisplayName("A-04 只有「需要关心」类信号（累计偏多 + 单次偏长）不判可疑")
    void careOnlySignalsNeverHigh() {
        // 8 天 / 单次 7 天：值得问一句，但不是可疑
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(2, 8, 7, 0, 0,
                "病假", 2, baseline(1, 2, 2, 8), "本月");
        assertEquals(List.of("HEAVY_DAYS", "LONG_SINGLE"), codes(signals));
        assertTrue(signals.stream().allMatch(s -> AttentionRules.Signal.CARE.equals(s.kind())));
        assertEquals("WATCH", AttentionRules.levelOf(signals));
    }

    @Test
    @DisplayName("A-05 同班样本不足 5 人时改用绝对阈值，并把原因写进理由")
    void smallSampleFallsBackToAbsoluteThreshold() {
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(4, 2, 1, 0, 0,
                "事假", 1, baseline(1, 1, 1, 3), "本月");
        assertEquals(List.of("HIGH_FREQ"), codes(signals));
        assertTrue(signals.get(0).reason().contains("样本太小"), signals.get(0).reason());
    }

    @Test
    @DisplayName("A-06 同班样本不足时 3 次不触发高频（绝对阈值为 4 次）")
    void smallSampleDoesNotFlagThreeTimes() {
        assertTrue(AttentionRules.evaluate(3, 2, 1, 0, 0, "事假", 1,
                baseline(1, 1, 1, 3), "本月").isEmpty());
    }

    @Test
    @DisplayName("A-07 累计天数须同时超过 75 分位与班均 1.8 倍")
    void heavyDaysNeedsBothP75AndMean() {
        // 5.5 天：过 75 分位(5)、未过均值 1.8 倍(5.4→5.5 过) —— 取 5.4 观察边界
        assertTrue(codes(AttentionRules.evaluate(2, 5.4, 3, 0, 0, "病假", 1,
                baseline(3, 3, 5, 8), "本月")).isEmpty());
        assertEquals(List.of("HEAVY_DAYS"), codes(AttentionRules.evaluate(2, 5.5, 3, 0, 0,
                "病假", 1, baseline(3, 3, 5, 8), "本月")));
    }

    @Test
    @DisplayName("A-08 周末搭桥要求至少 2 次且占 60% 以上")
    void bridgeNeedsShareThreshold() {
        // 班均 3 次：4 次不构成高频，隔离出"搭桥占比"这一条规则
        assertTrue(codes(AttentionRules.evaluate(4, 2.5, 2, 2, 0, "事假", 1,
                baseline(3, 2, 2, 8), "本月")).isEmpty());
        assertEquals(List.of("BRIDGE"), codes(AttentionRules.evaluate(4, 2.5, 2, 3, 0,
                "事假", 1, baseline(3, 2, 2, 8), "本月")));
    }

    @Test
    @DisplayName("A-09 碎片化要求至少 3 次且过半为半天以内")
    void fragmentNeedsShareThreshold() {
        assertTrue(codes(AttentionRules.evaluate(4, 2, 0.5, 0, 2, null, 0,
                baseline(3, 2, 2, 8), "本月")).isEmpty());
        assertEquals(List.of("FRAGMENT"), codes(AttentionRules.evaluate(4, 2, 0.5, 0, 3,
                null, 0, baseline(3, 2, 2, 8), "本月")));
    }

    @Test
    @DisplayName("A-10 假别集中只认「全部都是事假/其他」，病假不背这个标签")
    void sameTypeOnlyForSubjectiveTypes() {
        assertEquals(List.of("SAME_TYPE"), codes(AttentionRules.evaluate(4, 1, 1, 0, 0,
                "事假", 4, baseline(3, 2, 2, 8), "本月")));
        assertTrue(codes(AttentionRules.evaluate(4, 1, 1, 0, 0, "病假", 4,
                baseline(3, 2, 2, 8), "本月")).isEmpty());
        // 4 次里只有 3 次事假，不算"集中"
        assertTrue(codes(AttentionRules.evaluate(4, 1, 1, 0, 0, "事假", 3,
                baseline(3, 2, 2, 8), "本月")).isEmpty());
    }

    @Test
    @DisplayName("A-11 三条信号直接建议核实，理由保留一位小数且整数不带 .0")
    void threeSignalsBecomeHighAndFormatNumbers() {
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(5, 8, 7, 3, 0,
                "事假", 3, baseline(2, 3, 4, 8), "本月");
        assertEquals(List.of("HIGH_FREQ", "HEAVY_DAYS", "BRIDGE", "LONG_SINGLE"), codes(signals));
        assertEquals("HIGH", AttentionRules.levelOf(signals));
        assertTrue(signals.get(1).reason().contains("累计 8 天"), signals.get(1).reason());
        assertTrue(signals.stream().noneMatch(s -> s.reason().contains(".0 天")));
    }

    @Test
    @DisplayName("A-12 时间口径称谓由调用方决定，任意区间不硬写「本月」")
    void periodLabelIsCallerProvided() {
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(5, 3, 2, 0, 0,
                "病假", 1, baseline(1, 2, 2, 8), "区间内");
        assertTrue(signals.get(0).reason().startsWith("区间内请假 5 次"), signals.get(0).reason());
    }
}
