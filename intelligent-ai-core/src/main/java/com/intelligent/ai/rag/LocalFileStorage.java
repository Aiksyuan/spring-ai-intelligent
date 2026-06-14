package com.intelligent.ai.rag;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(String rootDir) {
        this.root = Paths.get(rootDir);
        FileUtil.mkdir(this.root.toFile());
    }

    @Override
    public String store(String originalFilename, InputStream content) {
        String ext = FileUtil.extName(originalFilename);
        String id = IdUtil.getSnowflakeNextId() + (ext == null || ext.isBlank() ? "" : "." + ext);
        Path target = root.resolve(id);
        try {
            Files.copy(content, target);
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件存储失败：" + e.getMessage());
        }
        return id;
    }

    @Override
    public Path resolve(String storedId) {
        return root.resolve(storedId);
    }
}
