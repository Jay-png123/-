-- =============================================================
-- V12：考勤岗的数据范围明确到学院
-- 目标库：leave_approval_demo_v1
-- 背景：考勤岗此前只在 user_class_scope 里配了 2 个班（借"辅导员的班"顺带授权），
--       结果考勤人员打开考勤查询只能看到 2 个班，与"考勤面向全院"的岗位性质不符。
-- 处理：把考勤角色的班级授权升级为学院授权（user_college_scope），
--       代码侧 DataScopeService.effectiveCollegeIds 会把"直接班级所属学院"一并纳入，
--       因此这一步是显式化数据口径，不改变既有授权结果。
-- 注意：辅导员不在此列，其可见范围仍严格等于所带班级。
-- =============================================================

-- 考勤岗（role_code = 'ATTENDANCE'）按其直接班级所属学院补齐学院范围。
-- DISTINCT 必需：同一岗位的多个班级可能属于同一学院，不去重会撞 (岗位, 学院, 生效时间) 唯一键。
INSERT INTO user_college_scope (user_role_id, college_id, effective_from)
SELECT DISTINCT ur.id, oc.college_id, NOW(3)
FROM sys_user_role ur
JOIN sys_role r ON r.id = ur.role_id
JOIN user_class_scope ucs ON ucs.user_role_id = ur.id
JOIN org_class oc ON oc.id = ucs.class_id
WHERE r.role_code = 'ATTENDANCE'
  AND ur.effective_from <= NOW(3)
  AND (ur.effective_to IS NULL OR ur.effective_to > NOW(3))
  AND ucs.effective_from <= NOW(3)
  AND (ucs.effective_to IS NULL OR ucs.effective_to > NOW(3))
  AND NOT EXISTS (
        SELECT 1 FROM user_college_scope c2
        WHERE c2.user_role_id = ur.id AND c2.college_id = oc.college_id
          AND c2.effective_from <= NOW(3)
          AND (c2.effective_to IS NULL OR c2.effective_to > NOW(3))
      );
