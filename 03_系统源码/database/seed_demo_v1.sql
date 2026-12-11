-- =============================================================
-- 隔离演示库虚构种子数据（目标模型 DDL v1.3）
-- 库名：leave_approval_demo_v1    全部数据虚构，禁止写入真实学生信息
-- 演示口令：所有演示账号默认密码均为 12345678（仅限本地演示，禁止用于真实数据）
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

INSERT INTO org_major (id, college_id, major_code, name, enabled) VALUES
(1, 1, 'SE', '软件工程', 1),
(2, 2, 'EN', '英语', 1);

INSERT INTO org_class (id, college_id, major_id, grade, name, enabled) VALUES
(1, 1, 1, '2024', '软件工程2401班', 1),
(2, 1, 1, '2024', '软件工程2402班', 1),
(3, 2, 2, '2024', '英语2401班', 1);

-- ---------- 角色 ----------
INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES
(1, 'STUDENT',        '学生',           1),
(2, 'COUNSELOR',      '辅导员',         1),
(3, 'COLLEGE_LEADER', '学院分管领导',   1),
(4, 'DEAN',           '院长',           1),
(5, 'PARTY_COMMITTEE','党政联席会',     1),
(6, 'ADMIN',          '系统管理员',     1);

-- ---------- 账号（默认口令 12345678，仅演示） ----------
INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES
(1, '2024001001',   '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '张伟',     '2024001001', 1),
(2, 'teacher1',   '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '李娜', NULL, 1),
(3, 'leader1',    '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '王建国', NULL, 1),
(4, 'dean1',      '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '赵敏',   NULL, 1),
(5, 'committee1', '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '党政联席会', NULL, 1),
(6, 'admin1',     '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '系统管理员', NULL, 1),
(7, '2024001002',   '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '陈晓东',   '2024001002', 1),
(8, 'teacher2',   '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '孙丽', NULL, 1),
(9, '2024002003',   '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '周涛',     '2024002003', 1);

-- ---------- 角色授予 ----------

-- 演示“首次登录必须改密”：仅 student3 账号带标记
UPDATE sys_user SET must_change_password = 1 WHERE username = '2024002003';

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
(1, 1, NULL,  0, 1,  3, 1, 'APPROVAL', 2, NULL, 1, 1, 1, '2020-01-01 00:00:00'),
(2, 1, NULL,  3, 0,  7, 1, 'APPROVAL', 3, NULL, 1, 1, 1, '2020-01-01 00:00:00'),
(3, 1, NULL,  7, 0, 14, 1, 'APPROVAL', 4, NULL, 1, 1, 1, '2020-01-01 00:00:00'),
(4, 1, NULL, 14, 0, 42, 1, 'APPROVAL', 5, NULL, 1, 1, 1, '2020-01-01 00:00:00'),
(5, 1, NULL, 42, 0, NULL, 0, 'SUSPENSION_REFERRAL', NULL, 'SUSPENSION_PROCESS', 1, 0, 1, '2020-01-01 00:00:00');

-- ---------- 任课教师与查寝人员 ----------
INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES
(7, 'TEACHER', '任课教师', 1),
(8, 'DORM',    '查寝人员', 1);

-- ---------- 考勤人员与学院管理人员 ----------
INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES
(9, 'ATTENDANCE', '考勤人员', 1),
(10, 'MANAGER',   '学院管理人员', 1);

INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES
(10, 'teacher3', '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '张启明', NULL, 1),
(11, 'dorm1',    '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '吴海燕', NULL, 1),
(12, 'attendance1', '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '刘洋', NULL, 1),
(13, 'manager1',    '$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2', '陈静', NULL, 1);

INSERT INTO sys_user_role (id, user_id, role_id, effective_from) VALUES
(10, 10, 7, '2020-01-01 00:00:00'),
(11, 11, 8, '2020-01-01 00:00:00'),
(12, 12, 9, '2020-01-01 00:00:00'),
(13, 13, 10, '2020-01-01 00:00:00');

INSERT INTO user_building_scope (id, user_role_id, building, effective_from) VALUES
(1, 11, '1号楼', '2020-01-01 00:00:00');

INSERT INTO user_class_scope (id, user_role_id, class_id, effective_from) VALUES
(6, 12, 1, '2020-01-01 00:00:00');

INSERT INTO user_college_scope (id, user_role_id, college_id, effective_from) VALUES
(6, 13, 1, '2020-01-01 00:00:00');

-- ---------- 课程课表（周一 1-2 数据结构、周三 3-4 计算机网络 等）----------
INSERT INTO academic_section (period_no, start_time, end_time, label) VALUES
(1,  '08:20:00', '09:05:00', '第1节'),
(2,  '09:15:00', '10:00:00', '第2节'),
(3,  '10:20:00', '11:05:00', '第3节'),
(4,  '11:15:00', '12:00:00', '第4节'),
(5,  '14:30:00', '15:15:00', '第5节'),
(6,  '15:25:00', '16:10:00', '第6节'),
(7,  '16:30:00', '17:15:00', '第7节'),
(8,  '17:25:00', '18:10:00', '第8节'),
(9,  '19:00:00', '19:45:00', '第9节'),
(10, '19:55:00', '20:40:00', '第10节'),
(11, '20:50:00', '21:35:00', '第11节');

INSERT INTO course (id, code, name, class_id, teacher_id, weekday, start_period, end_period, classroom, start_week, end_week, parity) VALUES
(1, 'SE101',  '软件工程',       1, 10, 1, 1, 2, '朝阳409', 1, 18, 'ALL'),
(2, 'WEB101', 'WEB程序设计',    1, 10, 1, 3, 4, '朝阳406', 1, 18, 'ALL'),
(3, 'ML101',  '机器学习',       1, 10, 1, 7, 8, '朝阳504', 1, 18, 'ALL'),
(4, 'CO101',  '计算机组成原理', 1, 10, 4, 1, 2, '理工415', 1, 18, 'ALL'),
(5, 'VR101',  '虚拟现实',       1, 10, 5, 1, 2, '朝阳407', 1, 18, 'ODD');

-- 每个学生选课不同：student1 选 4 门、student2 选 2 门，用于演示"按个人课表计算"
INSERT INTO student_course (student_id, course_id) VALUES
(1, 1), (1, 2), (1, 3), (1, 5),
(2, 1), (2, 4),
(7, 1), (7, 2),
(9, 3);

-- ---------- 宿舍与住宿 ----------
INSERT INTO dorm_room (id, area, building, floor_no, room_no, capacity) VALUES
(1, 'A区', '10栋', 1, '101a', 4),
(2, 'A区', '10栋', 1, '101b', 6),
(3, 'A区', '10栋', 1, '102a', 4),
(4, 'A区', '11栋', 2, '201a', 6);

INSERT INTO student_dorm (id, student_id, room_id) VALUES
(1, 1, 1),
(2, 2, 2),
(3, 7, 2),
(4, 9, 4);