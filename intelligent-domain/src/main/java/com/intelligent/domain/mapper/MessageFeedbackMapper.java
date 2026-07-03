package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.MessageFeedback;
import org.apache.ibatis.annotations.*;

@Mapper
public interface MessageFeedbackMapper {

    @Insert("INSERT INTO t_message_feedback(id, message_id, user_id, value) " +
            "VALUES(#{id}, #{messageId}, #{userId}, #{value})")
    int insert(MessageFeedback feedback);

    @Update("UPDATE t_message_feedback SET value = #{value} " +
            "WHERE message_id = #{messageId} AND user_id = #{userId}")
    int update(@Param("messageId") Long messageId, @Param("userId") Long userId,
               @Param("value") Integer value);

    @Delete("DELETE FROM t_message_feedback WHERE message_id = #{messageId} AND user_id = #{userId}")
    int delete(@Param("messageId") Long messageId, @Param("userId") Long userId);

    @Select("SELECT * FROM t_message_feedback WHERE message_id = #{messageId} AND user_id = #{userId}")
    MessageFeedback selectByMessageAndUser(@Param("messageId") Long messageId,
                                           @Param("userId") Long userId);
}
