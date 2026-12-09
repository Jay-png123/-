-- =============================================================
-- 【历史基线】本脚本对应 v1 之前的 12/13 表模型，仅作版本留档。
-- 当前演示库（17 表目标模型）请使用 schema_demo_v1.sql + seed_demo_v1.sql。
-- 新环境不要执行本脚本；本系统已不再连接 leave_approval 旧库。
-- =============================================================
-- =============================================================
-- 高校学生请假管理系统 数据库建表脚本（MySQL 8.0）
-- 版本：v0.1  日期：2026-12-07
-- 说明：仅使用虚构演示数据。分级审批区间与岗位、>6 周转休学流程已由流程图确认，尚未实现；当前规则为演示配置。
-- 待确认细节：天数计算口径、返校“三日”计算方式等（见进度清单 Q4）。
-- 字符集：utf8mb4；引擎：InnoDB。
-- =============================================================

-- 正常初始化脚本：只在库不存在时建库、建表，不删除既有数据库与数据。
-- 如需清空重建整个库，请单独执行 reset_database.sql（破坏性重置）。
CREATE DATABASE IF NOT EXISTS leave_approval DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE leave_approval;

-- -------------------------------------------------------------
-- 1. 组织：学院 / 年级 / 班级
-- -------------------------------------------------------------
CREATE TABLE org_college (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '学院ID',
    name        VARCHAR(100) NOT NULL COMMENT '学院名称',
    remark      VARCHAR(255) NULL COMMENT '备注',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学院表';

CREATE TABLE org_class (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '班级ID',
    college_id  BIGINT       NOT NULL COMMENT '所属学院',
    grade       VARCHAR(20)  NOT NULL COMMENT '年级，如 2024',
    name        VARCHAR(100) NOT NULL COMMENT '班级名称',
    head_teacher_id BIGINT   NULL COMMENT '班主任/辅导员（关联教职工）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_class_college (college_id),
    KEY idx_class_grade (grade),
    KEY idx_class_head_teacher (head_teacher_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='班级表';

-- -------------------------------------------------------------
-- 2. 用户与角色
-- -------------------------------------------------------------
CREATE TABLE sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username      VARCHAR(50)  NOT NULL COMMENT '登录账号（虚构）',
    password_hash VARCHAR(100) NOT NULL COMMENT '密码哈希（BCrypt）',
    real_name     VARCHAR(50)  NOT NULL COMMENT '姓名（虚构）',
    role_code     VARCHAR(30)  NOT NULL COMMENT '角色编码 STUDENT/TEACHER/ATTENDANCE/DORM/MANAGER/ADMIN',
    college_id    BIGINT       NULL COMMENT '授权范围：学院',
    class_id      BIGINT       NULL COMMENT '授权范围：班级（学生必填）',
    student_no    VARCHAR(30)  NULL COMMENT '学号（虚构，学生）',
    phone         VARCHAR(30)  NULL COMMENT '联系方式（演示虚构，可留空）',
    enabled       TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用 1是0否',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    KEY idx_user_class (class_id),
    KEY idx_user_role (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- -------------------------------------------------------------
-- 3. 请假类型与审批规则（演示可配置）
-- -------------------------------------------------------------
CREATE TABLE leave_type (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(30)  NOT NULL COMMENT '假别编码 SICK/PERSONAL/LEAVE_OTHER',
    name        VARCHAR(50)  NOT NULL COMMENT '假别名称',
    need_attachment TINYINT  NOT NULL DEFAULT 0 COMMENT '是否需附证明 1是0否',
    sort_no     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_type_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='请假类型表';

CREATE TABLE approval_rule (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(100) NOT NULL COMMENT '规则名称',
    leave_type_id BIGINT       NULL COMMENT '适用假别，空为通用',
    step_no       INT          NOT NULL COMMENT '审批顺序，从1开始',
    approver_role VARCHAR(30)  NOT NULL COMMENT '该节点审批角色',
    approver_user_id BIGINT    NULL COMMENT '指定审批人，空则按角色/范围匹配',
    visible_reason TINYINT     NOT NULL DEFAULT 1 COMMENT '本节点是否可见原因',
    visible_attachment TINYINT  NOT NULL DEFAULT 0 COMMENT '本节点是否可见医疗附件',
    enabled       TINYINT      NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    KEY idx_rule_type (leave_type_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='审批规则表（分级规则已确认待实现，当前为演示配置）';

-- -------------------------------------------------------------
-- 4. 请假申请主表
-- -------------------------------------------------------------
CREATE TABLE leave_request (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '申请ID',
    request_no    VARCHAR(30)  NOT NULL COMMENT '申请单号',
    student_id    BIGINT       NOT NULL COMMENT '学生用户ID',
    class_id      BIGINT       NOT NULL COMMENT '申请时班级',
    leave_type_id BIGINT       NOT NULL COMMENT '假别',
    start_time    DATETIME     NOT NULL COMMENT '请假开始时间',
    end_time      DATETIME     NOT NULL COMMENT '请假结束时间',
    days          DECIMAL(4,1) NOT NULL COMMENT '请假天数',
    reason        TEXT         NOT NULL COMMENT '请假原因（敏感，按权限访问）',
    status        VARCHAR(20)  NOT NULL COMMENT '状态 DRAFT/PENDING/APPROVED/REJECTED/RETURNED/REVOKED/ON_LEAVE/COMPLETED/ARCHIVED',
    current_step  INT          NOT NULL DEFAULT 0 COMMENT '当前审批节点序号',
    parent_id     BIGINT       NULL COMMENT '续假关联原申请ID',
    reject_reason VARCHAR(500) NULL COMMENT '驳回/退回说明',
    archived      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否归档 1是0否',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_request_no (request_no),
    KEY idx_req_student (student_id),
    KEY idx_req_class (class_id),
    KEY idx_req_status (status),
    KEY idx_req_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='请假申请表';

-- -------------------------------------------------------------
-- 5. 审批步骤记录
-- -------------------------------------------------------------
CREATE TABLE approval_step (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    request_id    BIGINT       NOT NULL,
    step_no       INT          NOT NULL COMMENT '节点序号',
    approver_id   BIGINT       NULL COMMENT '审批人，空为待处理',
    action        VARCHAR(20)  NULL COMMENT 'APPROVE/REJECT/RETURN，空为待处理',
    comment       VARCHAR(500) NULL COMMENT '审批意见',
    visible_reason TINYINT     NOT NULL DEFAULT 1,
    visible_attachment TINYINT  NOT NULL DEFAULT 0,
    acted_at      DATETIME     NULL COMMENT '处理时间',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_step_request (request_id),
    KEY idx_step_approver (approver_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='审批步骤记录表';

-- -------------------------------------------------------------
-- 6. 销假/返校记录（双阶段：学生确认 + 班级辅导员核验）
-- -------------------------------------------------------------
CREATE TABLE return_record (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    request_id    BIGINT       NOT NULL COMMENT '对应请假申请，一条申请至多一条销假记录',
    status        VARCHAR(24)  NOT NULL COMMENT 'WAITING_COUNSELOR/FOLLOW_UP/COMPLETED',
    verification_mode VARCHAR(32) NOT NULL COMMENT 'STUDENT_AND_COUNSELOR/COUNSELOR_OVERDUE_MANUAL',
    student_reported_return_time DATETIME NULL COMMENT '学生申报的实际返校时间',
    student_confirmed_by BIGINT NULL COMMENT '学生确认人，须等于申请人',
    student_confirmed_at DATETIME NULL COMMENT '学生确认时间',
    actual_return_time DATETIME NULL COMMENT '辅导员最终核实的实际返校时间',
    verification_result VARCHAR(24) NULL COMMENT 'RETURNED/NOT_RETURNED/UNABLE_TO_VERIFY/DATE_DISCREPANCY',
    counselor_id  BIGINT       NULL COMMENT '核验辅导员',
    counselor_verified_at DATETIME NULL COMMENT '辅导员核验时间',
    note          VARCHAR(500) NULL COMMENT '学生说明',
    counselor_note VARCHAR(500) NULL COMMENT '辅导员核验/跟进说明',
    operator_id   BIGINT       NOT NULL COMMENT '首次创建记录的操作者',
    version       BIGINT       NOT NULL DEFAULT 0 COMMENT '乐观锁版本号，条件更新时自增',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_return_request (request_id),
    KEY idx_return_counselor_status (counselor_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='返校销假当前记录';

CREATE TABLE return_record_event (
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

-- 注：return_reminder（逾期提醒 outbox）因“三日”期限规则尚未确认，暂不创建；待口径确认后版本化追加。

-- -------------------------------------------------------------
-- 7. 附件元数据（文件存本地受保护目录，不入库）
-- -------------------------------------------------------------
CREATE TABLE attachment (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    request_id    BIGINT       NOT NULL,
    file_name     VARCHAR(255) NOT NULL COMMENT '原始文件名',
    stored_path   VARCHAR(500) NOT NULL COMMENT '受保护存储相对路径',
    file_size     BIGINT       NOT NULL DEFAULT 0,
    mime_type     VARCHAR(100) NULL,
    is_medical    TINYINT      NOT NULL DEFAULT 0 COMMENT '是否病假/医疗附件',
    uploader_id   BIGINT       NOT NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_att_request (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='附件元数据表';

CREATE TABLE attachment_access_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    attachment_id BIGINT       NOT NULL,
    operator_id   BIGINT       NOT NULL,
    access_action VARCHAR(20)  NOT NULL COMMENT 'VIEW/DOWNLOAD',
    granted       TINYINT      NOT NULL DEFAULT 1 COMMENT '是否放行',
    accessed_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_log_att (attachment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='附件访问审计表';

-- -------------------------------------------------------------
-- 8. 操作审计日志
-- -------------------------------------------------------------
CREATE TABLE audit_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    operator_id   BIGINT       NULL,
    action        VARCHAR(50)  NOT NULL COMMENT '操作类型',
    target_type   VARCHAR(30)  NULL COMMENT '对象类型',
    target_id     BIGINT       NULL,
    detail        VARCHAR(1000) NULL,
    ip            VARCHAR(50)  NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_operator (operator_id),
    KEY idx_audit_action (action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作审计日志表';

-- -------------------------------------------------------------
-- 9. 考勤/查寝核对记录（P1 预留）
-- -------------------------------------------------------------
CREATE TABLE attendance_check (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    request_id    BIGINT       NOT NULL,
    checker_id    BIGINT       NOT NULL,
    check_type    VARCHAR(20)  NOT NULL COMMENT 'ATTENDANCE/DORM',
    check_result  VARCHAR(30)  NULL COMMENT 'MATCH/MISMATCH/UNKNOWN',
    note          VARCHAR(500) NULL,
    checked_at    DATETIME     NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_att_check_request (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='考勤/查寝核对记录表';
