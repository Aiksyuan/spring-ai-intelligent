package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper {

    @Insert("INSERT INTO t_user(id, username, password, nickname, status) " +
            "VALUES(#{id}, #{username}, #{password}, #{nickname}, #{status})")
    int insert(User user);

    @Select("SELECT * FROM t_user WHERE username = #{username}")
    User selectByUsername(String username);

    @Select("SELECT * FROM t_user WHERE id = #{id}")
    User selectById(Long id);

    @Update("UPDATE t_user SET system_prompt = #{systemPrompt} WHERE id = #{id}")
    int updateSystemPrompt(@Param("id") Long id, @Param("systemPrompt") String systemPrompt);
}
