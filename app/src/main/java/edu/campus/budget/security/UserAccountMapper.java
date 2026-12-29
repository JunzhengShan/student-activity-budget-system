package edu.campus.budget.security;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserAccountMapper {
    @Select("SELECT real_name FROM sys_user WHERE username=#{username} AND enabled=TRUE")
    String displayName(String username);

    @Select("""
        SELECT id, username, password_hash AS passwordHash, enabled
        FROM sys_user WHERE username = #{username}
        """)
    UserAccount findByUsername(@Param("username") String username);

    @Select("""
        SELECT r.code FROM sys_role r JOIN sys_user_role ur ON ur.role_id = r.id
        WHERE ur.user_id = #{userId}
        """)
    List<String> findRoleCodes(@Param("userId") long userId);
}
