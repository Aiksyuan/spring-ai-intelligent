package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {

    @Insert("INSERT INTO t_user(id, username, password, nickname, status) " +
            "VALUES(#{id}, #{username}, #{password}, #{nickname}, #{status})")
    int insert(User user);

    @Select("SELECT * FROM t_user WHERE username = #{username}")
    User selectByUsername(String username);

    @Select("SELECT * FROM t_user WHERE id = #{id}")
    User selectById(Long id);
}
