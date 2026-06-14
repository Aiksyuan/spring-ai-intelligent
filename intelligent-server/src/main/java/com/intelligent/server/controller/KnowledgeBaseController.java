package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.kb.*;
import com.intelligent.server.service.KnowledgeBaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeBaseController {

    private final KnowledgeBaseService kbService;

    @PostMapping
    public Result<KbVO> create(@RequestBody @Valid CreateKbRequest req) {
        return Result.ok(kbService.create(req));
    }

    @GetMapping
    public Result<List<KbVO>> list() {
        return Result.ok(kbService.list());
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        kbService.delete(id);
        return Result.ok();
    }

    @PostMapping("/{id}/documents")
    public Result<KbDocumentVO> upload(@PathVariable("id") Long id,
                                       @RequestParam("file") MultipartFile file) {
        return Result.ok(kbService.upload(id, file));
    }

    @GetMapping("/{id}/documents")
    public Result<List<KbDocumentVO>> listDocuments(@PathVariable("id") Long id) {
        return Result.ok(kbService.listDocuments(id));
    }

    @DeleteMapping("/{id}/documents/{docId}")
    public Result<Void> deleteDocument(@PathVariable("id") Long id, @PathVariable("docId") Long docId) {
        kbService.deleteDocument(id, docId);
        return Result.ok();
    }

    @PostMapping("/{id}/search")
    public Result<List<SearchHitVO>> search(@PathVariable("id") Long id,
                                            @RequestBody @Valid KbSearchRequest req) {
        return Result.ok(kbService.search(id, req));
    }
}
