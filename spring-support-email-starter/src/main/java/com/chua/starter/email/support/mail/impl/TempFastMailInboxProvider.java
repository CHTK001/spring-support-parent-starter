package com.chua.starter.email.support.mail.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.email.support.mail.AccountInboxProvider;
import com.chua.starter.email.support.mail.MailboxAccountView;
import com.chua.starter.email.support.mail.MailboxAttachment;
import com.chua.starter.email.support.mail.MailboxFolder;
import com.chua.starter.email.support.mail.MailboxMessage;
import com.chua.starter.email.support.mail.MailboxQuery;
import com.chua.starter.email.support.mail.temp.TempFastMailClient;
import com.chua.starter.email.support.mail.temp.TempFastMailService;
import com.chua.starter.email.support.mail.temp.TempMailService;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * tempfastmail.com 临时邮箱收信实现。
 *
 * <p>只读来源：公开 API 没有已读回写与单封删除，supportsMarkSeen/supportsDelete 保持默认 false。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Spi("temp-fast-mail")
public class TempFastMailInboxProvider implements AccountInboxProvider {

    private static final String INBOX = "INBOX";

    private final TempFastMailClient client = new TempFastMailClient();

    @Override
    public String provider() {
        return TempFastMailService.PROVIDER;
    }

    @Override
    public Set<String> accountKinds() {
        return Set.of("EMAIL");
    }

    @Override
    public boolean supports(MailboxAccountView account) {
        return TempMailService.isTempMail(account)
                && TempFastMailService.PROVIDER.equalsIgnoreCase(TempMailService.providerOf(account));
    }

    @Override
    public List<MailboxFolder> folders(MailboxAccountView account, String secret) throws Exception {
        MailboxFolder folder = new MailboxFolder();
        folder.setKey(INBOX);
        folder.setName("收件箱");
        folder.setRole(INBOX);
        folder.setTotal(client.messages(uuidOf(account, secret)).size());
        folder.setUnread(0);
        return List.of(folder);
    }

    @Override
    public List<MailboxMessage> messages(MailboxAccountView account, String secret, MailboxQuery query) throws Exception {
        List<JsonNode> items = client.messages(uuidOf(account, secret));
        List<MailboxMessage> matched = new ArrayList<>();
        Long since = query == null ? null : query.getSince();
        String keyword = query == null ? null : StringUtils.trimToNull(query.getKeyword());
        for (JsonNode node : items) {
            if (since != null) {
                Long sent = parseTime(node.path("received_at").asText(null));
                if (sent == null || sent <= since) {
                    continue;
                }
            }
            if (keyword != null && !matches(node, keyword)) {
                continue;
            }
            matched.add(toSummary(node));
        }
        if (query != null && Boolean.TRUE.equals(query.getOldestFirst())) {
            Collections.reverse(matched);
        }
        int offset = query == null || query.getOffset() == null ? 0 : Math.max(0, query.getOffset());
        int limit = query == null || query.getLimit() == null ? 0 : query.getLimit();
        if (limit <= 0) {
            limit = 20;
        }
        int from = Math.min(offset, matched.size());
        int to = Math.min(from + limit, matched.size());
        return new ArrayList<>(matched.subList(from, to));
    }

    @Override
    public MailboxMessage message(MailboxAccountView account, String secret, String folder, String messageId)
            throws Exception {
        JsonNode detail = client.message(uuidOf(account, secret), messageId);
        if (detail == null || detail.isMissingNode()) {
            return null;
        }
        MailboxMessage message = toSummary(detail);
        String html = detail.path("html").asText(null);
        if (StringUtils.isNotBlank(html)) {
            message.setContent(html);
            message.setContentType("html");
        } else {
            message.setContent("");
            message.setContentType("text");
        }
        return message;
    }

    /** uuid：优先 config.tempUuid，回落传入的 secret（兼容早期落库） */
    private String uuidOf(MailboxAccountView account, String secret) {
        Object config = account.getConfig();
        if (config instanceof Map<?, ?> map) {
            Object v = map.get("tempUuid");
            if (v != null && StringUtils.isNotBlank(String.valueOf(v))) {
                return String.valueOf(v);
            }
        }
        return secret == null ? "" : secret;
    }

    private MailboxMessage toSummary(JsonNode node) {
        MailboxMessage message = new MailboxMessage();
        message.setId(node.path("uuid").asText(""));
        message.setFolder(INBOX);
        message.setSubject(StringUtils.defaultString(node.path("subject").asText(null), "(无主题)"));
        message.setFrom(addressText(node.path("from")));
        message.setTo(addressText(node.path("real_to")));
        message.setSentAt(parseTime(node.path("received_at").asText(null)));
        message.setPreview(StringUtils.defaultString(node.path("subject").asText(null), ""));
        message.setUnread(true);
        message.setAttachments(new ArrayList<MailboxAttachment>());
        message.setHasAttachment(false);
        return message;
    }

    private String addressText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        return node.isTextual() ? node.asText("") : node.path("address").asText("");
    }

    private boolean matches(JsonNode node, String keyword) {
        String needle = keyword.toLowerCase(Locale.ROOT);
        String haystack = (node.path("subject").asText("") + " " + node.path("from").asText("")).toLowerCase(Locale.ROOT);
        return haystack.contains(needle);
    }

    private Long parseTime(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant().toEpochMilli();
        } catch (Exception e) {
            return null;
        }
    }
}
