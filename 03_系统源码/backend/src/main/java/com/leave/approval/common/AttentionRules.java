package com.leave.approval.common;

import java.util.ArrayList;
import java.util.List;

/**
 * 学生请假异常信号规则：把"这个学生是不是需要老师关注"从感觉变成可解释的判断。
 *
 * <p>设计取舍：不做黑箱打分。每个信号都带一句人话理由，老师看到标签就知道该问什么。
 *
 * <p>信号分两类，对应老师两种完全不同的处置动作：
 * <ul>
 *   <li>{@code PATTERN}（行为模式可疑）：高频、周末搭桥、碎片化、假别集中——指向"故意请假"，
 *       动作是<b>核实</b>；</li>
 *   <li>{@code CARE}（需要关心）：累计天数偏多、单次假期偏长——指向"特殊情况"，
 *       动作是<b>问一句</b>（生病、家里有事），本身不是过错。</li>
 * </ul>
 * 因此"建议核实"必须至少命中一条 PATTERN：只有 CARE 类信号的学生只会进入"需要留意"，
 * 不会被贴上可疑标签——一次 7 天的病假不该和"每周五都请假"同等对待。
 *
 * <p>口径约定：只统计有效请假（已批准及之后的状态），待审不计入；基线取"同班有请假记录的同学"，
 * 不含从未请假的同学——否则班级越整齐，均值越低，反而把正常请假判成异常。
 *
 * <p>小样本回退：同班有请假记录的同学不足 {@value #MIN_PEERS} 人时，均值与 75 分位都不可信
 * （3 个同学里出 1 个长假就能把均值拉高一倍），此时改用绝对阈值，避免小学期/小班被误判。
 */
public final class AttentionRules {

    /** 基线可比的最少人数；低于此数只认绝对阈值。 */
    private static final int MIN_PEERS = 5;
    /** 高频：次数下限（低于 3 次谈不上高频）与相对班均的倍数。 */
    private static final int FREQ_FLOOR = 3;
    private static final double FREQ_MULT = 2.0;
    /** 小样本下的高频绝对阈值。 */
    private static final int FREQ_ABS = 4;
    /** 累计偏多：天数下限、相对班均的倍数。 */
    private static final double DAYS_FLOOR = 3;
    private static final double DAYS_MULT = 1.8;
    /** 小样本下的累计天数绝对阈值。 */
    private static final double DAYS_ABS = 5;
    /** 单次偏长：一周及以上才算长假（5 天常常是"事假 + 周末"的正常组合）。 */
    private static final double LONG_DAYS = 7;

    /** 班级基线：同班有请假记录同学的平均次数 / 平均天数 / 天数 75 分位。 */
    public record Baseline(double avgTimes, double avgDays, double p75Days, int peers) {}

    /** 单条信号：code 供前端做颜色/图标，label 给老师看，reason 说明"为什么被标出来"，kind 决定处置动作。 */
    public record Signal(String code, String label, String reason, String kind) {
        public static final String PATTERN = "PATTERN";
        public static final String CARE = "CARE";
    }

    private AttentionRules() {
    }

    /**
     * 判定一个学生的关注信号。
     *
     * @param times        区间内有效请假次数
     * @param days         区间内有效请假累计天数
     * @param maxDays      单次最长天数
     * @param bridgeCount  起止日期落在周一或周五的请假次数（周末搭桥）
     * @param shortCount   单次不超过 0.5 天的请假次数（碎片化）
     * @param topType      请假最多的假别名称
     * @param topTypeCount 该假别次数
     * @param baseline     班级基线
     * @param period       时间口径称谓：月度台账传"本月"，任意区间传"区间内"
     */
    public static List<Signal> evaluate(int times, double days, double maxDays,
                                        int bridgeCount, int shortCount,
                                        String topType, int topTypeCount,
                                        Baseline baseline, String period) {
        return evaluate(times, days, maxDays, bridgeCount, shortCount, topType, topTypeCount,
                baseline, period, true);
    }

    /**
     * 同上，但可指定当前岗位是否能查看请假事由。
     *
     * <p>考勤、查寝等岗位默认看不到请假原因，提示语只能是“核实返校/在校情况”；
     * 若写“核实事由”，等于让没有权限的岗位去做它做不到的判断。
     */
    public static List<Signal> evaluate(int times, double days, double maxDays,
                                        int bridgeCount, int shortCount,
                                        String topType, int topTypeCount,
                                        Baseline baseline, String period,
                                        boolean reasonVisible) {
        List<Signal> out = new ArrayList<>();
        if (times <= 0) {
            return out;
        }
        String when = period == null || period.isBlank() ? "区间内" : period;
        int peers = baseline == null ? 0 : baseline.peers();
        boolean comparable = peers >= MIN_PEERS;
        double avgTimes = baseline == null ? 0 : baseline.avgTimes();
        double avgDays = baseline == null ? 0 : baseline.avgDays();
        double p75Days = baseline == null ? 0 : baseline.p75Days();

        // 1) 高频请假：次数明显高于同班水平。倍数取 2 倍而不是 1.5 倍——
        //    班均 1.5 次时 1.5 倍只有 2.25 次，向下取整后等于"3 次就算异常"，门槛形同虚设。
        if (comparable
                ? (times >= FREQ_FLOOR && times >= avgTimes * FREQ_MULT)
                : times >= FREQ_ABS) {
            out.add(new Signal("HIGH_FREQ", "高频请假",
                    when + "请假 " + times + " 次"
                            + (comparable ? "，同班平均 " + one(avgTimes) + " 次" : smallSample(peers)),
                    Signal.PATTERN));
        }

        // 2) 累计偏多：天数达到班级 75 分位以上，且明显高于均值
        if (comparable
                ? (days >= DAYS_FLOOR && days >= p75Days && days > avgDays * DAYS_MULT)
                : days >= DAYS_ABS) {
            out.add(new Signal("HEAVY_DAYS", "累计偏多",
                    when + "累计 " + one(days) + " 天"
                            + (comparable ? "，同班 75% 的同学不超过 " + one(p75Days) + " 天" : smallSample(peers)),
                    Signal.CARE));
        }

        // 3) 周末搭桥：请假起止贴着周一/周五，容易形成"连休长假"
        if (times >= 3 && bridgeCount >= 2 && bridgeCount * 100 >= times * 60) {
            out.add(new Signal("BRIDGE", "周末搭桥",
                    bridgeCount + " 次请假在周一或周五开始或结束，可结合具体日期核对",
                    Signal.PATTERN));
        }

        // 4) 碎片化：频繁半天/短时请假，常见于"点名前后溜走"
        if (times >= 3 && shortCount >= 3 && shortCount * 100 >= times * 50) {
            out.add(new Signal("FRAGMENT", "碎片化请假",
                    shortCount + " 次为半天及以内，短时离校较频繁",
                    Signal.PATTERN));
        }

        // 5) 假别集中：全部申请都是同一主观假别（事假/其他），缺少任何客观凭证支撑。
        //    这里必须要求"全部"而不是"80%"——事假本来就是最常见的假别，
        //    按绝对占比判异常，等于把大多数正常请假一起标红。
        if (times >= 4 && topType != null && topTypeCount >= times
                && ("事假".equals(topType) || "其他".equals(topType))) {
            out.add(new Signal("SAME_TYPE", "假别集中",
                    when + " " + times + " 次请假均为" + topType + "；假别相同不代表事由相同",
                    Signal.PATTERN));
        }

        // 6) 单次偏长：单次达到一周及以上，属于需要核实的长期离校
        if (maxDays >= LONG_DAYS) {
            out.add(new Signal("LONG_SINGLE", "单次偏长",
                    reasonVisible
                            ? "单次最长 " + one(maxDays) + " 天，建议核实返校与在校情况，并结合请假事由判断"
                            : "单次最长 " + one(maxDays) + " 天，建议核实返校与在校情况；本岗位不可查看请假事由，如需了解请联系辅导员",
                    Signal.CARE));
        }
        return out;
    }

    /**
     * 关注等级。
     *
     * <p>规则：3 条及以上直接"建议核实"；2 条须含至少一条行为模式信号；只有 1 条或全是
     * "需要关心"类信号的，进"需要留意"。这样名单第一屏永远是可动作的可疑个案，
     * 而"请了长假"的学生不会被混在里面当问题学生。
     */
    public static String levelOf(List<Signal> signals) {
        if (signals == null || signals.isEmpty()) {
            return "NORMAL";
        }
        if (signals.size() >= 3) {
            return "HIGH";
        }
        if (signals.size() >= 2
                && signals.stream().anyMatch(s -> Signal.PATTERN.equals(s.kind()))) {
            return "HIGH";
        }
        return "WATCH";
    }

    /** 小样本说明：把"为什么不和同班比"写进理由，老师才知道这条是按绝对值判的。 */
    private static String smallSample(int peers) {
        return "（同班请过假的同学仅 " + peers + " 人，样本太小不作对比，按绝对值判断）";
    }

    /** 天数保留一位小数，整数不显示 .0。 */
    private static String one(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.001) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.format("%.1f", v);
    }
}
