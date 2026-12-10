-- =============================================================
-- V5：归档时间/归档人
-- 目标库：leave_approval_demo_v1（当前 25/26 表基线）
-- 说明：只新增列；历史已归档行保持 NULL。
-- =============================================================

USE leave_approval_demo_v1;

ALTER TABLE leave_request
    ADD COLUMN archived_at DATETIME(3) NULL AFTER current_step_no,
    ADD COLUMN archived_by BIGINT NULL AFTER archived_at;
