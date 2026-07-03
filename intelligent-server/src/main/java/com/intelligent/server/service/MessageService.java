package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.entity.MessageFeedback;
import com.intelligent.domain.mapper.MessageFeedbackMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageFeedbackMapper feedbackMapper;
    private final ConversationService conversationService;

    /**
     * 提交反馈。同值再次点击则撤销（DELETE），异值则覆盖（UPDATE），无记录则新增（INSERT）。
     * value 必须为 1 或 -1，消息必须属于当前用户的会话。
     */
    public void submitFeedback(Long messageId, Integer value) {
        if (value != 1 && value != -1) {
            throw new BizException(ErrorCode.BAD_REQUEST, "value 只能为 1 或 -1");
        }

        Message message = conversationService.getMessageById(messageId);
        if (message == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        conversationService.verifyOwnership(message.getConversationId());

        Long userId = UserContext.getUserId();
        MessageFeedback existing = feedbackMapper.selectByMessageAndUser(messageId, userId);

        if (existing == null) {
            MessageFeedback fb = new MessageFeedback();
            fb.setId(IdUtil.getSnowflakeNextId());
            fb.setMessageId(messageId);
            fb.setUserId(userId);
            fb.setValue(value);
            feedbackMapper.insert(fb);
        } else if (existing.getValue().equals(value)) {
            feedbackMapper.delete(messageId, userId);
        } else {
            feedbackMapper.update(messageId, userId, value);
        }
    }
}
