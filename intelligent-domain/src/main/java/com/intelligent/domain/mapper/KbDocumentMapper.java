package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.KbDocument;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface KbDocumentMapper {

    @Insert("INSERT INTO t_kb_document(id, kb_id, filename, file_path, status) " +
            "VALUES(#{id}, #{kbId}, #{filename}, #{filePath}, #{status})")
    int insert(KbDocument doc);

    @Select("SELECT * FROM t_kb_document WHERE id = #{id}")
    KbDocument selectById(Long id);

    @Select("SELECT * FROM t_kb_document WHERE kb_id = #{kbId} ORDER BY id DESC")
    List<KbDocument> listByKb(Long kbId);

    @Update("UPDATE t_kb_document SET status = #{status}, chunk_count = #{chunkCount}, fail_reason = #{failReason} " +
            "WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("chunkCount") Integer chunkCount, @Param("failReason") String failReason);

    @Delete("DELETE FROM t_kb_document WHERE id = #{id}")
    int deleteById(Long id);
}
