package com.intelligent.server.mapper;

import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class UserMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    UserMapper userMapper;

    @Test
    void insertAndSelectByUsername() {
        User user = new User();
        user.setId(1L);
        user.setUsername("alice");
        user.setPassword("encoded-password");
        user.setNickname("Alice");
        user.setStatus(1);

        int rows = userMapper.insert(user);
        assertThat(rows).isEqualTo(1);

        User found = userMapper.selectByUsername("alice");
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(1L);
        assertThat(found.getPassword()).isEqualTo("encoded-password");
        assertThat(found.getCreatedTime()).isNotNull();
    }

    @Test
    void selectByIdShouldReturnNullWhenAbsent() {
        assertThat(userMapper.selectById(999L)).isNull();
    }
}
