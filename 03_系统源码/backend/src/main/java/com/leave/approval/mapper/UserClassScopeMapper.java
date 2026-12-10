package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.UserClassScope;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

public interface UserClassScopeMapper extends BaseMapper<UserClassScope> {

    /** 某班级当前生效范围内的用户 ID（学生的班级范围、辅导员的所带班级都走这张表）。 */
    @Select("SELECT ur.user_id FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "WHERE cs.class_id = #{classId} " +
            "AND cs.effective_from <= NOW(3) " +
            "AND (cs.effective_to IS NULL OR cs.effective_to > NOW(3))")
    List<Long> selectUserIdsByClass(@Param("classId") Long classId);

    /** 某个用户当前生效的班级（取第一条）。 */
    @Select("SELECT cs.class_id FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "WHERE ur.user_id = #{userId} " +
            "AND cs.effective_from <= NOW(3) " +
            "AND (cs.effective_to IS NULL OR cs.effective_to > NOW(3)) " +
            "ORDER BY cs.id LIMIT 1")
    Long selectClassIdOfUser(@Param("userId") Long userId);

    /** 某班级当前生效的辅导员用户 ID（按角色 + 班级范围，供站内提醒收件人使用）。 */
    @Select("SELECT DISTINCT ur.user_id FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "JOIN sys_role ro ON ro.id = ur.role_id " +
            "WHERE cs.class_id = #{classId} AND ro.role_code = 'COUNSELOR' AND ro.enabled = 1 " +
            "AND ur.effective_from <= NOW(3) " +
            "AND (ur.effective_to IS NULL OR ur.effective_to > NOW(3)) " +
            "AND cs.effective_from <= NOW(3) " +
            "AND (cs.effective_to IS NULL OR cs.effective_to > NOW(3))")
    List<Long> selectCounselorIdsByClass(@Param("classId") Long classId);

    /** 批量取用户当前生效的班级（每用户取最小 class_id），供查寝/课程名单批量渲染。 */
    @Select("<script>" +
            "SELECT ur.user_id AS userId, MIN(cs.class_id) AS classId " +
            "FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "WHERE ur.user_id IN " +
            "<foreach collection='userIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach> " +
            "AND cs.effective_from &lt;= NOW(3) " +
            "AND (cs.effective_to IS NULL OR cs.effective_to &gt; NOW(3)) " +
            "GROUP BY ur.user_id" +
            "</script>")
    List<Map<String, Object>> selectClassIdsByUserIds(@Param("userIds") List<Long> userIds);
}
