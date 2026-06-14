package com.intelligent.server.mapper;

import com.intelligent.domain.entity.Message;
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
class MessageMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    MessageMapper messageMapper;

    private Message msg(long id, long convId, String role, String content) {
        Message m = new Message();
        m.setId(id);
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setInterrupted(false);
        return m;
    }

    @Test
    void insertAndListByConversationOrdered() {
        messageMapper.insert(msg(1L, 50L, "user", "你好"));
        messageMapper.insert(msg(2L, 50L, "assistant", "你好，有什么可以帮你"));
        messageMapper.insert(msg(3L, 51L, "user", "其他会话"));

        List<Message> list = messageMapper.listByConversation(50L);
        assertThat(list).extracting(Message::getId).containsExactly(1L, 2L);
        assertThat(list.get(0).getContent()).isEqualTo("你好");
        assertThat(list.get(0).getCreatedTime()).isNotNull();
    }

    @Test
    void insertWithUsageAndInterrupted() {
        Message m = msg(10L, 60L, "assistant", "半截回答");
        m.setTokenUsage("{\"prompt\":12,\"completion\":34}");
        m.setInterrupted(true);
        messageMapper.insert(m);

        Message found = messageMapper.listByConversation(60L).get(0);
        assertThat(found.getTokenUsage()).contains("\"prompt\":12");
        assertThat(found.getInterrupted()).isTrue();
    }
}
