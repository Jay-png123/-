-- =============================================================
-- V7：固定班次请假 + 离校/返校信息
-- 目标库：leave_approval_demo_v1
-- 说明：新增请假日期、班次、是否离校、离校/返校时间、去向字段。
-- 历史存量数据的 start_time/end_time 保留；新申请按固定班次写入。
-- =============================================================

USE leave_approval_demo_v1;

ALTER TABLE leave_request_revision
    ADD COLUMN leave_date DATE NULL COMMENT '请假日期' AFTER end_time,
    ADD COLUMN period_slot VARCHAR(10) NULL COMMENT '班次：MORNING/AFTERNOON/EVENING' AFTER leave_date,
    ADD COLUMN off_campus VARCHAR(3) NULL COMMENT '是否离校：YES/NO' AFTER period_slot,
    ADD COLUMN departure_time DATETIME(3) NULL COMMENT '离校时间' AFTER off_campus,
    ADD COLUMN planned_return_time DATETIME(3) NULL COMMENT '计划返校时间' AFTER departure_time,
    ADD COLUMN destination VARCHAR(200) NULL COMMENT '外出地点/去向' AFTER planned_return_time;
