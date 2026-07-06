package com.intelligent.domain.mapper;

import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.entity.Message;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MessageMapper {

    @Insert("INSERT INTO t_message(id, conversation_id, role, content, media_url, token_usage, interrupted, sources_json) " +
            "VALUES(#{id}, #{conversationId}, #{role}, #{content}, #{mediaUrl}, #{tokenUsage}, #{interrupted}, #{sourcesJson})")
    int insert(Message message);

    @Select("SELECT * FROM t_message WHERE conversation_id = #{conversationId} ORDER BY id ASC")
    List<Message> listByConversation(Long conversationId);

    @Select("SELECT m.*, f.value AS feedback " +
            "FROM t_message m " +
            "LEFT JOIN t_message_feedback f ON f.message_id = m.id AND f.user_id = #{userId} " +
            "WHERE m.conversation_id = #{conversationId} ORDER BY m.id ASC")
    List<MessageVO> listByConversationWithFeedback(@Param("conversationId") Long conversationId,
                                                   @Param("userId") Long userId);

    @Select("SELECT * FROM t_message WHERE id = #{id}")
    Message selectById(Long id);
}
