package com.chua.starter.email.support.mail.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.email.support.mail.AccountInboxProvider;
import com.chua.starter.email.support.mail.MailboxAccountView;
import com.chua.starter.email.support.mail.MailboxAttachment;
import com.chua.starter.email.support.mail.MailboxFolder;
import com.chua.starter.email.support.mail.MailboxMessage;
import com.chua.starter.email.support.mail.MailboxQuery;
import com.chua.starter.email.support.mail.temp.CatchMailClient;
import com.chua.starter.email.support.mail.temp.CatchMailService;
import com.chua.starter.email.support.mail.temp.TempMailService;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Catchmail 临时邮箱收信实现。
 *
 * <p>只读来源；上游有删除端点但本实现保持 supportsDelete=false（只读口径与其余临时邮箱一致）。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Spi("catch-mail")
public class CatchMailInboxProvider implements AccountInboxProvider {

    private static final String INBOX = "INBOX";

    private final CatchMailClient client = new CatchMailClient();

    @Override
    public String provider() {
        return CatchMailService.PROVIDER;
    }

    @Override
    public Set<String> accountKinds() {
        return Set.of("EMAIL");
    }

    @Override
    public boolean supports(MailboxAccountView account) {
        return TempMailService.isTempMail(account)
                && CatchMailService.PROVIDER.equalsIgnoreCase(TempMailService.providerOf(account));
    }

    @Override
    public List<MailboxFolder> folders(MailboxAccountView account, String secret) throws Exception {
        MailboxFolder folder = new MailboxFolder();
        folder.setKey(INBOX);
        folder.setName("收件箱");
        folder.setRole(INBOX);
        folder.setTotal(client.messages(account.getUsername()).size());
        folder.setUnread(0);
        return List.of(folder);
    }

    @Override
    public List<MailboxMessage> messages(MailboxAccountView account, String secret, MailboxQuery query) throws Exception {
        List<JsonNode> items = client.messages(account.getUsername());
        List<MailboxMessage> matched = new ArrayList<>();
        Long since = query == null ? null : query.getSince();
        String keyword = query == null ? null : StringUtils.trimToNull(query.getKeyword());
        for (JsonNode node : items) {
            if (since != null) {
                Long sent = parseTime(firstText(node, "date", "receivedAt", "received_at", "createdAt", "timestamp"));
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
        JsonNode detail = client.message(account.getUsername(), messageId);
        if (detail == null || detail.isMissingNode() || detail.path("id").isMissingNode()) {
            return null;
        }
        MailboxMessage message = toSummary(detail);
        JsonNode body = detail.path("body");
        String html = firstText(body, "html", "bodyHtml", "body_html");
        String text = firstText(body, "text", "plainText", "body_text");
        if (StringUtils.isBlank(html)) {
            html = firstText(detail, "html", "bodyHtml", "body_html");
        }
        if (StringUtils.isBlank(text)) {
            text = firstText(detail, "text", "plainText", "body_text");
        }
        if (StringUtils.isNotBlank(html)) {
            message.setContent(html);
            message.setContentType("html");
        } else {
            message.setContent(StringUtils.defaultString(text, ""));
            message.setContentType("text");
        }
        return message;
    }

    private MailboxMessage toSummary(JsonNode node) {
        MailboxMessage message = new MailboxMessage();
        message.setId(firstText(node, "id", "uuid"));
        message.setFolder(INBOX);
        message.setSubject(StringUtils.defaultString(firstText(node, "subject"), "(无主题)"));
        message.setFrom(addressText(node.path("from")));
        message.setTo(addressText(node.path("to")));
        message.setSentAt(parseTime(firstText(node, "date", "receivedAt", "received_at", "createdAt", "timestamp")));
        message.setPreview(StringUtils.defaultString(firstText(node, "subject"), ""));
        message.setUnread(true);
        message.setAttachments(new ArrayList<MailboxAttachment>());
        message.setHasAttachment(false);
        return message;
    }

    private String addressText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText("");
        }
        if (node.isArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonNode item : node) {
                String text = addressText(item);
                if (StringUtils.isNotBlank(text)) {
                    parts.add(text);
                }
            }
            return String.join(", ", parts);
        }
        String name = node.path("name").asText("");
        String address = node.path("address").asText("");
        return StringUtils.isBlank(name) ? address : name + " <" + address + ">";
    }

    private boolean matches(JsonNode node, String keyword) {
        String needle = keyword.toLowerCase(Locale.ROOT);
        String haystack = (firstText(node, "subject") + " " + firstText(node, "from")).toLowerCase(Locale.ROOT);
        return haystack.contains(needle);
    }

    private String firstText(JsonNode node, String... keys) {
        for (String key : keys) {
            String v = node.path(key).asText(null);
            if (StringUtils.isNotBlank(v)) {
                return v;
            }
        }
        return "";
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
