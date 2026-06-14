package com.intelligent.server.mapper;

import com.intelligent.domain.entity.KbDocument;
import com.intelligent.domain.mapper.KbDocumentMapper;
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
class KbDocumentMapperTest {

    @Container @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    KbDocumentMapper docMapper;

    private KbDocument doc(long id, long kbId, String name) {
        KbDocument d = new KbDocument();
        d.setId(id); d.setKbId(kbId); d.setFilename(name);
        d.setFilePath("/tmp/" + name); d.setStatus("PARSING");
        return d;
    }

    @Test
    void insertUpdateStatusListDelete() {
        docMapper.insert(doc(1L, 50L, "a.pdf"));
        docMapper.insert(doc(2L, 50L, "b.txt"));
        assertThat(docMapper.listByKb(50L)).hasSize(2);

        docMapper.updateStatus(1L, "READY", 12, null);
        KbDocument d = docMapper.selectById(1L);
        assertThat(d.getStatus()).isEqualTo("READY");
        assertThat(d.getChunkCount()).isEqualTo(12);

        docMapper.updateStatus(2L, "FAILED", null, "解析失败");
        assertThat(docMapper.selectById(2L).getFailReason()).isEqualTo("解析失败");

        docMapper.deleteById(1L);
        assertThat(docMapper.listByKb(50L)).extracting(KbDocument::getId).containsExactly(2L);
    }
}
