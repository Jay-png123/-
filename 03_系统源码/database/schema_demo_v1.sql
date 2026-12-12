CREATE DATABASE IF NOT EXISTS leave_approval_demo_v1 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE leave_approval_demo_v1;
-- =============================================================
-- 隔离演示库结构（目标模型 DDL v1.3 的落地版本）
-- 来源：05_系统设计与测试/数据库设计/目标数据库物理DDL草案_v1.3.md 第 2 节
-- 用途：本脚本只用于新建独立演示库 leave_approval_demo_v1；
--       不连接、不修改旧库 leave_approval，也不执行 V1/V2 迁移。
-- =============================================================

CREATE TABLE org_college (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    enabled     TINYINT NOT NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                             ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    CONSTRAINT chk_org_college_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学院主数据';

CREATE TABLE org_major (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    college_id  BIGINT NOT NULL,
    major_code  VARCHAR(40) NOT NULL,
    name        VARCHAR(100) NOT NULL,
    enabled     TINYINT NOT NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                             ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_org_major_college_code (college_id, major_code),
    UNIQUE KEY uq_org_major_id_college (id, college_id),
    KEY idx_org_major_enabled_college (enabled, college_id),
    CONSTRAINT chk_org_major_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_org_major_college FOREIGN KEY (college_id)
        REFERENCES org_college (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学院下设专业主数据';

CREATE TABLE org_class (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    college_id  BIGINT NOT NULL,
    major_id    BIGINT NOT NULL,
    grade       VARCHAR(20) NULL,
    name        VARCHAR(100) NOT NULL,
    enabled     TINYINT NOT NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                             ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_org_class_id_college (id, college_id),
    UNIQUE KEY uq_org_class_id_major (id, major_id),
    KEY idx_org_class_college_grade_name (college_id, grade, name),
    KEY idx_org_class_major_grade_name (major_id, grade, name),
    KEY idx_org_class_enabled_college (enabled, college_id),
    CONSTRAINT chk_org_class_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_org_class_college FOREIGN KEY (college_id)
        REFERENCES org_college (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_org_class_major_college FOREIGN KEY (major_id, college_id)
        REFERENCES org_major (id, college_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='班级主数据';

CREATE TABLE sys_user (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    real_name     VARCHAR(100) NOT NULL,
    student_no    VARCHAR(32) NULL,
    phone         VARCHAR(32) NULL,
    enabled       TINYINT NOT NULL,
    must_change_password TINYINT NOT NULL DEFAULT 0 COMMENT '1=首次登录必须修改密码',
    token_version  INT NOT NULL DEFAULT 0 COMMENT '改密后自增，使旧令牌失效',
    created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                               ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_sys_user_username (username),
    UNIQUE KEY uq_sys_user_student_no (student_no),
    CONSTRAINT chk_sys_user_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='登录账号与人员基本信息';

CREATE TABLE sys_role (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    role_code  VARCHAR(40) NOT NULL,
    role_name  VARCHAR(100) NOT NULL,
    enabled    TINYINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_sys_role_code (role_code),
    CONSTRAINT chk_sys_role_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='系统角色字典';

CREATE TABLE sys_user_role (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    user_id         BIGINT NOT NULL,
    role_id         BIGINT NOT NULL,
    effective_from  DATETIME(3) NOT NULL,
    effective_to    DATETIME(3) NULL,
    assigned_by     BIGINT NULL,
    assigned_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_user_role_start (user_id, role_id, effective_from),
    KEY idx_user_role_lookup (role_id, effective_to, user_id),
    CONSTRAINT chk_user_role_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_user_role_user FOREIGN KEY (user_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id)
        REFERENCES sys_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_user_role_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='用户角色有效期分配历史';

CREATE TABLE user_college_scope (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    user_role_id    BIGINT NOT NULL,
    college_id      BIGINT NOT NULL,
    effective_from  DATETIME(3) NOT NULL,
    effective_to    DATETIME(3) NULL,
    assigned_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    assigned_by     BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_college_scope_start (user_role_id, college_id, effective_from),
    KEY idx_college_scope_lookup (college_id, user_role_id, effective_to),
    CONSTRAINT chk_college_scope_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_college_scope_user_role FOREIGN KEY (user_role_id)
        REFERENCES sys_user_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_college_scope_college FOREIGN KEY (college_id)
        REFERENCES org_college (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_college_scope_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='用户角色的学院数据范围历史';

CREATE TABLE user_class_scope (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    user_role_id    BIGINT NOT NULL,
    class_id        BIGINT NOT NULL,
    effective_from  DATETIME(3) NOT NULL,
    effective_to    DATETIME(3) NULL,
    assigned_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    assigned_by     BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_class_scope_start (user_role_id, class_id, effective_from),
    KEY idx_class_scope_lookup (class_id, user_role_id, effective_to),
    CONSTRAINT chk_class_scope_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_class_scope_user_role FOREIGN KEY (user_role_id)
        REFERENCES sys_user_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_class_scope_class FOREIGN KEY (class_id)
        REFERENCES org_class (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_class_scope_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='用户角色的班级数据范围历史';

CREATE TABLE leave_type (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    code            VARCHAR(40) NOT NULL,
    name            VARCHAR(100) NOT NULL,
    need_attachment TINYINT NOT NULL,
    enabled         TINYINT NOT NULL,
    sort_no         INT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_leave_type_code (code),
    CONSTRAINT chk_leave_type_need_attachment CHECK (need_attachment IN (0, 1)),
    CONSTRAINT chk_leave_type_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='请假类型字典';

CREATE TABLE approval_rule (
    id                  BIGINT NOT NULL AUTO_INCREMENT,
    rule_set_version    INT NOT NULL,
    leave_type_id       BIGINT NULL,
    min_days            INT UNSIGNED NOT NULL,
    min_inclusive       TINYINT NOT NULL,
    max_days            INT UNSIGNED NULL,
    max_inclusive       TINYINT NOT NULL,
    route_kind          VARCHAR(32) NOT NULL,
    approver_role_id    BIGINT NULL,
    target_process_code VARCHAR(64) NULL,
    visible_reason      TINYINT NOT NULL,
    visible_attachment  TINYINT NOT NULL,
    enabled             TINYINT NOT NULL,
    effective_from      DATETIME(3) NOT NULL,
    effective_to        DATETIME(3) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_approval_rule_match (enabled, rule_set_version, effective_from, leave_type_id),
    CONSTRAINT chk_approval_rule_min_days CHECK (min_days >= 0),
    CONSTRAINT chk_approval_rule_max_days CHECK (
        max_days IS NULL OR max_days > min_days
    ),
    CONSTRAINT chk_approval_rule_flags CHECK (
        min_inclusive IN (0, 1)
        AND max_inclusive IN (0, 1)
        AND visible_reason IN (0, 1)
        AND visible_attachment IN (0, 1)
        AND enabled IN (0, 1)
    ),
    CONSTRAINT chk_approval_rule_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT chk_approval_rule_route CHECK (
        (route_kind = 'APPROVAL'
            AND approver_role_id IS NOT NULL
            AND target_process_code IS NULL)
        OR
        (route_kind = 'SUSPENSION_REFERRAL'
            AND approver_role_id IS NULL
            AND target_process_code IS NOT NULL)
    ),
    CONSTRAINT fk_approval_rule_type FOREIGN KEY (leave_type_id)
        REFERENCES leave_type (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_approval_rule_role FOREIGN KEY (approver_role_id)
        REFERENCES sys_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='分级审批与转介规则版本';

CREATE TABLE leave_request (
    id                  BIGINT NOT NULL AUTO_INCREMENT,
    request_no          VARCHAR(40) NOT NULL,
    student_id          BIGINT NOT NULL,
    parent_request_id   BIGINT NULL,
    current_revision_no INT NOT NULL,
    status              VARCHAR(32) NOT NULL,
    current_round_no    INT NOT NULL,
    current_step_no     INT NULL,
    return_target_level INT NULL COMMENT '退回目标层级：NULL/0=退回发起人（重提后从第1级重审），N=重提后从第N级重审、之前的层级沿用上一轮',
    archived_at         DATETIME(3) NULL,
    archived_by         BIGINT NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                 ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_leave_request_no (request_no),
    UNIQUE KEY uq_leave_request_id_student (id, student_id),
    KEY idx_leave_request_student_created (student_id, created_at, id),
    KEY idx_leave_request_status_updated (status, updated_at, id),
    KEY idx_leave_request_parent (parent_request_id),
    CONSTRAINT chk_leave_request_revision_no CHECK (current_revision_no > 0),
    CONSTRAINT chk_leave_request_round_no CHECK (current_round_no > 0),
    CONSTRAINT chk_leave_request_step_no CHECK (
        current_step_no IS NULL OR current_step_no > 0
    ),
    CONSTRAINT chk_leave_request_status CHECK (
        status IN ('PENDING', 'APPROVED', 'REJECTED', 'RETURNED',
                   'REVOKED', 'ON_LEAVE', 'REFERRED', 'COMPLETED', 'ARCHIVED')
    ),
    CONSTRAINT fk_leave_request_student FOREIGN KEY (student_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_leave_request_parent_same_student
        FOREIGN KEY (parent_request_id, student_id)
        REFERENCES leave_request (id, student_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='请假业务主记录';

CREATE TABLE leave_request_revision (
    id                       BIGINT NOT NULL AUTO_INCREMENT,
    request_id               BIGINT NOT NULL,
    revision_no              INT NOT NULL,
    student_name_snapshot    VARCHAR(100) NOT NULL,
    student_no_snapshot      VARCHAR(32) NULL,
    college_id_snapshot      BIGINT NOT NULL,
    college_name_snapshot    VARCHAR(100) NOT NULL,
    class_id_snapshot        BIGINT NOT NULL,
    class_name_snapshot      VARCHAR(100) NOT NULL,
    leave_type_id            BIGINT NOT NULL,
    leave_type_code_snapshot VARCHAR(40) NOT NULL,
    leave_type_name_snapshot VARCHAR(100) NOT NULL,
    start_time               DATETIME(3) NOT NULL,
    end_time                 DATETIME(3) NOT NULL,
    leave_date               DATE NULL COMMENT '请假日期',
    period_slot              VARCHAR(10) NULL COMMENT '班次：MORNING/AFTERNOON/EVENING',
    off_campus               VARCHAR(3) NULL COMMENT '是否离校：YES/NO',
    departure_time           DATETIME(3) NULL COMMENT '离校时间',
    planned_return_time      DATETIME(3) NULL COMMENT '计划返校时间',
    destination              VARCHAR(200) NULL COMMENT '外出地点/去向',
    duration_days            DECIMAL(5, 1) NOT NULL,
    duration_policy_version  VARCHAR(40) NOT NULL,
    period_count             INT UNSIGNED NOT NULL,
    schedule_missing         TINYINT NOT NULL DEFAULT 0 COMMENT '课表数据缺失：1 表示未导入选课',
    leave_courses            VARCHAR(500) NULL COMMENT '请假课程（对齐学校请假单，DDL v1.3 之外的项目增补字段）',
    reason_ciphertext        MEDIUMBLOB NOT NULL,
    reason_nonce             VARBINARY(12) NOT NULL,
    reason_key_version       VARCHAR(40) NOT NULL,
    submitted_by             BIGINT NOT NULL,
    submitted_at             DATETIME(3) NOT NULL,
    created_at               DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_revision_request_no (request_id, revision_no),
    UNIQUE KEY uq_revision_request_id (request_id, id),
    KEY idx_revision_class_submitted (class_id_snapshot, submitted_at, id),
    KEY idx_revision_college_submitted (college_id_snapshot, submitted_at, id),
    CONSTRAINT chk_revision_no CHECK (revision_no > 0),
    CONSTRAINT chk_revision_time CHECK (end_time >= start_time),
    CONSTRAINT chk_revision_duration CHECK (duration_days >= 0.5),
    CONSTRAINT fk_revision_request FOREIGN KEY (request_id)
        REFERENCES leave_request (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_college FOREIGN KEY (college_id_snapshot)
        REFERENCES org_college (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_class_college
        FOREIGN KEY (class_id_snapshot, college_id_snapshot)
        REFERENCES org_class (id, college_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_leave_type FOREIGN KEY (leave_type_id)
        REFERENCES leave_type (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_submitter FOREIGN KEY (submitted_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='请假申请提交内容版本快照';

CREATE TABLE approval_step (
    id                          BIGINT NOT NULL AUTO_INCREMENT,
    request_id                  BIGINT NOT NULL,
    revision_id                 BIGINT NOT NULL,
    round_no                    INT NOT NULL,
    step_no                     INT NOT NULL,
    rule_id                     BIGINT NULL,
    rule_set_version            INT NOT NULL,
    approver_role_id            BIGINT NOT NULL,
    approver_role_code_snapshot VARCHAR(40) NOT NULL,
    assigned_user_id            BIGINT NULL,
    `action`                    VARCHAR(24) NULL,
    comment                     VARCHAR(1000) NULL,
    visible_reason              TINYINT NOT NULL,
    visible_attachment          TINYINT NOT NULL,
    assigned_at                 DATETIME(3) NOT NULL,
    acted_at                    DATETIME(3) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_approval_step_position (request_id, revision_id, round_no, step_no),
    KEY idx_approval_step_inbox (assigned_user_id, `action`, assigned_at, id),
    KEY idx_approval_step_request_order (request_id, round_no, step_no),
    CONSTRAINT chk_approval_step_position CHECK (round_no > 0 AND step_no > 0),
    CONSTRAINT chk_approval_step_visibility CHECK (
        visible_reason IN (0, 1) AND visible_attachment IN (0, 1)
    ),
    CONSTRAINT chk_approval_step_action_time CHECK (
        (`action` IS NULL AND acted_at IS NULL)
        OR (`action` IS NOT NULL AND acted_at IS NOT NULL)
    ),
    CONSTRAINT chk_approval_step_action CHECK (
        `action` IS NULL OR `action` IN ('APPROVE', 'REJECT', 'RETURN', 'CANCELLED', 'SKIPPED', 'AUTO_PASS')
    ),
    CONSTRAINT fk_approval_step_revision_same_request
        FOREIGN KEY (request_id, revision_id)
        REFERENCES leave_request_revision (request_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_approval_step_rule FOREIGN KEY (rule_id)
        REFERENCES approval_rule (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_approval_step_role FOREIGN KEY (approver_role_id)
        REFERENCES sys_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_approval_step_assignee FOREIGN KEY (assigned_user_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='申请版本的审批节点及处理历史';

CREATE TABLE attachment (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    revision_id        BIGINT NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    storage_key        VARCHAR(200) NOT NULL,
    size_bytes         BIGINT NOT NULL,
    detected_mime      VARCHAR(100) NOT NULL,
    sha256             BINARY(32) NOT NULL,
    is_medical         TINYINT NOT NULL,
    upload_status      VARCHAR(20) NOT NULL,
    uploader_id        BIGINT NOT NULL,
    created_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_attachment_storage_key (storage_key),
    KEY idx_attachment_revision_status (revision_id, upload_status, created_at, id),
    CONSTRAINT chk_attachment_size CHECK (size_bytes > 0),
    CONSTRAINT chk_attachment_medical CHECK (is_medical IN (0, 1)),
    CONSTRAINT chk_attachment_upload_status CHECK (
        upload_status IN ('PENDING', 'READY', 'REJECTED')
    ),
    CONSTRAINT fk_attachment_revision FOREIGN KEY (revision_id)
        REFERENCES leave_request_revision (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_attachment_uploader FOREIGN KEY (uploader_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='请假附件元数据';

CREATE TABLE attachment_access_log (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    attachment_id    BIGINT NOT NULL,
    operator_id      BIGINT NULL,
    operator_role_code VARCHAR(40) NULL,
    access_action    VARCHAR(16) NOT NULL,
    result           VARCHAR(16) NOT NULL,
    accessed_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    request_trace_id VARCHAR(64) NULL,
    PRIMARY KEY (id),
    KEY idx_attachment_access_time (attachment_id, accessed_at, id),
    KEY idx_attachment_access_operator (operator_id, accessed_at, id),
    CONSTRAINT chk_attachment_access_action CHECK (
        access_action IN ('VIEW', 'DOWNLOAD')
    ),
    CONSTRAINT chk_attachment_access_result CHECK (result IN ('ALLOW', 'DENY')),
    CONSTRAINT fk_attachment_access_attachment FOREIGN KEY (attachment_id)
        REFERENCES attachment (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_attachment_access_operator FOREIGN KEY (operator_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='附件访问授权结果审计';

CREATE TABLE return_record (
    id                           BIGINT NOT NULL AUTO_INCREMENT,
    request_id                   BIGINT NOT NULL,
    status                       VARCHAR(24) NOT NULL,
    verification_mode            VARCHAR(32) NOT NULL,
    student_reported_return_time DATETIME(3) NULL,
    student_confirmed_by         BIGINT NULL,
    student_confirmed_at         DATETIME(3) NULL,
    actual_return_time           DATETIME(3) NULL,
    verification_result          VARCHAR(24) NULL,
    counselor_id                 BIGINT NULL,
    counselor_verified_at        DATETIME(3) NULL,
    student_note                 VARCHAR(1000) NULL,
    counselor_note               VARCHAR(1000) NULL,
    created_by                   BIGINT NOT NULL,
    version                      BIGINT NOT NULL DEFAULT 0,
    created_at                   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at                   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                         ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_return_record_request (request_id),
    KEY idx_return_record_status_student_time (status, student_confirmed_at, id),
    KEY idx_return_record_counselor_status_time (counselor_id, status, student_confirmed_at, id),
    CONSTRAINT chk_return_record_version CHECK (version >= 0),
    CONSTRAINT chk_return_record_status CHECK (
        status IN ('WAITING_COUNSELOR', 'FOLLOW_UP', 'COMPLETED')
    ),
    CONSTRAINT chk_return_record_mode CHECK (
        verification_mode IN ('STUDENT_AND_COUNSELOR', 'COUNSELOR_OVERDUE_MANUAL')
    ),
    CONSTRAINT chk_return_record_result CHECK (
        verification_result IS NULL OR verification_result IN
            ('RETURNED', 'NOT_RETURNED', 'UNABLE_TO_VERIFY', 'DATE_DISCREPANCY')
    ),
    CONSTRAINT fk_return_record_request FOREIGN KEY (request_id)
        REFERENCES leave_request (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_record_student_confirmer FOREIGN KEY (student_confirmed_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_record_counselor FOREIGN KEY (counselor_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_record_creator FOREIGN KEY (created_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='请假申请当前销假状态';

CREATE TABLE return_record_event (
    id                   BIGINT NOT NULL AUTO_INCREMENT,
    return_record_id     BIGINT NOT NULL,
    event_type           VARCHAR(40) NOT NULL,
    operator_id          BIGINT NULL,
    operator_role_code   VARCHAR(40) NULL,
    result               VARCHAR(24) NULL,
    reported_return_time DATETIME(3) NULL,
    note                 VARCHAR(1000) NULL,
    occurred_at          DATETIME(3) NOT NULL,
    created_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_return_event_timeline (return_record_id, occurred_at, id),
    CONSTRAINT fk_return_event_record FOREIGN KEY (return_record_id)
        REFERENCES return_record (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_event_operator FOREIGN KEY (operator_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='销假不可变事件历史';

CREATE TABLE notification (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    recipient_id  BIGINT NOT NULL,
    notice_type   VARCHAR(40) NOT NULL,
    notice_title  VARCHAR(200) NOT NULL,
    notice_content VARCHAR(500) NULL,
    related_type  VARCHAR(40) NULL,
    related_id    BIGINT NULL,
    dedup_key     VARCHAR(160) NOT NULL,
    read_at       DATETIME(3) NULL,
    created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_notification_dedup (dedup_key),
    KEY idx_notification_recipient (recipient_id, read_at, created_at, id),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='站内通知';

CREATE TABLE return_reminder (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    request_id      BIGINT NOT NULL,
    recipient_id    BIGINT NOT NULL,
    reminder_type   VARCHAR(40) NOT NULL,
    sequence_no     INT NOT NULL DEFAULT 1,
    due_at          DATETIME(3) NOT NULL,
    delivery_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempt_count   INT NOT NULL DEFAULT 0,
    last_attempt_at DATETIME(3) NULL,
    sent_at         DATETIME(3) NULL,
    last_error      VARCHAR(500) NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                 ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_return_reminder (request_id, recipient_id, reminder_type, sequence_no),
    KEY idx_return_reminder_scan (delivery_status, due_at),
    CONSTRAINT fk_return_reminder_request FOREIGN KEY (request_id)
        REFERENCES leave_request (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_reminder_recipient FOREIGN KEY (recipient_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_return_reminder_delivery CHECK (
        delivery_status IN ('PENDING', 'SENT', 'FAILED')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='返校销假提醒 outbox（站内）';

CREATE TABLE audit_log (
    id               BIGINT NOT NULL AUTO_INCREMENT,
    operator_id      BIGINT NULL,
    operator_role_code VARCHAR(40) NULL,
    action_code      VARCHAR(64) NOT NULL,
    target_type      VARCHAR(40) NOT NULL,
    target_id        BIGINT NULL,
    result           VARCHAR(16) NOT NULL,
    detail_json      JSON NULL,
    client_ip        VARCHAR(45) NULL,
    occurred_at      DATETIME(3) NOT NULL,
    request_trace_id VARCHAR(64) NULL,
    PRIMARY KEY (id),
    KEY idx_audit_time (occurred_at, id),
    KEY idx_audit_operator_time (operator_id, occurred_at, id),
    KEY idx_audit_action_time (action_code, occurred_at, id),
    KEY idx_audit_target_time (target_type, target_id, occurred_at),
    CONSTRAINT chk_audit_result CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    CONSTRAINT fk_audit_operator FOREIGN KEY (operator_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='关键业务与安全审计日志';

-- =============================================================
-- 课程、课表与宿舍（v1.1 增补：任课教师按课程查看、查寝按房间查看）
-- 说明：这是 17 表基线之外的项目增补，用于支撑"按课表自动计算受影响的
--      课程与节数"以及"任课教师/查寝人员按职责范围查看请假"两类需求。
-- =============================================================
CREATE TABLE course (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    code          VARCHAR(32)  NOT NULL,
    name          VARCHAR(100) NOT NULL,
    class_id      BIGINT       NOT NULL,
    teacher_id    BIGINT       NOT NULL,
    weekday       TINYINT      NOT NULL,
    start_period  TINYINT      NOT NULL,
    end_period    TINYINT      NOT NULL,
    classroom     VARCHAR(50)  NULL COMMENT '上课教室',
    start_week    TINYINT      NULL COMMENT '起始周',
    end_week      TINYINT      NULL COMMENT '结束周',
    parity        VARCHAR(4)   NULL DEFAULT 'ALL' COMMENT 'ALL/ODD/EVEN 单双周',
    enabled       TINYINT      NOT NULL DEFAULT 1,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_course_code_class (code, class_id),
    KEY idx_course_teacher (teacher_id),
    KEY idx_course_class (class_id),
    CONSTRAINT fk_course_class FOREIGN KEY (class_id) REFERENCES org_class (id),
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='课程与固定课表时段';

CREATE TABLE dorm_room (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    area          VARCHAR(50) NOT NULL,
    building      VARCHAR(50) NOT NULL,
    floor_no      INT         NOT NULL,
    room_no       VARCHAR(20) NOT NULL,
    capacity      TINYINT     NOT NULL DEFAULT 6,
    enabled       TINYINT     NOT NULL DEFAULT 1,
    created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_dorm_room (building, room_no),
    KEY idx_dorm_location (area, building, floor_no, room_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='宿舍房间';

CREATE TABLE student_dorm (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    student_id     BIGINT      NOT NULL,
    room_id        BIGINT      NOT NULL,
    effective_from DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_student_dorm (student_id),
    KEY idx_student_dorm_room (room_id),
    CONSTRAINT fk_student_dorm_user FOREIGN KEY (student_id) REFERENCES sys_user (id),
    CONSTRAINT fk_student_dorm_room FOREIGN KEY (room_id) REFERENCES dorm_room (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学生住宿分配';

CREATE TABLE user_building_scope (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    user_role_id   BIGINT      NOT NULL,
    building       VARCHAR(50) NOT NULL,
    effective_from DATETIME(3) NOT NULL,
    effective_to   DATETIME(3) NULL,
    assigned_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_building_scope_role (user_role_id),
    CONSTRAINT fk_building_scope_user_role FOREIGN KEY (user_role_id) REFERENCES sys_user_role (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='查寝人员的楼栋范围';

-- 作息时间：第几节对应几点到几点（学校统一，用于按时间重叠计算受影响节次）
CREATE TABLE academic_section (
    period_no  TINYINT     NOT NULL,
    start_time TIME        NOT NULL,
    end_time   TIME        NOT NULL,
    label      VARCHAR(20) NULL,
    PRIMARY KEY (period_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='作息时间';

-- 学生选课：每个学生的课表可能不同，请假影响面按个人课表计算
CREATE TABLE student_course (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    course_id  BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_student_course (student_id, course_id),
    KEY idx_student_course_course (course_id),
    CONSTRAINT fk_sc_student FOREIGN KEY (student_id) REFERENCES sys_user (id),
    CONSTRAINT fk_sc_course FOREIGN KEY (course_id) REFERENCES course (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学生选课（个人课表）';

-- =============================================================
-- 查询索引（规模化验证后补充；演示库数据量小，但保留以与生产一致）
-- =============================================================
CREATE INDEX idx_lr_student_status ON leave_request (student_id, status);
CREATE INDEX idx_lr_created ON leave_request (created_at);
