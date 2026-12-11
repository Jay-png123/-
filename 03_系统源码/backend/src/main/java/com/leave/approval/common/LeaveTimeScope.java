package com.leave.approval.common;

/**
 * 三套时间口径的集中定义（项目负责人 2026-12-11 确认）。
 *
 * <p>系统里不同视图按不同时间字段统计，口径必须显式区分，避免“统计 12 条 / 考勤 8 条”
 * 这类因口径不同产生的误读。各查询实现只能引用此处定义，不得另造表述。
 */
public final class LeaveTimeScope {

    private LeaveTimeScope() {
    }

    /**
     * 申请口径（统计看板）：按申请单提交时间 {@code leave_request.created_at} 归属区间。
     * 回答“这段时间内提交了多少申请”，不代表这段时间内真正在校请假的人数。
     */
    public static final String SUBMITTED_AT = "SUBMITTED_AT";

    /**
     * 请假口径（考勤 / 在校状态）：按请假起止时间与所选日期重叠判断，
     * 即 revision 的 {@code start_time} / {@code end_time} 区间相交。
     * 回答“这一天处于请假中 / 受影响节次”。
     */
    public static final String LEAVE_PERIOD = "LEAVE_PERIOD";

    /**
     * 在校口径（查寝）：按所选日期落在请假日期包含区间内判断，
     * 即 {@code leave_date} 或起止日期包含当日，用于房间在寝/请假状态。
     */
    public static final String CHECKIN_DATE = "CHECKIN_DATE";
}
