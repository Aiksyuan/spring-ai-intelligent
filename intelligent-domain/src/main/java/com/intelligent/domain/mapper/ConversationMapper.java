package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.Conversation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ConversationMapper {

    @Insert("INSERT INTO t_conversation(id, user_id, title, model_provider, model_name, deleted) " +
            "VALUES(#{id}, #{userId}, #{title}, #{modelProvider}, #{modelName}, #{deleted})")
    int insert(Conversation conversation);

    @Select("SELECT * FROM t_conversation WHERE id = #{id}")
    Conversation selectById(Long id);

    @Select("SELECT * FROM t_conversation WHERE user_id = #{userId} AND deleted = 0 " +
            "ORDER BY updated_time DESC")
    List<Conversation> listByUser(Long userId);

    @Update("UPDATE t_conversation SET title = #{title} WHERE id = #{id} AND user_id = #{userId} AND deleted = 0")
    int rename(@Param("id") Long id, @Param("userId") Long userId, @Param("title") String title);

    @Update("UPDATE t_conversation SET deleted = 1 WHERE id = #{id} AND user_id = #{userId} AND deleted = 0")
    int softDelete(@Param("id") Long id, @Param("userId") Long userId);
}
