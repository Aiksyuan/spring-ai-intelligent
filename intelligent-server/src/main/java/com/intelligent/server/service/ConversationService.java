package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.domain.dto.chat.ConversationVO;
import com.intelligent.domain.dto.chat.CreateConversationRequest;
import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.entity.Conversation;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.ConversationMapper;
import com.intelligent.domain.mapper.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;

    public ConversationVO create(CreateConversationRequest req) {
        Conversation c = new Conversation();
        c.setId(IdUtil.getSnowflakeNextId());
        c.setUserId(UserContext.getUserId());
        c.setTitle(StrUtil.blankToDefault(req.getTitle(), "新会话"));
        c.setModelProvider(req.getProvider());
        c.setModelName(req.getModel());
        c.setDeleted(false);
        conversationMapper.insert(c);
        return ConversationVO.from(conversationMapper.selectById(c.getId()));
    }

    public List<ConversationVO> list() {
        return conversationMapper.listByUser(UserContext.getUserId()).stream()
                .map(ConversationVO::from)
                .toList();
    }

    public void rename(Long id, String title) {
        int updated = conversationMapper.rename(id, UserContext.getUserId(), title);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
    }

    public void delete(Long id) {
        int updated = conversationMapper.softDelete(id, UserContext.getUserId());
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
    }

    public List<MessageVO> messages(Long id) {
        verifyOwnership(id);
        return messageMapper.listByConversationWithFeedback(id, UserContext.getUserId());
    }

    public Message getMessageById(Long id) {
        return messageMapper.selectById(id);
    }

    /** 校验会话归属当前用户，供查消息/发消息复用。 */
    public Conversation verifyOwnership(Long conversationId) {
        Conversation c = conversationMapper.selectById(conversationId);
        if (c == null || Boolean.TRUE.equals(c.getDeleted())
                || !c.getUserId().equals(UserContext.getUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
        return c;
    }
}
