package com.intelligent.ai.rag;

import java.io.InputStream;
import java.nio.file.Path;

/** 文件存储抽象，默认本地磁盘，生产可换 OSS。 */
public interface FileStorage {
    /** 存储文件，返回相对存储标识（含原扩展名）。 */
    String store(String originalFilename, InputStream content);

    /** 把存储标识解析为可读取的本地路径（OSS 实现可先下载到临时文件）。 */
    Path resolve(String storedId);
}
