-- =============================================================
-- 隔离演示库虚构种子数据（目标模型 DDL v1.3）
-- 库名：leave_approval_demo_v1    全部数据虚构，禁止写入真实学生信息
-- 演示口令：各账号口令与其用户名相同（student1/student1 等），仅限本地演示
-- 审批层级（逐级累加，前一级通过后才进入下一级）：
--   1-3 天   → 辅导员
--   4-7 天   → 辅导员 → 学院分管领导
--   8-14 天  → 辅导员 → 学院分管领导 → 院长
--   15-42 天 → 辅导员 → 学院分管领导 → 院长 → 党政联席会
--   >42 天   → 同上四级，末级通过后转休学办理
-- 范围口径：辅导员只审批本人所带班级；学院领导/院长/党政联席会按学院；学生按本人班级
-- =============================================================
USE leave_approval_demo_v1;

-- ---------- 组织 ----------
INSERT INTO org_college (id, name, enabled) VALUES
(1, '信息工程学院', 1),
(2, '外国语学院', 1);

INSERT INTO org_class (id, college_id, grade, name, enabled) VALUES
(1, 1, '2024', '软件工程2401班', 1),
(2, 1, '2024', '软件工程2402班', 1),
(3, 2, '2024', '英语2401班', 1);

-- ---------- 角色 ----------
INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES
(1, 'STUDENT',        '学生',           1),
(2, 'COUNSELOR',      '辅导员',         1),
(3, 'COLLEGE_LEADER', '学院分管领导',   1),
(4, 'DEAN',           '院长',           1),
(5, 'PARTY_COMMITTEE','党政联席会',     1),
(6, 'ADMIN',          '系统管理员',     1);

-- ---------- 账号（口令均为用户名本身，仅演示） ----------
INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES
(1, 'student1',   '$2a$10$XR/Kc/x0HyqR05wJNAouJ.fgSEgljX9H/PwWPDHw.vCMOS2CCG7KW', '张同学',   '2024001001', 1),
(2, 'teacher1',   '$2a$10$0ggipp84dHuKs6paxB8p1uP/ZiVMT62WDZF2m7rSAiuF09N9mGSfa', '李辅导员', NULL, 1),
(3, 'leader1',    '$2a$10$In.8cF.6GR74eEWWZyvtMOKm7U/qTl4gQiKV71Fnj0ufTHVUxH5SC', '王副院长', NULL, 1),
(4, 'dean1',      '$2a$10$p/NFxwjeLg4X0qbjp8VEXupH2rsMxwhiMJ91DJ.djonfAwaI8rXI2', '赵院长',   NULL, 1),
(5, 'committee1', '$2a$10$vxp34d1UyToxYfKH.HqpEugUyeODaHJ7/YGOh2PVkBpElziXO826e', '党政联席会', NULL, 1),
(6, 'admin1',     '$2a$10$BS4HLhMZ.kGSZUGZFK1HaeRS3PMGaIKTMhFMXU57vei/hIqyRl1Gq', '系统管理员', NULL, 1),
(7, 'student2',   '$2a$10$EAhW6ZsBJSYDD2XVHVEk3Oz0w3UN9PAjBO4/0ApDIffZbOGjVrkHq', '陈同学',   '2024001002', 1),
(8, 'teacher2',   '$2a$10$Il0EahREgPKZ4rD5rCI2TeUTxwcdPPS7tLJryh2xDYK3norwRJ6OS', '孙辅导员', NULL, 1),
(9, 'student3',   '$2a$10$5TZYm1fWqNye5Tm.gpib2erBQJ5brGxnLZ1vJoFl8CN4Ullt8lu8e', '周同学',   '2024002003', 1);

-- ---------- 角色授予 ----------
INSERT INTO sys_user_role (id, user_id, role_id, effective_from) VALUES
(1, 1, 1, '2020-01-01 00:00:00'),
(2, 2, 2, '2020-01-01 00:00:00'),
(3, 3, 3, '2020-01-01 00:00:00'),
(4, 4, 4, '2020-01-01 00:00:00'),
(5, 5, 5, '2020-01-01 00:00:00'),
(6, 6, 6, '2020-01-01 00:00:00'),
(7, 7, 1, '2020-01-01 00:00:00'),
(8, 8, 2, '2020-01-01 00:00:00'),
(9, 9, 1, '2020-01-01 00:00:00');

-- ---------- 班级范围（学生本人班级；辅导员所带班级） ----------
INSERT INTO user_class_scope (id, user_role_id, class_id, effective_from) VALUES
(1, 1, 1, '2020-01-01 00:00:00'),
(2, 2, 1, '2020-01-01 00:00:00'),
(3, 7, 2, '2020-01-01 00:00:00'),
(4, 8, 2, '2020-01-01 00:00:00'),
(5, 9, 3, '2020-01-01 00:00:00');

-- ---------- 学院范围（学院领导/院长/党政联席会/管理员） ----------
INSERT INTO user_college_scope (id, user_role_id, college_id, effective_from) VALUES
(1, 3, 1, '2020-01-01 00:00:00'),
(2, 4, 1, '2020-01-01 00:00:00'),
(3, 5, 1, '2020-01-01 00:00:00'),
(4, 6, 1, '2020-01-01 00:00:00'),
(5, 6, 2, '2020-01-01 00:00:00');

-- ---------- 假别 ----------
INSERT INTO leave_type (id, code, name, need_attachment, enabled, sort_no) VALUES
(1, 'SICK',        '病假', 1, 1, 1),
(2, 'PERSONAL',    '事假', 0, 1, 2),
(3, 'PUBLIC',      '公假', 0, 1, 3),
(4, 'LEAVE_OTHER', '其他', 0, 1, 4);

-- ---------- 审批规则（自然日区间路由） ----------
INSERT INTO approval_rule
(id, rule_set_version, leave_type_id, min_days, min_inclusive, max_days, max_inclusive,
 route_kind, approver_role_id, target_process_code, visible_reason, visible_attachment, enabled, effective_from)
VALUES
(1, 1, NULL,  0, 1,  3, 1, 'APPROVAL', 2, NULL, 1, 0, 1, '2020-01-01 00:00:00'),
(2, 1, NULL,  3, 0,  7, 1, 'APPROVAL', 3, NULL, 1, 0, 1, '2020-01-01 00:00:00'),
(3, 1, NULL,  7, 0, 14, 1, 'APPROVAL', 4, NULL, 1, 0, 1, '2020-01-01 00:00:00'),
(4, 1, NULL, 14, 0, 42, 1, 'APPROVAL', 5, NULL, 0, 0, 1, '2020-01-01 00:00:00'),
(5, 1, NULL, 42, 0, NULL, 0, 'SUSPENSION_REFERRAL', NULL, 'SUSPENSION_PROCESS', 1, 0, 1, '2020-01-01 00:00:00');
