-- =============================================================
-- V8：请假时长支持半天（0.5 天）口径
-- 目标库：leave_approval_demo_v1
-- 说明：duration_days 由 INT 升级为 DECIMAL(5,1)，允许存 0.5；
--       放宽 CHECK 约束为 >= 0.5，与后端 effectiveDays 口径一致。
-- 存量全天单 duration_days 保持原值；存量半天单在重提/新单时按 0.5 落库。

ALTER TABLE leave_request_revision
    MODIFY COLUMN duration_days DECIMAL(5, 1) NOT NULL;

ALTER TABLE leave_request_revision
    DROP CHECK chk_revision_duration;

ALTER TABLE leave_request_revision
    ADD CONSTRAINT chk_revision_duration CHECK (duration_days >= 0.5);
