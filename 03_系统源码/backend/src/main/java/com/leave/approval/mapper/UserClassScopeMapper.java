package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.UserClassScope;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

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
}
