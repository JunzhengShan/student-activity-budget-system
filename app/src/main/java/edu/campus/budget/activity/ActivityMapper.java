package edu.campus.budget.activity;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ActivityMapper {

    @Select("SELECT name FROM activity ORDER BY id")
    List<String> findAllNames();
}
