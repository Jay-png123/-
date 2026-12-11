-- =============================================================
-- V10：专业主数据 org_major + 班级挂专业 major_id（对齐 DDL v1.4）
-- 目标库：leave_approval_demo_v1
-- 两步迁移：先加可空列并回填，回填完成后再收紧 NOT NULL。
-- 回填映射为人工确认（学院 1=软件工程，学院 2=英语）；正则不进入代码。
-- =============================================================

-- 1. 专业主数据（v1.4 定义：uq(college_id, major_code)、uq(id, college_id) 供复合外键）
CREATE TABLE IF NOT EXISTS org_major (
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

-- 2. 班级先加可空 major_id
ALTER TABLE org_class ADD COLUMN major_id BIGINT NULL AFTER college_id;

-- 3. 回填专业（人工确认映射）
INSERT INTO org_major (id, college_id, major_code, name, enabled) VALUES
    (1, 1, 'SE', '软件工程', 1),
    (2, 2, 'EN', '英语', 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), enabled = VALUES(enabled);

UPDATE org_class SET major_id = 1 WHERE college_id = 1;
UPDATE org_class SET major_id = 2 WHERE college_id = 2;

-- 4. 回填完成后收紧 NOT NULL，并补索引与复合外键
ALTER TABLE org_class MODIFY COLUMN major_id BIGINT NOT NULL;
ALTER TABLE org_class ADD KEY idx_org_class_major_grade_name (major_id, grade, name);
ALTER TABLE org_class ADD CONSTRAINT fk_org_class_major_college
    FOREIGN KEY (major_id, college_id)
    REFERENCES org_major (id, college_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT;
