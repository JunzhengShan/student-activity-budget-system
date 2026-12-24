package edu.campus.budget.activity;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ActivityMapper {

    @Select("""
        SELECT a.name FROM activity a
        JOIN sys_user u ON u.username = #{username} AND u.enabled = TRUE
        WHERE EXISTS (
            SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = u.id AND (
                (r.code = 'OWNER' AND a.organization_id = u.organization_id)
                OR (r.code = 'REVIEWER' AND EXISTS (
                    SELECT 1 FROM review_scope s
                    WHERE s.reviewer_id = u.id AND s.organization_id = a.organization_id
                ))
            )
        )
        ORDER BY a.id
        """)
    List<String> findVisibleNames(@Param("username") String username);

    @Select("""
        SELECT a.id, a.name, a.type_id AS typeId, a.start_time AS startTime,
               a.end_time AS endTime, a.location, a.expected_people AS expectedPeople,
               a.description, a.status, o.name AS organizationName, t.name AS typeName, a.version
        FROM activity a JOIN organization o ON o.id=a.organization_id
        LEFT JOIN activity_type t ON t.id=a.type_id
        JOIN sys_user u ON u.username=#{username} AND u.enabled=TRUE
        WHERE a.id=#{id} AND EXISTS (
          SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
          WHERE ur.user_id=u.id AND (
            (r.code='OWNER' AND a.organization_id=u.organization_id)
            OR (r.code='REVIEWER' AND EXISTS (
              SELECT 1 FROM review_scope s WHERE s.reviewer_id=u.id AND s.organization_id=a.organization_id
            ))
          )
        )
        """)
    ActivityView findVisible(@Param("username") String username, @Param("id") long id);

    @Select("""
        SELECT a.id, a.name, a.type_id AS typeId, a.start_time AS startTime,
               a.end_time AS endTime, a.location, a.expected_people AS expectedPeople,
               a.description, a.status, o.name AS organizationName, t.name AS typeName, a.version
        FROM activity a JOIN organization o ON o.id=a.organization_id
        LEFT JOIN activity_type t ON t.id=a.type_id
        JOIN sys_user u ON u.username=#{username} AND u.enabled=TRUE
        WHERE EXISTS (
          SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
          WHERE ur.user_id=u.id AND (
            (r.code='OWNER' AND a.organization_id=u.organization_id)
            OR (r.code='REVIEWER' AND EXISTS (
              SELECT 1 FROM review_scope s WHERE s.reviewer_id=u.id AND s.organization_id=a.organization_id
            ))
          )
        ) AND (#{keyword} IS NULL OR a.name LIKE CONCAT('%',#{keyword},'%'))
        ORDER BY a.id DESC
        """)
    List<ActivityView> findVisibleActivities(@Param("username") String username, @Param("keyword") String keyword);

    @Select("SELECT id, name FROM activity_type WHERE enabled=TRUE ORDER BY id")
    List<ActivityType> findEnabledTypes();

    @Select("""
        SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id
        JOIN sys_role r ON r.id=ur.role_id JOIN organization o ON o.id=u.organization_id
        WHERE u.username=#{username} AND u.enabled=TRUE AND o.enabled=TRUE AND r.code='OWNER'
        """)
    int isActiveOwner(@Param("username") String username);

    @Select("""
        SELECT COUNT(*) FROM activity a JOIN sys_user u ON u.organization_id=a.organization_id
        JOIN organization o ON o.id=u.organization_id AND o.enabled=TRUE
        JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id
        WHERE a.id=#{id} AND a.status='BUDGET_PREPARATION' AND u.username=#{username}
          AND u.enabled=TRUE AND r.code='OWNER'
        """)
    int canEdit(@Param("username") String username, @Param("id") long id);

    @Select("SELECT COUNT(*) FROM activity_type WHERE id=#{id} AND enabled=TRUE")
    int isEnabledType(@Param("id") Long id);

    @Insert("""
        INSERT INTO activity(organization_id,owner_id,type_id,name,start_time,end_time,location,expected_people,description)
        SELECT u.organization_id,u.id,#{form.typeId},#{form.name},#{form.startTime},#{form.endTime},
               #{form.location},#{form.expectedPeople},#{form.description}
        FROM sys_user u JOIN organization o ON o.id=u.organization_id AND o.enabled=TRUE
        WHERE u.username=#{username} AND u.enabled=TRUE
          AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                      WHERE ur.user_id=u.id AND r.code='OWNER')
          AND EXISTS (SELECT 1 FROM activity_type t WHERE t.id=#{form.typeId} AND t.enabled=TRUE)
        """)
    int create(@Param("username") String username, @Param("form") ActivityForm form);

    @Update("""
        UPDATE activity SET owner_id=COALESCE(owner_id,(SELECT id FROM sys_user WHERE username=#{username})),
          type_id=#{form.typeId},name=#{form.name},start_time=#{form.startTime},
          end_time=#{form.endTime},location=#{form.location},expected_people=#{form.expectedPeople},
          description=#{form.description},version=version+1
        WHERE id=#{id} AND status='BUDGET_PREPARATION' AND version=#{form.version}
          AND EXISTS (SELECT 1 FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id
                      JOIN sys_role r ON r.id=ur.role_id
                      JOIN organization o ON o.id=u.organization_id AND o.enabled=TRUE
                      WHERE u.username=#{username} AND u.enabled=TRUE AND r.code='OWNER'
                        AND u.organization_id=activity.organization_id)
          AND EXISTS (SELECT 1 FROM activity_type t WHERE t.id=#{form.typeId} AND t.enabled=TRUE)
        """)
    int update(@Param("username") String username, @Param("id") long id, @Param("form") ActivityForm form);
}
