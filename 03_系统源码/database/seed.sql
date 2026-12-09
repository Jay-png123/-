-- =============================================================
-- 【历史基线】本脚本对应 v1 之前的 12/13 表模型，仅作版本留档。
-- 当前演示库（17 表目标模型）请使用 schema_demo_v1.sql + seed_demo_v1.sql。
-- 新环境不要执行本脚本；本系统已不再连接 leave_approval 旧库。
-- =============================================================
-- =============================================================
-- 虚构演示初始化数据（MySQL 8.0）
-- 账号密码均为演示虚构；密码为 BCrypt 哈希，明文见用户手册。
-- 分级审批区间与岗位、>6 周转休学流程已由流程图确认，尚未实现；当前为单节点演示占位。
-- 待确认细节：天数计算口径、返校“三日”计算方式等（见进度清单 Q4）。
-- =============================================================
USE leave_approval;

-- 假别
INSERT INTO leave_type (code, name, need_attachment, sort_no) VALUES
('SICK',       '病假',   1, 1),
('PERSONAL',   '事假',   0, 2),
('PUBLIC',     '公假',   0, 3),
('LEAVE_OTHER','其他',   0, 4);

-- 组织
INSERT INTO org_college (id, name) VALUES (1, '信息工程学院');
INSERT INTO org_class (id, college_id, grade, name, head_teacher_id)
VALUES (1, 1, '2024', '软件工程2401班', 2);

-- 用户：student1 / teacher1 / admin1（明文演示密码）
INSERT INTO sys_user (id, username, password_hash, real_name, role_code, college_id, class_id, student_no, enabled) VALUES
(1, 'student1', '$2a$10$XR/Kc/x0HyqR05wJNAouJ.fgSEgljX9H/PwWPDHw.vCMOS2CCG7KW', '张同学', 'STUDENT', 1, 1, '2024001001', 1),
(2, 'teacher1', '$2a$10$0ggipp84dHuKs6paxB8p1uP/ZiVMT62WDZF2m7rSAiuF09N9mGSfa', '李辅导员', 'TEACHER', 1, NULL, NULL, 1),
(3, 'admin1',   '$2a$10$BS4HLhMZ.kGSZUGZFK1HaeRS3PMGaIKTMhFMXU57vei/hIqyRl1Gq', '系统管理员', 'ADMIN', 1, NULL, NULL, 1);

-- 演示审批规则：第一级辅导员审批（可见原因，不可见医疗附件）
INSERT INTO approval_rule (name, leave_type_id, step_no, approver_role, approver_user_id, visible_reason, visible_attachment, enabled) VALUES
('辅导员审批', NULL, 1, 'TEACHER', 2, 1, 0, 1);
