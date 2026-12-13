package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 统计用的聚合查询：在数据库里 GROUP BY，避免把两万条申请全部读进内存。
 *
 * <p>口径：{@link com.leave.approval.common.LeaveTimeScope#SUBMITTED_AT}，
 * 全部按 {@code leave_request.created_at}（提交时间）归属区间，不按请假起止时间。
 */
public interface StatsMapper {

    @Select("<script>" +
            "SELECT r.status AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "GROUP BY r.status" +
            "</script>")
    List<Map<String, Object>> countByStatus(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                            @Param("collegeIds") List<Long> collegeIds,
                                            @Param("classId") Long classId, @Param("majorId") Long majorId,
                                            @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    @Select("<script>" +
            "SELECT v.leave_type_name_snapshot AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "GROUP BY v.leave_type_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByType(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                          @Param("collegeIds") List<Long> collegeIds,
                                          @Param("classId") Long classId, @Param("majorId") Long majorId,
                                          @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    /**
     * 班级分布：锚点用 class_id_snapshot（不按名称，避免重名/改名错位），
     * 同时返回班级名快照；top N 之外的班级由 Service 汇总为“其他 N 个班”。
     */
    @Select("<script>" +
            "SELECT v.class_id_snapshot AS classId, v.class_name_snapshot AS className, " +
            "v.class_name_snapshot AS name, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "AND v.class_id_snapshot IS NOT NULL " +
            "GROUP BY v.class_id_snapshot, v.class_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByClass(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds,
                                           @Param("classId") Long classId, @Param("majorId") Long majorId,
                                           @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    /**
     * 班级 × 假别交叉计数（热力图数据源）：一次查询同时给出两维，
     * 行=班级（classId 锚点 + 名称快照），列=假别名快照，值=人次。
     * 注意：本查询不再按 leaveTypeName 过滤（那是热力图自身的列维度），
     * 其余过滤条件与 countByClass 完全一致，保证两图口径可对账。
     */
    @Select("<script>" +
            "SELECT v.class_id_snapshot AS classId, v.class_name_snapshot AS className, " +
            "v.leave_type_name_snapshot AS typeName, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "AND v.class_id_snapshot IS NOT NULL " +
            "GROUP BY v.class_id_snapshot, v.class_name_snapshot, v.leave_type_name_snapshot " +
            "ORDER BY className ASC, typeName ASC" +
            "</script>")
    List<Map<String, Object>> countByClassAndType(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                  @Param("collegeIds") List<Long> collegeIds,
                                                  @Param("classId") Long classId, @Param("majorId") Long majorId,
                                                  @Param("status") String status);

    /** 统计明细：按班级/学生筛选的申请记录（履职字段，不含原因/去向/附件）。 */
    @Select("<script>" +
            "SELECT r.id AS requestId, r.request_no AS requestNo, r.status AS status, r.student_id AS studentId, " +
            "v.student_name_snapshot AS studentName, v.student_no_snapshot AS studentNo, " +
            "v.class_id_snapshot AS classId, v.class_name_snapshot AS className, " +
            "v.leave_type_name_snapshot AS leaveTypeName, v.start_time AS startTime, v.end_time AS endTime, " +
            "v.duration_days AS durationDays, r.created_at AS createdAt " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='studentId != null'>AND r.student_id = #{studentId}</if> " +
            "ORDER BY r.created_at DESC LIMIT #{limit} OFFSET #{offset}" +
            "</script>")
    List<Map<String, Object>> statsRequests(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds,
                                           @Param("classId") Long classId, @Param("majorId") Long majorId,
                                           @Param("studentId") Long studentId,
                                           @Param("limit") int limit, @Param("offset") int offset);

    /** 个人维度聚合：次数、总天数、假别构成、最近一次时间（不含原因/去向/附件）。 */
    @Select("<script>" +
            "SELECT COUNT(*) AS times, COALESCE(SUM(v.duration_days), 0) AS totalDays, " +
            "MAX(r.created_at) AS lastTime " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "AND r.student_id = #{studentId} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "</script>")
    Map<String, Object> studentSummary(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                       @Param("collegeIds") List<Long> collegeIds, @Param("studentId") Long studentId);

    /** 个人假别构成。 */
    @Select("<script>" +
            "SELECT v.leave_type_name_snapshot AS name, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "AND r.student_id = #{studentId} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY v.leave_type_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> studentTypeBreakdown(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                    @Param("collegeIds") List<Long> collegeIds,
                                                    @Param("studentId") Long studentId);

    /**
     * 学院分布：全校视图下"哪个学院请假多"的唯一来源。
     *
     * <p>原来的图表只有专业/班级两个维度，全校视角下 60 个专业混在一个榜单里，
     * 前 10 名常常同属一个学院，反而看不出学院之间的差异。
     */
    @Select("<script>" +
            "SELECT v.college_id_snapshot AS collegeId, MAX(v.college_name_snapshot) AS name, " +
            "COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "AND v.college_id_snapshot IS NOT NULL " +
            "GROUP BY v.college_id_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByCollege(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                             @Param("collegeIds") List<Long> collegeIds,
                                             @Param("classId") Long classId, @Param("majorId") Long majorId,
                                             @Param("leaveTypeName") String leaveTypeName,
                                             @Param("status") String status);

    /**
     * 专业 × 假别交叉计数：全校/学院视图的热力图数据源。
     *
     * <p>班级级热力图在 400+ 个班时是马赛克，专业级（12 行左右）才读得动；
     * 选中专业后再切回班级级热力图，行数自然收敛。
     */
    @Select("<script>" +
            "SELECT m.id AS majorId, m.name AS majorName, v.leave_type_name_snapshot AS typeName, " +
            "COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "JOIN org_class c ON c.id = v.class_id_snapshot " +
            "JOIN org_major m ON m.id = c.major_id " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "AND m.id IS NOT NULL " +
            "GROUP BY m.id, m.name, v.leave_type_name_snapshot ORDER BY majorName ASC, typeName ASC" +
            "</script>")
    List<Map<String, Object>> countByMajorAndType(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                  @Param("collegeIds") List<Long> collegeIds,
                                                  @Param("status") String status);

    /**
     * 学生级聚合：关注名单的数据源。
     *
     * <p>一次取回范围内所有有申请的学生，基线（班级均值、75 分位）在服务层用同一批数据算，
     * 保证"这个人被判为异常"和"他的参照系"来自同一口径，不会出现两套数字互相矛盾。
     *
     * <p>bridgeCount：起或止落在周一/周五（DAYOFWEEK 2=周一、6=周五）；shortCount：半天及以内。
     */
    @Select("<script>" +
            "SELECT r.student_id AS studentId, v.class_id_snapshot AS classId, " +
            "MAX(v.student_name_snapshot) AS name, MAX(v.student_no_snapshot) AS studentNo, " +
            "MAX(v.class_name_snapshot) AS className, " +
            "SUM(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') THEN 1 ELSE 0 END) AS times, " +
            "COALESCE(SUM(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "     THEN v.duration_days ELSE 0 END), 0) AS days, " +
            "COALESCE(SUM(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "     THEN v.period_count ELSE 0 END), 0) AS periods, " +
            "COALESCE(MAX(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "     THEN v.duration_days ELSE 0 END), 0) AS maxDays, " +
            "SUM(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "     AND (DAYOFWEEK(v.start_time) IN (2,6) OR DAYOFWEEK(v.end_time) IN (2,6)) " +
            "     THEN 1 ELSE 0 END) AS bridgeCount, " +
            "SUM(CASE WHEN r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "     AND v.duration_days &lt;= 0.5 THEN 1 ELSE 0 END) AS shortCount, " +
            "MAX(r.created_at) AS lastTime " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "GROUP BY r.student_id, v.class_id_snapshot" +
            "</script>")
    List<Map<String, Object>> studentAggregates(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                @Param("collegeIds") List<Long> collegeIds,
                                                @Param("classId") Long classId, @Param("majorId") Long majorId);

    /** 指定学生的假别构成（只为关注名单里被点名的人算"假别集中"，不整表拉取）。 */
    @Select("<script>" +
            "SELECT r.student_id AS studentId, v.leave_type_name_snapshot AS typeName, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "AND r.status IN ('APPROVED','ON_LEAVE','COMPLETED','ARCHIVED') " +
            "AND r.student_id IN " +
            "<foreach collection='studentIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach> " +
            "GROUP BY r.student_id, v.leave_type_name_snapshot" +
            "</script>")
    List<Map<String, Object>> studentTypeMix(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                             @Param("studentIds") List<Long> studentIds);

    @Select("<script>" +
            "SELECT COUNT(*) AS total, COALESCE(SUM(v.duration_days), 0) AS totalDays " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if>" +
            "</script>")
    Map<String, Object> summary(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                @Param("collegeIds") List<Long> collegeIds,
                                @Param("classId") Long classId, @Param("majorId") Long majorId,
                                @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    @Select("<script>" +
            "SELECT DATE(r.created_at) AS day, COUNT(*) AS count, COALESCE(SUM(v.duration_days), 0) AS days " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>" +
            "AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})" +
            "</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "GROUP BY DATE(r.created_at) ORDER BY day" +
            "</script>")
    List<Map<String, Object>> countByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                         @Param("collegeIds") List<Long> collegeIds,
                                         @Param("classId") Long classId, @Param("majorId") Long majorId,
                                         @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    /**
     * 专业分布：revision 按 class_id_snapshot JOIN org_class 取 major_id，再 JOIN org_major 取名。
     * 与班级分布同口径；top N 之外由 Service 汇总为“其他”。
     */
    @Select("<script>" +
            "SELECT m.id AS majorId, m.name AS name, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "JOIN org_class c ON c.id = v.class_id_snapshot " +
            "JOIN org_major m ON m.id = c.major_id " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>AND c.major_id = #{majorId}</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> " +
            "AND m.id IS NOT NULL " +
            "GROUP BY m.id, m.name ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByMajor(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds,
                                           @Param("classId") Long classId, @Param("majorId") Long majorId,
                                           @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    @Select("<script>" +
            "SELECT r.request_no AS requestNo, r.status AS status, v.student_name_snapshot AS studentName, " +
            "v.class_name_snapshot AS className, v.leave_type_name_snapshot AS typeName, " +
            "DATE_FORMAT(v.start_time, '%Y-%m-%d %H:%i') AS startTime, DATE_FORMAT(v.end_time, '%Y-%m-%d %H:%i') AS endTime, " +
            "v.duration_days AS days, v.off_campus AS offCampus, v.destination AS destination, " +
            "DATE_FORMAT(v.departure_time, '%Y-%m-%d %H:%i') AS departureTime, " +
            "DATE_FORMAT(v.planned_return_time, '%Y-%m-%d %H:%i') AS plannedReturnTime " +
            "FROM leave_request r JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach></if> " +
            KPI_REQUEST_FILTERS + "ORDER BY r.created_at DESC, r.id DESC</script>")
    List<Map<String, Object>> exportRows(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                        @Param("collegeIds") List<Long> collegeIds, @Param("classId") Long classId,
                                        @Param("majorId") Long majorId, @Param("leaveTypeName") String leaveTypeName,
                                        @Param("status") String status);

    /**
     * 在册学生数：可见学院范围内、当前生效班级归属的学生（按 STUDENT 角色去重）。
     * 作为请假率的分母；只认 effective_to 为空或晚于当前时刻的授予。
     */
    @Select("<script>" +
            "SELECT COUNT(DISTINCT ur.user_id) AS studentCount " +
            "FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "JOIN sys_role ro ON ro.id = ur.role_id AND ro.role_code = 'STUDENT' " +
            "JOIN org_class c ON c.id = cs.class_id " +
            "WHERE (cs.effective_to IS NULL OR cs.effective_to &gt; NOW()) " +
            "AND (ur.effective_to IS NULL OR ur.effective_to &gt; NOW()) " +
            "AND ur.effective_from &lt;= NOW() " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND c.college_id IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='majorId != null'>AND c.major_id = #{majorId}</if> " +
            "<if test='classId != null'>AND c.id = #{classId}</if> " +
            "</script>")
    Map<String, Object> countStudents(@Param("collegeIds") List<Long> collegeIds,
                                     @Param("classId") Long classId, @Param("majorId") Long majorId);

    String KPI_REQUEST_FILTERS =
            " <if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='majorId != null'>AND v.class_id_snapshot IN (SELECT c.id FROM org_class c WHERE c.major_id = #{majorId})</if> " +
            "<if test='leaveTypeName != null'>AND v.leave_type_name_snapshot = #{leaveTypeName}</if> " +
            "<if test='status != null'>AND r.status = #{status}</if> ";

    /** 当前在假人数：按请假区间重叠口径（{@code LeaveTimeScope.LEAVE_PERIOD}），不看 from/to。 */
    @Select("<script>" +
            "SELECT COUNT(DISTINCT r.student_id) AS onLeave " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND v.start_time &lt;= NOW() AND v.end_time &gt; NOW() " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if>" + KPI_REQUEST_FILTERS +
            "</script>")
    Map<String, Object> countOnLeaveNow(@Param("collegeIds") List<Long> collegeIds,
                                       @Param("classId") Long classId, @Param("majorId") Long majorId,
                                       @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    /**
     * 审批时效：提交时间 → 末级通过时间的平均小时数。
     * 只统计已走完审批链的申请（APPROVED/ON_LEAVE/COMPLETED/ARCHIVED），避免在途单拉低均值。
     */
    @Select("<script>" +
            "SELECT AVG(TIMESTAMPDIFF(MINUTE, r.created_at, s.acted_at)) / 60.0 AS avgHours, " +
            "COUNT(*) AS samples " +
            "FROM leave_request r " +
            "JOIN (SELECT request_id, round_no, MAX(acted_at) AS acted_at FROM approval_step " +
            "      WHERE action = 'APPROVE' GROUP BY request_id, round_no) s " +
            "ON s.request_id = r.id AND s.round_no = r.current_round_no " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE', 'COMPLETED', 'ARCHIVED') " +
            "AND r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if>" + KPI_REQUEST_FILTERS +
            "</script>")
    Map<String, Object> avgApproveHours(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                        @Param("collegeIds") List<Long> collegeIds,
                                        @Param("classId") Long classId, @Param("majorId") Long majorId,
                                        @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);

    /**
     * 销假及时率：已完成销假中，实际返校时间不晚于计划返校时间的比例。
     * planned_return_time 为空时按按时处理（无计划即无从判断迟到）。
     */
    @Select("<script>" +
            "SELECT COUNT(*) AS dueCount, " +
            "COALESCE(SUM(CASE WHEN rr.actual_return_time IS NOT NULL " +
            "     AND (v.planned_return_time IS NULL OR rr.actual_return_time &lt;= v.planned_return_time) " +
            "     THEN 1 ELSE 0 END), 0) AS onTimeCount " +
            "FROM return_record rr " +
            "JOIN leave_request r ON r.id = rr.request_id " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE rr.status = 'COMPLETED' " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if>" + KPI_REQUEST_FILTERS +
            "</script>")
    Map<String, Object> onTimeSummary(@Param("collegeIds") List<Long> collegeIds,
                                     @Param("classId") Long classId, @Param("majorId") Long majorId,
                                     @Param("leaveTypeName") String leaveTypeName, @Param("status") String status);
}
