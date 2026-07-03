package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.chat.FeedbackRequest;
import com.intelligent.server.service.MessageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @PostMapping("/{id}/feedback")
    public Result<Void> feedback(@PathVariable Long id,
                                 @Valid @RequestBody FeedbackRequest req) {
        messageService.submitFeedback(id, req.getValue());
        return Result.ok();
    }
}
