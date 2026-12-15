-- =============================================================
-- 演示数据一致性自检（只读，不修改任何数据）
--
-- 用途：seed 重新生成并导入后跑一遍，确认 2026-12-15 多角色审查中
--       发现的几类"数据层根因"没有回归。所有检查项异常数应当全部为 0。
--
-- 用法（Windows，路径不要带中文）：
--   mysql -uroot -p leave_approval_demo_v1 < verify_seed.sql
-- 或：
--   mysql -uroot -p -e "source D:/verify_seed.sql"
-- =============================================================

-- 1) 待审申请必须有"当前环节"节点（P1-1 根因：current_step_no 超出链条长度
--    时，审批中心会显示"当前环节 —"，且没有第 21 条之后的入口）
SELECT 'PENDING 缺当前环节节点' AS 检查项,
       COUNT(*) AS 异常数
FROM leave_request r
WHERE r.status = 'PENDING'
  AND NOT EXISTS (
        SELECT 1 FROM approval_step s
        WHERE s.request_id = r.id
          AND s.step_no = r.current_step_no
      );

-- 2) 待审申请当前节点之前的前序节点必须已办结（否则"上一级还没批就到下一级"）
SELECT 'PENDING 前序节点未办结' AS 检查项,
       COUNT(*) AS 异常数
FROM leave_request r
WHERE r.status = 'PENDING'
  AND EXISTS (
        SELECT 1 FROM approval_step s
        WHERE s.request_id = r.id
          AND s.step_no < r.current_step_no
          AND (s.`action` IS NULL OR s.`action` <> 'APPROVE')
      );

-- 3) 同学院、同专业、同年级的班级名必须唯一（P2-7 根因：按序号取模命名导致重名）
SELECT '同学院同专业同年级班级重名' AS 检查项,
       COUNT(*) AS 异常数
FROM (
    SELECT c.college_id, c.major_id, c.grade, c.name, COUNT(*) AS n
    FROM org_class c
    GROUP BY c.college_id, c.major_id, c.grade, c.name
    HAVING n > 1
) t;

-- 4) 宿舍入住人数不得超过房间容量
SELECT '宿舍超容量房间' AS 检查项,
       COUNT(*) AS 异常数
FROM (
    SELECT r.id, r.capacity, COUNT(d.id) AS n
    FROM dorm_room r
    LEFT JOIN student_dorm d ON d.room_id = r.id
    GROUP BY r.id, r.capacity
    HAVING n > r.capacity
) t;

-- 5) 同一教师的课程不得在同一星期同一节次重叠（P3-1 的课表冲突根因）
SELECT '教师课表节次冲突' AS 检查项,
       COUNT(*) AS 异常数
FROM course a
JOIN course b
  ON a.teacher_id = b.teacher_id
 AND a.id < b.id
 AND a.weekday = b.weekday
 AND a.start_period <= b.end_period
 AND b.start_period <= a.end_period
WHERE a.enabled = 1 AND b.enabled = 1;

-- 6) 已结束的申请，结束时间不应晚于当前时间（时间线矛盾）
SELECT '终态申请结束时间在未来' AS 检查项,
       COUNT(*) AS 异常数
FROM leave_request r
JOIN leave_request_revision v
  ON v.request_id = r.id
 AND v.revision_no = r.current_revision_no
WHERE r.status IN ('COMPLETED', 'REJECTED', 'RETURNED', 'ARCHIVED', 'REFERRED', 'REVOKED')
  AND v.end_time > NOW();

-- 7) 待审申请的审批层级分布（不是异常检查，仅用于确认多级待办都有真实数据）
SELECT r.current_step_no AS 当前层级, COUNT(*) AS 待审条数
FROM leave_request r
WHERE r.status = 'PENDING'
GROUP BY r.current_step_no
ORDER BY r.current_step_no;