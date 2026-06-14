package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.KnowledgeBase;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface KnowledgeBaseMapper {

    @Insert("INSERT INTO t_knowledge_base(id, user_id, name, description) " +
            "VALUES(#{id}, #{userId}, #{name}, #{description})")
    int insert(KnowledgeBase kb);

    @Select("SELECT * FROM t_knowledge_base WHERE id = #{id}")
    KnowledgeBase selectById(Long id);

    @Select("SELECT * FROM t_knowledge_base WHERE user_id = #{userId} ORDER BY updated_time DESC")
    List<KnowledgeBase> listByUser(Long userId);

    @Delete("DELETE FROM t_knowledge_base WHERE id = #{id} AND user_id = #{userId}")
    int deleteByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);
}
