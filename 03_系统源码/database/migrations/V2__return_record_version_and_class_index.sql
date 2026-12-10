-- =============================================================
-- 【历史/停用】当前 25 表演示库不要执行：version 已存在，head_teacher_id 索引
-- 与当前 user_class_scope 授权模型不匹配。详见 migrations/README.md。
-- 版本化迁移 V2：销假记录乐观锁版本号 + 班级辅导员索引（旧基线）
-- 依据：辅导员销假待办切片约定（不新增业务表、不删除既有数据）
-- 前置条件：V1__checkin_return_record.sql 已在目标库执行。
-- 注意：
--   1. V1 的旧单步销假记录回填口径尚未确认，V1 本身仍处于阻塞状态；
--      在旧数据口径解决前，本脚本不得在含旧记录的数据库上运行。
--   2. 本脚本仅新增 version 列与索引，不修改、不删除任何既有数据。
--   3. 本脚本为可审查的增量迁移，未在真实 MySQL 上执行验证。
-- =============================================================

USE leave_approval;

-- 销假记录乐观锁版本号：核验条件更新时按 id + version + 可处理状态命中，命中后 version 自增
ALTER TABLE return_record
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0
        COMMENT '乐观锁版本号，条件更新时自增' AFTER updated_at;

-- 支持按辅导员范围查询其所带班级的待办
ALTER TABLE org_class
    ADD KEY idx_class_head_teacher (head_teacher_id);
