-- =============================================================
-- V6：账号令牌版本号，改密后旧令牌立即失效
-- 目标库：leave_approval_demo_v1（当前 25 表基线）
-- 说明：只新增列，默认 0；不需要回填。
-- =============================================================

USE leave_approval_demo_v1;

ALTER TABLE sys_user
    ADD COLUMN token_version INT NOT NULL DEFAULT 0 COMMENT '改密后自增，使旧令牌失效'
    AFTER must_change_password;
