package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.chat.ConversationVO;
import com.intelligent.domain.dto.chat.CreateConversationRequest;
import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.dto.chat.RenameConversationRequest;
import com.intelligent.server.service.ConversationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;

    @PostMapping
    public Result<ConversationVO> create(@RequestBody @Valid CreateConversationRequest req) {
        return Result.ok(conversationService.create(req));
    }

    @GetMapping
    public Result<List<ConversationVO>> list() {
        return Result.ok(conversationService.list());
    }

    @PutMapping("/{id}")
    public Result<Void> rename(@PathVariable("id") Long id, @RequestBody @Valid RenameConversationRequest req) {
        conversationService.rename(id, req.getTitle());
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        conversationService.delete(id);
        return Result.ok();
    }

    @GetMapping("/{id}/messages")
    public Result<List<MessageVO>> messages(@PathVariable("id") Long id) {
        return Result.ok(conversationService.messages(id));
    }
}
