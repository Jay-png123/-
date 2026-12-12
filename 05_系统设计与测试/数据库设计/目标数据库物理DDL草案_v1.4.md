# 高校学生请假管理系统目标数据库物理 DDL 草案

| 文档项 | 内容 |
|---|---|
| 文档编号 | DB-DDL-DRAFT-001 |
| 版本 | 1.4 |
| 状态 | 候选物理设计；按关系模型提案 v0.3 扩展为 33 表，尚未审核、未执行、未验证 |
| 对应设计 | 《数据库设计说明书》2.0；关系模型修订提案 v0.3 |
| 目标环境 | MySQL 8.0 / InnoDB / utf8mb4；目标项目实例版本未知 |
| 编制日期 | 2026-12-09 |
| 当前状态 | **设计展望，未实施**（DECISION-2026-12-09） |

> **决策（2026-12-09）**：本期验收基线为 **23 表**（`03_系统源码/database/schema_demo_v1.sql`），
> 本文 33 表模型降级为设计展望，写入论文“不足与展望”一节，不作为本期实现与验收范围。

> **重要：本文是新的论文与评审用候选物理结构设计，不是项目当前 `schema.sql`，也不是数据库迁移脚本。** 本文在已验证的 17 表基线上，按关系模型提案 v0.3 增加 16 张候选表，并扩展组织和申请版本字段，合计 33 表。DDL v1.3 的隔离验证只覆盖原 17 张表，不能作为本版的验证证据。本版 SQL 尚未审核、未执行、未连接数据库；不得将本文 SQL 粘贴到项目数据库执行。

## 1. 范围与约定

本版覆盖原 To-be v1.0 的 17 张表，并提出 16 张关系扩展表，候选合计 33 张。新增候选表为 `org_major`、`student_class_membership`、`dorm_building`、`dorm_room`、`student_dorm_assignment`、`academic_term`、`academic_period_time`、`course`、`course_offering`、`student_course_enrollment`、`course_offering_teacher`、`course_schedule_rule`、`course_session`、`course_schedule_change`、`course_schedule_change_item`、`leave_request_revision_session`。`org_class` 和 `leave_request_revision` 同时增加候选字段。未纳入 `attendance_check`、`return_reminder`、休学子系统或联席会会签成员表。

- 表及列使用小写 `snake_case`；逻辑名称与字段语义以数据库设计说明书为准。
- 主键统一使用 `BIGINT AUTO_INCREMENT`；外键列使用相同有符号 `BIGINT`。
- 时间使用 `DATETIME(3)`，由应用和数据库会话统一按 `Asia/Shanghai` 解释。
- 文本排序规则采用 `utf8mb4_0900_ai_ci`；项目负责人确认登录名不区分大小写。该规则对其他文本编码也按不区分大小写/重音比较，若业务编码要求区分大小写，需单独列列级排序规则。
- 所有外键均使用 `ON DELETE RESTRICT ON UPDATE RESTRICT`；历史记录不得级联删除。
- `CHECK` 约束依赖 MySQL 8.0.16 及以上版本实际执行；目标实例版本尚未核实。
- DDL 没有写入任何具体学校账号、角色种子、审批规则种子或真实个人数据。

## 2. DDL 草案

以下 SQL 仅供逐表审核。SQL 本身没有 `DROP`、`CREATE DATABASE`、`USE` 或数据写入语句；不得据此在任何数据库执行。

```sql
-- DESIGN DRAFT ONLY. DO NOT EXECUTE.
-- Target: MySQL 8.0 / InnoDB / utf8mb4.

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

CREATE TABLE student_class_membership (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    student_id      BIGINT NOT NULL,
    class_id        BIGINT NOT NULL,
    effective_from  DATETIME(3) NOT NULL,
    effective_to    DATETIME(3) NULL,
    assigned_by     BIGINT NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_student_class_start (student_id, effective_from),
    KEY idx_student_membership_lookup (student_id, effective_to, effective_from),
    KEY idx_class_membership_lookup (class_id, effective_to, student_id),
    CONSTRAINT chk_student_membership_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_student_membership_student FOREIGN KEY (student_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_student_membership_class FOREIGN KEY (class_id)
        REFERENCES org_class (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_student_membership_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学生单一主要班级有效期历史';

CREATE TABLE dorm_building (
    id           BIGINT NOT NULL AUTO_INCREMENT,
    zone_code    VARCHAR(24) NOT NULL,
    building_no  VARCHAR(20) NOT NULL,
    building_name VARCHAR(100) NOT NULL,
    enabled      TINYINT NOT NULL,
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                              ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_dorm_building_zone_no (zone_code, building_no),
    CONSTRAINT chk_dorm_building_zone CHECK (
        zone_code IN ('A', 'B', 'C', 'D', 'YOUTH_APARTMENT')
    ),
    CONSTRAINT chk_dorm_building_youth_no CHECK (
        zone_code <> 'YOUTH_APARTMENT' OR building_no = '1'
    ),
    CONSTRAINT chk_dorm_building_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='宿舍楼栋，青年公寓按单一楼栋表示';

CREATE TABLE dorm_room (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    building_id BIGINT NOT NULL,
    room_no     VARCHAR(20) NOT NULL,
    capacity    TINYINT UNSIGNED NOT NULL,
    enabled     TINYINT NOT NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                            ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_dorm_room_building_no (building_id, room_no),
    UNIQUE KEY uq_dorm_room_id_building (id, building_id),
    CONSTRAINT chk_dorm_room_capacity CHECK (capacity IN (4, 5, 6)),
    CONSTRAINT chk_dorm_room_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_dorm_room_building FOREIGN KEY (building_id)
        REFERENCES dorm_building (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='宿舍房间；capacity 为实际登记的 4、5 或 6 人上限';

CREATE TABLE student_dorm_assignment (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    student_id      BIGINT NOT NULL,
    room_id         BIGINT NOT NULL,
    effective_from  DATETIME(3) NOT NULL,
    effective_to    DATETIME(3) NULL,
    assigned_by     BIGINT NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_student_dorm_start (student_id, effective_from),
    KEY idx_dorm_assignment_student (student_id, effective_to, effective_from),
    KEY idx_dorm_assignment_room (room_id, effective_to, student_id),
    CONSTRAINT chk_student_dorm_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_student_dorm_student FOREIGN KEY (student_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_student_dorm_room FOREIGN KEY (room_id)
        REFERENCES dorm_room (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_student_dorm_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学生房间住宿有效期历史，不分配床位';

CREATE TABLE academic_term (
    id           BIGINT NOT NULL AUTO_INCREMENT,
    term_code    VARCHAR(40) NOT NULL,
    name         VARCHAR(100) NOT NULL,
    starts_on    DATE NOT NULL,
    ends_on      DATE NOT NULL,
    week1_monday DATE NOT NULL,
    enabled      TINYINT NOT NULL,
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_academic_term_code (term_code),
    CONSTRAINT chk_academic_term_dates CHECK (ends_on >= starts_on),
    CONSTRAINT chk_academic_term_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学期和教学周次基准';

CREATE TABLE academic_period_time (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    academic_term_id BIGINT NOT NULL,
    period_no       TINYINT UNSIGNED NOT NULL,
    starts_at_local TIME NOT NULL,
    ends_at_local   TIME NOT NULL,
    effective_from  DATE NOT NULL,
    effective_to    DATE NULL,
    source_version  VARCHAR(100) NOT NULL,
    source_ref      VARCHAR(500) NOT NULL,
    enabled         TINYINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_term_period_start (academic_term_id, period_no, effective_from),
    KEY idx_period_time_lookup (academic_term_id, period_no, enabled, effective_from, effective_to),
    CONSTRAINT chk_academic_period_no CHECK (period_no BETWEEN 1 AND 11),
    CONSTRAINT chk_academic_period_clock CHECK (ends_at_local > starts_at_local),
    CONSTRAINT chk_academic_period_validity CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT chk_academic_period_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_period_time_term FOREIGN KEY (academic_term_id)
        REFERENCES academic_term (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学期节次钟点表，午间空档不作为节次';

CREATE TABLE course (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    course_code VARCHAR(40) NOT NULL,
    name        VARCHAR(200) NOT NULL,
    enabled     TINYINT NOT NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                            ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_course_code (course_code),
    CONSTRAINT chk_course_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='课程目录';

CREATE TABLE course_offering (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    academic_term_id BIGINT NOT NULL,
    course_id       BIGINT NOT NULL,
    offering_code   VARCHAR(64) NOT NULL,
    course_sequence VARCHAR(20) NULL,
    credits         DECIMAL(4, 1) NULL,
    contact_hours   SMALLINT UNSIGNED NULL,
    enabled         TINYINT NOT NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_offering_term_code (academic_term_id, offering_code),
    UNIQUE KEY uq_offering_id_term (id, academic_term_id),
    KEY idx_offering_course (course_id, academic_term_id),
    CONSTRAINT chk_offering_credits CHECK (credits IS NULL OR credits >= 0),
    CONSTRAINT chk_offering_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_offering_term FOREIGN KEY (academic_term_id)
        REFERENCES academic_term (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_offering_course FOREIGN KEY (course_id)
        REFERENCES course (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学期课程教学班及课序号';

CREATE TABLE student_course_enrollment (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    student_id        BIGINT NOT NULL,
    course_offering_id BIGINT NOT NULL,
    effective_from    DATETIME(3) NOT NULL,
    effective_to      DATETIME(3) NULL,
    enrollment_status VARCHAR(20) NOT NULL,
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_student_offering_start (student_id, course_offering_id, effective_from),
    KEY idx_enrollment_student (student_id, enrollment_status, effective_to),
    KEY idx_enrollment_offering (course_offering_id, enrollment_status, effective_to, student_id),
    CONSTRAINT chk_enrollment_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT chk_enrollment_status CHECK (
        enrollment_status IN ('ACTIVE', 'WITHDRAWN', 'COMPLETED')
    ),
    CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_enrollment_offering FOREIGN KEY (course_offering_id)
        REFERENCES course_offering (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='学生选课有效期关系';

CREATE TABLE course_offering_teacher (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    course_offering_id BIGINT NOT NULL,
    user_role_id      BIGINT NOT NULL,
    effective_from    DATETIME(3) NOT NULL,
    effective_to      DATETIME(3) NULL,
    assigned_by       BIGINT NULL,
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_offering_teacher_start (course_offering_id, user_role_id, effective_from),
    KEY idx_offering_teacher_role (user_role_id, effective_to, course_offering_id),
    CONSTRAINT chk_offering_teacher_period CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT fk_offering_teacher_offering FOREIGN KEY (course_offering_id)
        REFERENCES course_offering (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_offering_teacher_user_role FOREIGN KEY (user_role_id)
        REFERENCES sys_user_role (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_offering_teacher_assigner FOREIGN KEY (assigned_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='课程教学班任课教师有效期关系';

CREATE TABLE course_schedule_rule (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    course_offering_id BIGINT NOT NULL,
    rule_version       INT UNSIGNED NOT NULL,
    weekday_no         TINYINT UNSIGNED NOT NULL,
    period_start_no    TINYINT UNSIGNED NOT NULL,
    period_end_no      TINYINT UNSIGNED NOT NULL,
    week_start_no      TINYINT UNSIGNED NOT NULL,
    week_end_no        TINYINT UNSIGNED NOT NULL,
    week_pattern       VARCHAR(8) NOT NULL,
    classroom          VARCHAR(100) NULL,
    effective_from     DATE NOT NULL,
    effective_to       DATE NULL,
    source_version     VARCHAR(100) NOT NULL,
    enabled            TINYINT NOT NULL,
    created_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_schedule_rule_id_offering (id, course_offering_id),
    KEY idx_schedule_rule_expand (course_offering_id, enabled, weekday_no, week_start_no, week_end_no),
    CONSTRAINT chk_schedule_rule_weekday CHECK (weekday_no BETWEEN 1 AND 7),
    CONSTRAINT chk_schedule_rule_periods CHECK (
        period_start_no BETWEEN 1 AND 11
        AND period_end_no BETWEEN period_start_no AND 11
    ),
    CONSTRAINT chk_schedule_rule_weeks CHECK (
        week_start_no >= 1 AND week_end_no >= week_start_no
    ),
    CONSTRAINT chk_schedule_rule_pattern CHECK (week_pattern IN ('ALL', 'ODD', 'EVEN')),
    CONSTRAINT chk_schedule_rule_validity CHECK (
        effective_to IS NULL OR effective_to > effective_from
    ),
    CONSTRAINT chk_schedule_rule_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT fk_schedule_rule_offering FOREIGN KEY (course_offering_id)
        REFERENCES course_offering (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='按周次、星期和节次定义的课表模板';

CREATE TABLE course_session (
    id                   BIGINT NOT NULL AUTO_INCREMENT,
    course_offering_id   BIGINT NOT NULL,
    session_date         DATE NOT NULL,
    period_no            TINYINT UNSIGNED NOT NULL,
    starts_at            DATETIME(3) NOT NULL,
    ends_at              DATETIME(3) NOT NULL,
    classroom            VARCHAR(100) NULL,
    session_kind         VARCHAR(16) NOT NULL,
    status               VARCHAR(16) NOT NULL,
    source_rule_id       BIGINT NULL,
    timetable_source_version VARCHAR(100) NOT NULL,
    created_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_session_offering_date_period (course_offering_id, session_date, period_no),
    UNIQUE KEY uq_session_id_offering (id, course_offering_id),
    KEY idx_session_date_time (session_date, starts_at, ends_at),
    KEY idx_session_offering_status_date (course_offering_id, status, session_date, period_no),
    CONSTRAINT chk_session_period_no CHECK (period_no BETWEEN 1 AND 11),
    CONSTRAINT chk_session_same_date CHECK (
        DATE(starts_at) = session_date AND DATE(ends_at) = session_date
    ),
    CONSTRAINT chk_session_time CHECK (ends_at > starts_at),
    CONSTRAINT chk_session_kind CHECK (session_kind IN ('REGULAR', 'MAKEUP', 'MOVED')),
    CONSTRAINT chk_session_status CHECK (status IN ('SCHEDULED', 'CANCELLED', 'RESCHEDULED')),
    CONSTRAINT fk_session_offering FOREIGN KEY (course_offering_id)
        REFERENCES course_offering (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_session_rule_same_offering
        FOREIGN KEY (source_rule_id, course_offering_id)
        REFERENCES course_schedule_rule (id, course_offering_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='逐日期、逐节的实际课表记录';

CREATE TABLE course_schedule_change (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    course_offering_id BIGINT NOT NULL,
    change_no          VARCHAR(64) NOT NULL,
    change_type        VARCHAR(16) NOT NULL,
    change_status      VARCHAR(16) NOT NULL,
    supersedes_change_id BIGINT NULL,
    reason             VARCHAR(500) NULL,
    source_ref         VARCHAR(200) NULL,
    recorded_by        BIGINT NULL,
    recorded_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_schedule_change_offering_no (course_offering_id, change_no),
    UNIQUE KEY uq_schedule_change_id_offering (id, course_offering_id),
    KEY idx_schedule_change_offering_status (course_offering_id, change_status, recorded_at),
    CONSTRAINT chk_schedule_change_type CHECK (change_type IN ('MOVE', 'CANCEL', 'MAKEUP')),
    CONSTRAINT chk_schedule_change_status CHECK (change_status IN ('APPLIED', 'REVERSED')),
    CONSTRAINT fk_schedule_change_offering FOREIGN KEY (course_offering_id)
        REFERENCES course_offering (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_schedule_change_supersedes
        FOREIGN KEY (supersedes_change_id, course_offering_id)
        REFERENCES course_schedule_change (id, course_offering_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_schedule_change_operator FOREIGN KEY (recorded_by)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='调课、停课和补课变更头记录';

CREATE TABLE course_schedule_change_item (
    id                   BIGINT NOT NULL AUTO_INCREMENT,
    change_id            BIGINT NOT NULL,
    course_offering_id   BIGINT NOT NULL,
    original_session_id  BIGINT NULL,
    replacement_session_id BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_change_item_original (change_id, original_session_id),
    UNIQUE KEY uq_change_item_replacement (change_id, replacement_session_id),
    KEY idx_change_item_offering_original (course_offering_id, original_session_id),
    KEY idx_change_item_offering_replacement (course_offering_id, replacement_session_id),
    CONSTRAINT chk_change_item_has_session CHECK (
        original_session_id IS NOT NULL OR replacement_session_id IS NOT NULL
    ),
    CONSTRAINT chk_change_item_distinct_sessions CHECK (
        original_session_id IS NULL OR replacement_session_id IS NULL
        OR original_session_id <> replacement_session_id
    ),
    CONSTRAINT fk_change_item_change_offering
        FOREIGN KEY (change_id, course_offering_id)
        REFERENCES course_schedule_change (id, course_offering_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_change_item_original_same_offering
        FOREIGN KEY (original_session_id, course_offering_id)
        REFERENCES course_session (id, course_offering_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_change_item_replacement_same_offering
        FOREIGN KEY (replacement_session_id, course_offering_id)
        REFERENCES course_session (id, course_offering_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='课表变更中的原课节与替代课节逐节对应';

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
    CONSTRAINT chk_leave_request_return_target CHECK (
        return_target_level IS NULL OR return_target_level >= 0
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
    major_id_snapshot        BIGINT NOT NULL,
    major_name_snapshot      VARCHAR(100) NOT NULL,
    class_id_snapshot        BIGINT NOT NULL,
    class_name_snapshot      VARCHAR(100) NOT NULL,
    leave_type_id            BIGINT NOT NULL,
    leave_type_code_snapshot VARCHAR(40) NOT NULL,
    leave_type_name_snapshot VARCHAR(100) NOT NULL,
    start_time               DATETIME(3) NOT NULL,
    end_time                 DATETIME(3) NOT NULL,
    duration_days            INT UNSIGNED NOT NULL,
    duration_policy_version  VARCHAR(40) NOT NULL,
    period_count             INT UNSIGNED NOT NULL,
    period_count_calculated  INT UNSIGNED NULL,
    timetable_check_status   VARCHAR(24) NOT NULL,
    timetable_source_version_snapshot VARCHAR(100) NULL,
    timetable_checked_at     DATETIME(3) NOT NULL,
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
    KEY idx_revision_major_submitted (major_id_snapshot, submitted_at, id),
    KEY idx_revision_timetable_status (timetable_check_status, submitted_at, id),
    CONSTRAINT chk_revision_no CHECK (revision_no > 0),
    CONSTRAINT chk_revision_time CHECK (end_time >= start_time),
    CONSTRAINT chk_revision_duration CHECK (duration_days >= 1),
    CONSTRAINT chk_revision_calculated_period_count CHECK (
        period_count_calculated IS NULL OR period_count_calculated >= 0
    ),
    CONSTRAINT chk_revision_timetable_status CHECK (
        (timetable_check_status = 'VERIFIED'
            AND period_count_calculated IS NOT NULL
            AND timetable_source_version_snapshot IS NOT NULL)
        OR
        (timetable_check_status IN ('UNAVAILABLE', 'INCOMPLETE')
            AND period_count_calculated IS NULL)
    ),
    CONSTRAINT fk_revision_request FOREIGN KEY (request_id)
        REFERENCES leave_request (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_college FOREIGN KEY (college_id_snapshot)
        REFERENCES org_college (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_major FOREIGN KEY (major_id_snapshot)
        REFERENCES org_major (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_class_college
        FOREIGN KEY (class_id_snapshot, college_id_snapshot)
        REFERENCES org_class (id, college_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_class_major
        FOREIGN KEY (class_id_snapshot, major_id_snapshot)
        REFERENCES org_class (id, major_id)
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

CREATE TABLE leave_request_revision_session (
    revision_id          BIGINT NOT NULL,
    course_session_id    BIGINT NOT NULL,
    session_date_snapshot DATE NOT NULL,
    period_no_snapshot   TINYINT UNSIGNED NOT NULL,
    starts_at_snapshot   DATETIME(3) NOT NULL,
    ends_at_snapshot     DATETIME(3) NOT NULL,
    classroom_snapshot   VARCHAR(100) NULL,
    course_code_snapshot VARCHAR(40) NOT NULL,
    course_name_snapshot VARCHAR(200) NOT NULL,
    timetable_source_version_snapshot VARCHAR(100) NOT NULL,
    created_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (revision_id, course_session_id),
    KEY idx_revision_session_date_period (session_date_snapshot, period_no_snapshot),
    KEY idx_revision_session_course_code (course_code_snapshot, revision_id),
    CONSTRAINT chk_revision_session_period CHECK (period_no_snapshot BETWEEN 1 AND 11),
    CONSTRAINT chk_revision_session_date CHECK (
        DATE(starts_at_snapshot) = session_date_snapshot
        AND DATE(ends_at_snapshot) = session_date_snapshot
    ),
    CONSTRAINT chk_revision_session_time CHECK (ends_at_snapshot > starts_at_snapshot),
    CONSTRAINT fk_revision_session_revision FOREIGN KEY (revision_id)
        REFERENCES leave_request_revision (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_revision_session_course_session FOREIGN KEY (course_session_id)
        REFERENCES course_session (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='申请版本中按课表计数的逐节证据快照';
```

## 3. 物理 DDL 不能独立保证的业务约束

以下规则必须由同一事务中的服务逻辑、发布校验或专门数据库机制保证，不能仅凭本 DDL 宣称已被数据库强制：

1. 项目负责人接受由事务保证 `leave_request.current_revision_no` 指向该申请实际版本、不建立循环外键。原因是 `leave_request` 与 `leave_request_revision` 存在创建顺序循环，而 MySQL 不支持延迟到事务提交时才检查的外键。创建/重新提交事务须先写主记录和版本，再验证指针后提交。
2. 用户角色、学院范围和班级范围的有效时间不得相互重叠。唯一键只能防止相同起始时刻重复，不能防任意区间重叠；授权写事务必须锁定相应授权对象并检查交叠，具体隔离/锁策略要在 MySQL 实测前确认。
3. `approval_rule` 区间不重叠、不留空档及通用规则与假别专属规则优先级，须在规则集发布事务检查。审批自然日按 Asia/Shanghai 本地开始、结束日期含首尾计算，结果至少为 1 个自然日；`duration_days` 保存该正整数并用于路由。`period_count` 是独立的非负整数申报值，不由自然日推算，也不用于路由；本版候选 `period_count_calculated` 必须等于逐节快照行数，且仅课表完整核验成功时有值。
4. `return_record.student_confirmed_by` 必须等于对应 `leave_request.student_id`；MySQL `CHECK` 不能查询另一张表。本草案使用外键验证用户存在，等值关系由服务层在同一写事务验证。
5. 只有销假结果 `RETURNED` 才能将状态变成 `COMPLETED`，且当前记录更新、申请状态更新、事件和审计须原子完成；状态与结果关联依赖事务业务规则。
6. `audit_log.target_type/target_id` 是多态关联，不设目标外键；`return_record_event` 只追加不更新/删除，需要应用权限、数据库账号权限或审计机制落实。
7. 账号启用、用户角色有效期、范围有效期和实际请求对象的授权链须由服务端统一检查；外键只证明关联对象存在，不表示操作者有权访问。
8. 一个启用学院至少有两个有效专业，每个启用专业至少有一个有效班级；普通外键不能保证最少子行数，组织变更事务须锁定父记录并校验，不能停用或删除最后的有效子项。
9. `student_class_membership`、`student_dorm_assignment`、选课、任课分配和作息规则的有效时间不得重叠；单列唯一键不能保证任意区间不重叠，写事务须按学生/房间/关系对象加锁检查。宿舍写事务还须锁定房间并确认同一时间的有效住宿人数不超过 `dorm_room.capacity`，容量值只能为 4、5 或 6。
10. `course_schedule_change.change_type` 必须与明细空值模式一致：MOVE 同时有原/替代课节，CANCEL 只有原节次，MAKEUP 只有替代节次；两端课节与变更头必须属于同一教学班。更正时原变更置 REVERSED 并写新变更；服务事务须保证任一原课节只有一条 APPLIED 变更。
11. 周次模板须按学期周次基准、单双周和有效节次作息展开为实际逐节课表；校历/课表导入批次不完整时，申请 revision 标记 UNAVAILABLE/INCOMPLETE，不能把无匹配课节直接当作已核验 0 节。已验证的计算值、逐节快照和申请版本在同一事务写入。

## 4. 尚未写死的约束与审核事项

| 事项 | 本草案处理 | 定稿前需要的确认 |
|---|---|---|
| `SYS_USER.student_no` 唯一性 | 已按负责人决定加唯一索引；非学生账号可为 NULL，MySQL 唯一索引允许多行 NULL | 导入账号前仍需检查存量重复学号；未连接真实库 |
| 账号和业务代码大小写 | 已按负责人决定采用 `utf8mb4_0900_ai_ci`，登录名不区分大小写 | 若具体业务编码要区分大小写，实施时对相应列另设排序规则 |
| `LEAVE_REQUEST.status` / `RETURN_RECORD.status` / `verification_mode` / `verification_result` | 保持 VARCHAR，不加封闭 CHECK 枚举 | 对照需求状态机、已实现 API 与未来状态统一定稿；DB-Q9 归档仍待定 |
| `APPROVAL_STEP.action` | 项目负责人接受 APPROVE/REJECT/RETURN/CANCELLED/SKIPPED 候选集合及 CHECK 草案 | 实现时对照批准的状态机；`CANCELLED/SKIPPED` 只能用于有留痕的终结动作 |
| `ATTACHMENT.upload_status` | 项目负责人接受 PENDING/READY/REJECTED 集合及 CHECK 草案 | DB-Q13 附件类型、大小/数量上限、检测和保留策略仍待确认 |
| 请假时长及表单“节数” | `duration_days` 为 Asia/Shanghai 本地开始、结束日期含首尾的正整数；`period_count` 为单独申报的非负整数 | 节数项目规则按《数据库设计说明书》5.4：时段与课表某节有重叠即计该节 1 节，连续课按课表节次拆分；无排课时为 0，补课依补课表。v1 不接课表，申请人填报、审批人核验；此为项目规则而非校规。 |
| 学生组织/宿舍/课表扩展 | 候选 `org_major`、学籍、宿舍、教学及快照表；房间 `capacity IN (4,5,6)` | 关系口径见提案 v0.3；具体组织、班级、房间容量、学籍、选课、课程、课表和教师数据仍需可信来源；未通过 DDL v1.3 验证 |
| 加密字段 | 按设计稿保留密文、nonce、密钥版本字段 | DB-Q6 批准加密算法、密钥托管、轮换和恢复方案后才能上线承载真实原因 |
| `current_revision_no` 参照完整性 | 项目负责人接受用事务不变量，不建循环 FK | 写入服务必须在提交前确认指针对应版本；需由实现测试覆盖 |
| 会签、代理、休学回写、提醒、逾期核实 | 不增加表或字段 | 对应 DB-Q3、Q12、Q14、Q7 与范围扩展决策 |
| 索引有效性 | 按说明书索引建议落入草案 | 用真实查询和代表性数据执行计划复核，避免索引过量 |

## 5. 与仓库当前结构的边界

- 本草案不会覆盖或替代 `03_系统源码/database/schema.sql`；其列名、表范围、数据含义和迁移状态都可能不同。
- 目标模型新增角色/范围表、申请内容版本表，并调整审批步骤、附件、销假事件和审计结构；这不是对现有库的可直接 `ALTER` 说明。
- 本草案不包含初始化数据、迁移版本号、数据回填、删除/重命名、破坏性操作或真实数据库执行命令。
- DDL v1.3 的历史隔离验证仅覆盖原 17 张表；其哈希证据边界见对应验证记录。本版 v1.4 是 33 表候选设计，新增 16 张表并扩展既有表字段，尚未静态逐列复核、未执行建表、未在数据库验证，也没有应用兼容验证。不得把本版当作对旧库的 ALTER 脚本或迁移授权。

## 6. 审核记录

下表中的项目负责人决定适用于本文列明的已确认设计口径；DDL v1.3 隔离建表结果仅限原 17 表结构验证，不构成本版 v1.4 的验证、外部数据库设计审核签署、应用兼容验证或项目数据库迁移批准。

| 评审角色 | 结论 | 日期 | 意见 |
|---|---|---|---|
| 项目负责人委托的设计 | 节数项目口径与独立 `period_count` 字段已写入本版草案 | 2026-12-08 | 依据用户明确要求由设计负责人给出合理口径；它不是学校规定，待项目负责人审阅本文档 |
| 项目负责人 | 已确认本稿列明的设计决定；其余 DB-Q 按 v1.0 范围暂缓 | 2026-12-08 | 该确认不等于项目数据库变更或迁移获准 |
| DDL 隔离验证（历史 v1.2） | MySQL 8.0.36 临时 schema 建表成功：17 张表、34 条外键约束（37 个外键列关联）、31 个 CHECK；`information_schema` 返回 70 个索引名称 | 2026-12-08 | 仅验证 v1.2；字段静态比对 17/17 张表、零字段差异；证据见 `隔离验证证据/DDL隔离验证记录_2026-12-08.md`。临时 schema 已清理，未插入应用数据、未触碰 `leave_approval` |
| DDL 隔离验证（本版 v1.3） | MySQL 8.0.36 独立空临时 schema 建表成功：17 张表、34 条外键约束、31 个 CHECK、54 个索引名称；4 个变更字段与说明书一致 | 2026-12-08 | 未插入数据、未触碰现有库或迁移；其余字段沿用 v1.2 静态比对，本轮未逐列复核；哈希差异口径及证据边界见隔离验证记录第 6 节。证据见 `隔离验证证据/DDL隔离验证记录_v1.3_2026-12-08.md` |
| 候选物理设计（v1.4） | 33 表候选 DDL 已形成，含组织专业层、学生班级、宿舍容量 4–6 人、课程节次、课表变更及申请节数快照 | 2026-12-09 | 仅文档设计；未审批、未连接数据库、未执行/验证 DDL；待逐列审核 |
| 业务规则确认人 | 待评审 |  |  |
| 数据库设计审核人 | 待评审 |  |  |

### 修订记录

| 版本 | 日期 | 修订说明 |
|---|---|---|
| 1.0 草案 | 2026-12-08 | 按冻结目标模型 v1.0 编制 17 张表物理 DDL 草案；列出 MySQL 无法直接强制的跨表/时间区间约束和未决审核项；未执行 DDL。 |
| 1.1 | 2026-12-08 | 根据项目负责人确认，登记自然日含首尾算法、版本指针事务校验、登录名不区分大小写、非空学号唯一、审批动作/附件状态候选枚举；其他 DB-Q 按 v1.0 范围暂缓；未执行 DDL。 |
| 1.2 | 2026-12-08 | 完成目标 DDL 静态字段比对及 MySQL 8.0.36 空隔离 schema 建表验证；补充验证边界与证据索引；未用于项目数据库或迁移。 |
| 1.3 | 2026-12-08 | 保持 17 张表范围；`duration_days` 与审批规则上下界统一为整数自然日，`period_count` 作为独立非负整数加入申请版本；登记节数项目规则及人工核验边界。后续在 MySQL 8.0.36 独立空临时 schema 成功建表；哈希差异口径已记录，但不证明执行输入与当前文件逐字节相同；未用于项目数据库或迁移。 |
| 1.4 | 2026-12-09 | 基于关系模型提案 v0.3 形成 33 表候选物理结构：增加专业、学籍、宿舍、教学课表和申请节次快照表；扩展班级和申请版本字段，房间容量候选约束为 4/5/6。未审核、未执行、未验证；DDL v1.3 的 17 表历史证据不适用于本版。 |

