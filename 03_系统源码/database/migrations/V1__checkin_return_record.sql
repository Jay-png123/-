-- =============================================================
-- 【历史/停用】当前 25 表演示库不要执行：schema_demo_v1.sql 已含双阶段列，
-- 且本脚本未补齐 student_note/created_by/operator_role_code。详见 migrations/README.md。
-- 版本化迁移 V1：返校销假双阶段记录（旧 6 列基线）
-- 依据：《05_系统设计与测试/需求分析/返校销假流程与数据设计.md》v1.0
-- 说明：
--   1. 本脚本为保留现有数据的增量迁移（ALTER / CREATE），不 DROP 表、不删除既有数据。
--   2. 需在已存在 leave_approval 的数据库上按版本顺序执行；本仓库未接入 Flyway/Liquibase，
--      迁移由人工按文件名顺序审查并执行。
--   3. 演示库业务表当前为空；若真实库已有旧版 return_record 记录：
--      a) 旧结构只有实际返校时间与登记人，无法据此推断学生是否签字、辅导员是否核验，
--         历史记录的状态/模式回填口径须先由业务确认，本脚本不推断、不自动回填；
--      b) 若存在同一 request_id 多条旧记录，唯一索引将无法建立；去重/保留方案确认前不得执行。
--      满足以上条件前，本迁移不得在含旧记录的数据库上运行。
--   4. return_reminder（逾期提醒 outbox）因“三日”期限规则尚未确认，本迁移不创建；
--      待提醒口径确认后另行版本化追加。
--   5. 关联完整性由服务层严格校验（与现有 schema 风格一致，未在此迁移中追加外键约束）。
-- =============================================================

USE leave_approval;

-- [迁移前诊断 1] 旧记录行数：非 0 时须先确认历史回填口径，再继续。
SELECT COUNT(*) AS legacy_row_count FROM return_record;

-- [迁移前诊断 2] 重复申请记录检查：若下列查询返回任何行，唯一索引将建立失败；
-- 须先按已确认的去重/保留方案处理（本脚本不自动删除任何行），再执行后续 ALTER。
SELECT request_id, COUNT(*) AS cnt
FROM return_record
GROUP BY request_id
HAVING COUNT(*) > 1;

-- 扩展销假当前记录：双签字段、核验结果、跟进状态与唯一约束
-- 注意：status / verification_mode 的默认值仅作用于迁移后新插入的记录；
-- 既有旧行的状态须按确认后的回填方案更新，不得默认为“待辅导员核验”。
ALTER TABLE return_record
    ADD COLUMN status VARCHAR(24) NOT NULL DEFAULT 'WAITING_COUNSELOR'
        COMMENT 'WAITING_COUNSELOR/FOLLOW_UP/COMPLETED' AFTER request_id,
    ADD COLUMN verification_mode VARCHAR(32) NOT NULL DEFAULT 'STUDENT_AND_COUNSELOR'
        COMMENT 'STUDENT_AND_COUNSELOR/COUNSELOR_OVERDUE_MANUAL' AFTER status,
    ADD COLUMN student_reported_return_time DATETIME NULL COMMENT '学生申报的实际返校时间' AFTER verification_mode,
    ADD COLUMN student_confirmed_by BIGINT NULL COMMENT '学生确认人，须等于申请人' AFTER student_reported_return_time,
    ADD COLUMN student_confirmed_at DATETIME NULL COMMENT '学生确认时间' AFTER student_confirmed_by,
    MODIFY COLUMN actual_return_time DATETIME NULL COMMENT '辅导员最终核实的实际返校时间',
    ADD COLUMN verification_result VARCHAR(24) NULL
        COMMENT 'RETURNED/NOT_RETURNED/UNABLE_TO_VERIFY/DATE_DISCREPANCY' AFTER actual_return_time,
    ADD COLUMN counselor_id BIGINT NULL COMMENT '核验辅导员' AFTER verification_result,
    ADD COLUMN counselor_verified_at DATETIME NULL COMMENT '辅导员核验时间' AFTER counselor_id,
    ADD COLUMN counselor_note VARCHAR(500) NULL COMMENT '辅导员核验/跟进说明' AFTER counselor_verified_at,
    ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP AFTER created_at,
    DROP KEY idx_return_request,
    ADD UNIQUE KEY uk_return_request (request_id),
    ADD KEY idx_return_counselor_status (counselor_id, status);

-- 销假不可变业务事件（只追加）
CREATE TABLE IF NOT EXISTS return_record_event (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    request_id          BIGINT       NOT NULL COMMENT '对应请假申请',
    return_record_id    BIGINT       NULL COMMENT '对应销假主记录',
    event_type          VARCHAR(32)  NOT NULL COMMENT 'STUDENT_CONFIRMED/COUNSELOR_VERIFIED/OVERDUE_REVIEWED/FOLLOW_UP_RECORDED/REMINDER_SENT/RETURN_COMPLETED',
    operator_id         BIGINT       NULL COMMENT '操作者，系统事件为空',
    operator_role       VARCHAR(30)  NULL COMMENT '动作发生时角色快照',
    result              VARCHAR(24)  NULL COMMENT '结构化核验结果',
    reported_return_time DATETIME    NULL COMMENT '本次动作涉及的返校时间快照',
    note                VARCHAR(500) NULL COMMENT '仅记录销假处理所需信息',
    occurred_at         DATETIME     NOT NULL COMMENT '业务动作发生时间',
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_return_event_request_time (request_id, occurred_at),
    KEY idx_return_event_record_time (return_record_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='返校销假不可变业务事件';
