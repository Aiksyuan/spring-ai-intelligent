package com.intelligent.ai.chat;

/** SSE 事件名常量。 */
public final class SseEvent {
    public static final String MESSAGE = "message";
    public static final String TOOL = "tool";
    public static final String ERROR = "error";
    public static final String DONE = "done";

    private SseEvent() {
    }
}
