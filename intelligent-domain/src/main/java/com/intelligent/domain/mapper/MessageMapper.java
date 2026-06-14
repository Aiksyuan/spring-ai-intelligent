package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.Message;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MessageMapper {

    @Insert("INSERT INTO t_message(id, conversation_id, role, content, media_url, token_usage, interrupted) " +
            "VALUES(#{id}, #{conversationId}, #{role}, #{content}, #{mediaUrl}, #{tokenUsage}, #{interrupted})")
    int insert(Message message);

    @Select("SELECT * FROM t_message WHERE conversation_id = #{conversationId} ORDER BY id ASC")
    List<Message> listByConversation(Long conversationId);
}
