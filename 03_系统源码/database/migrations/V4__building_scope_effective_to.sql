-- =============================================================
-- V4：给查寝楼栋范围补 effective_to，支持调岗/到期失效
-- 目标库：leave_approval_demo_v1（当前 25 表基线）
-- 说明：只新增列；历史行 effective_to 为 NULL 表示长期有效。
-- =============================================================

USE leave_approval_demo_v1;

ALTER TABLE user_building_scope
    ADD COLUMN effective_to DATETIME(3) NULL AFTER effective_from;
