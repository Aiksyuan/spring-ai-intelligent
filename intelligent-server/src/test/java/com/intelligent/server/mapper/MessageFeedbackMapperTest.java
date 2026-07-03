package com.intelligent.server.mapper;

import cn.hutool.core.util.IdUtil;
import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.entity.MessageFeedback;
import com.intelligent.domain.mapper.MessageFeedbackMapper;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class MessageFeedbackMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired MessageFeedbackMapper feedbackMapper;
    @Autowired MessageMapper messageMapper;

    private Message msg(long id, long convId) {
        Message m = new Message();
        m.setId(id);
        m.setConversationId(convId);
        m.setRole("assistant");
        m.setContent("回答");
        m.setInterrupted(false);
        return m;
    }

    private MessageFeedback fb(long messageId, long userId, int value) {
        MessageFeedback f = new MessageFeedback();
        f.setId(IdUtil.getSnowflakeNextId());
        f.setMessageId(messageId);
        f.setUserId(userId);
        f.setValue(value);
        return f;
    }

    @Test
    void insertAndSelect() {
        messageMapper.insert(msg(1L, 10L));
        feedbackMapper.insert(fb(1L, 100L, 1));

        MessageFeedback found = feedbackMapper.selectByMessageAndUser(1L, 100L);
        assertThat(found).isNotNull();
        assertThat(found.getValue()).isEqualTo(1);
    }

    @Test
    void updateFeedback() {
        messageMapper.insert(msg(2L, 10L));
        feedbackMapper.insert(fb(2L, 100L, 1));
        feedbackMapper.update(2L, 100L, -1);

        assertThat(feedbackMapper.selectByMessageAndUser(2L, 100L).getValue()).isEqualTo(-1);
    }

    @Test
    void deleteFeedback() {
        messageMapper.insert(msg(3L, 10L));
        feedbackMapper.insert(fb(3L, 100L, 1));
        feedbackMapper.delete(3L, 100L);

        assertThat(feedbackMapper.selectByMessageAndUser(3L, 100L)).isNull();
    }

    @Test
    void listByConversationWithFeedback_returnsNullFeedbackWhenNone() {
        messageMapper.insert(msg(4L, 20L));
        List<MessageVO> list = messageMapper.listByConversationWithFeedback(20L, 100L);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getFeedback()).isNull();
    }

    @Test
    void listByConversationWithFeedback_returnsFeedbackForCurrentUser() {
        messageMapper.insert(msg(5L, 30L));
        feedbackMapper.insert(fb(5L, 200L, 1));   // user 200 点赞
        feedbackMapper.insert(fb(5L, 201L, -1));  // user 201 踩（另一用户）

        List<MessageVO> forUser200 = messageMapper.listByConversationWithFeedback(30L, 200L);
        assertThat(forUser200.get(0).getFeedback()).isEqualTo(1);

        List<MessageVO> forUser201 = messageMapper.listByConversationWithFeedback(30L, 201L);
        assertThat(forUser201.get(0).getFeedback()).isEqualTo(-1);
    }
}
