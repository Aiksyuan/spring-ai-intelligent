package com.intelligent.server.mapper;

import com.intelligent.domain.entity.Conversation;
import com.intelligent.domain.mapper.ConversationMapper;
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
class ConversationMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    ConversationMapper conversationMapper;

    private Conversation newConversation(long id, long userId, String title) {
        Conversation c = new Conversation();
        c.setId(id);
        c.setUserId(userId);
        c.setTitle(title);
        c.setModelProvider("glm");
        c.setModelName("glm-5.1");
        c.setDeleted(false);
        return c;
    }

    @Test
    void insertAndSelectById() {
        conversationMapper.insert(newConversation(1L, 100L, "会话A"));
        Conversation found = conversationMapper.selectById(1L);
        assertThat(found).isNotNull();
        assertThat(found.getUserId()).isEqualTo(100L);
        assertThat(found.getTitle()).isEqualTo("会话A");
        assertThat(found.getDeleted()).isFalse();
        assertThat(found.getCreatedTime()).isNotNull();
    }

    @Test
    void listByUserExcludesDeletedAndOtherUsers() {
        conversationMapper.insert(newConversation(10L, 200L, "保留"));
        conversationMapper.insert(newConversation(11L, 200L, "已删"));
        conversationMapper.insert(newConversation(12L, 999L, "他人"));
        conversationMapper.softDelete(11L, 200L);

        List<Conversation> list = conversationMapper.listByUser(200L);
        assertThat(list).extracting(Conversation::getId).containsExactly(10L);
    }

    @Test
    void renameOnlyAffectsOwner() {
        conversationMapper.insert(newConversation(20L, 300L, "旧标题"));
        int updated = conversationMapper.rename(20L, 300L, "新标题");
        assertThat(updated).isEqualTo(1);
        assertThat(conversationMapper.selectById(20L).getTitle()).isEqualTo("新标题");

        int wrongOwner = conversationMapper.rename(20L, 301L, "黑客改名");
        assertThat(wrongOwner).isEqualTo(0);
    }

    @Test
    void softDeleteOnlyAffectsOwner() {
        conversationMapper.insert(newConversation(30L, 400L, "会话"));
        assertThat(conversationMapper.softDelete(30L, 401L)).isEqualTo(0);
        assertThat(conversationMapper.softDelete(30L, 400L)).isEqualTo(1);
        assertThat(conversationMapper.listByUser(400L)).isEmpty();
    }
}
