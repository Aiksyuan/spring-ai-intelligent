package com.intelligent.server.mapper;

import com.intelligent.domain.entity.KnowledgeBase;
import com.intelligent.domain.mapper.KnowledgeBaseMapper;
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
class KnowledgeBaseMapperTest {

    @Container @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    KnowledgeBaseMapper kbMapper;

    private KnowledgeBase kb(long id, long userId, String name) {
        KnowledgeBase k = new KnowledgeBase();
        k.setId(id); k.setUserId(userId); k.setName(name); k.setDescription("desc");
        return k;
    }

    @Test
    void insertSelectListDelete() {
        kbMapper.insert(kb(1L, 100L, "KB-A"));
        kbMapper.insert(kb(2L, 100L, "KB-B"));
        kbMapper.insert(kb(3L, 999L, "他人"));

        assertThat(kbMapper.selectById(1L).getName()).isEqualTo("KB-A");
        List<KnowledgeBase> list = kbMapper.listByUser(100L);
        assertThat(list).extracting(KnowledgeBase::getId).containsExactlyInAnyOrder(1L, 2L);

        assertThat(kbMapper.deleteByIdAndUser(1L, 101L)).isEqualTo(0); // 非属主
        assertThat(kbMapper.deleteByIdAndUser(1L, 100L)).isEqualTo(1);
        assertThat(kbMapper.listByUser(100L)).extracting(KnowledgeBase::getId).containsExactly(2L);
    }
}
