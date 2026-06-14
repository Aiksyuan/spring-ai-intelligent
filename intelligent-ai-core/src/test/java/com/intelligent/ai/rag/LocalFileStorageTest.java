package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LocalFileStorageTest {

    @Test
    void storeAndResolve(@TempDir Path tmp) throws Exception {
        LocalFileStorage storage = new LocalFileStorage(tmp.toString());
        String stored = storage.store("hello.txt",
                new ByteArrayInputStream("你好世界".getBytes(StandardCharsets.UTF_8)));
        assertThat(stored).isNotBlank();
        Path resolved = storage.resolve(stored);
        assertThat(Files.exists(resolved)).isTrue();
        assertThat(Files.readString(resolved)).isEqualTo("你好世界");
        // 文件名应保留原始扩展名，便于 Tika 识别类型
        assertThat(stored).endsWith(".txt");
    }
}
