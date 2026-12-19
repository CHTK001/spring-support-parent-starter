package com.chua.starter.ai.support.model;

import com.chua.starter.ai.capability.error.AiCapabilityException;

import java.util.Collection;
import java.util.Map;

/**
 * Rejects chat inputs whose authorized content resolution is not implemented.
 *
 * <p>Uploaded paths and client supplied URLs are not authorization grants. Until
 * attachment resolution and scoped knowledge retrieval are connected, accepting
 * these inputs would silently turn the request into a different, text-only one.
 * This guard must run before persistence, billing or model invocation.</p>
 *
 * @author CH
 */
public final class ChatInputCapabilityPolicy {

    /** Input fields which currently have no authorized content resolver. */
    private static final String[] RESOURCE_FIELDS = {
            "files", "fileIds", "filesMeta", "knowledgeBaseIds"
    };

    /** Utility class. */
    private ChatInputCapabilityPolicy() {
    }

    /**
     * Validates transport input used by SSE, WebSocket and background send.
     *
     * @param body decoded request body
     */
    public static void requireSupportedTransport(Map<String, Object> body) {
        if (body == null) {
            throw new AiCapabilityException(AiCapabilityException.INVALID_PARAM, "聊天请求不能为空");
        }
        validateFields(body);
        Object userMessage = body.get("userMessage");
        if (userMessage instanceof Map<?, ?> message) {
            validateFields(message);
        }
    }

    /**
     * Validates the typed facade contract, including externally supplied history.
     *
     * @param request chat request
     */
    public static void requireSupportedRequest(AiChatRequest request) {
        if (request == null) {
            throw new AiCapabilityException(AiCapabilityException.INVALID_PARAM, "聊天请求不能为空");
        }
        validateField("files", request.getFiles());
        validateField("fileIds", request.getFileIds());
        validateField("filesMeta", request.getFilesMeta());
        validateField("knowledgeBaseIds", request.getKnowledgeBaseIds());
        if (request.getMessages() != null) {
            for (Map<String, Object> message : request.getMessages()) {
                if (message != null) {
                    validateFields(message);
                }
            }
        }
    }

    /**
     * Validates resource fields without dereferencing untrusted paths or URLs.
     *
     * @param values decoded field values
     */
    private static void validateFields(Map<?, ?> values) {
        for (String field : RESOURCE_FIELDS) {
            validateField(field, values.get(field));
        }
    }

    /**
     * Null and empty arrays retain text-only compatibility.
     *
     * @param field input field name
     * @param value raw value
     */
    private static void validateField(String field, Object value) {
        if (value == null) {
            return;
        }
        if (!(value instanceof Collection<?> items)) {
            throw new AiCapabilityException(AiCapabilityException.INVALID_PARAM, field + " 必须是数组");
        }
        if (!items.isEmpty()) {
            throw new AiCapabilityException(AiCapabilityException.NOT_IMPLEMENTED,
                    "当前聊天尚未接通附件内容解析和指定知识库检索，请移除附件及知识库后重试；请求未发送给模型",
                    Map.of("field", field, "capability", "authorized-chat-resources"));
        }
    }
}
