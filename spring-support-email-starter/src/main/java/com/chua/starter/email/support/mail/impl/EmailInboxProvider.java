package com.chua.starter.email.support.mail.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.email.support.mail.MailboxFolder;
import com.chua.starter.email.support.mail.MailboxAttachment;
import com.chua.starter.email.support.mail.MailboxMessage;
import com.chua.starter.email.support.mail.MailboxQuery;
import com.chua.starter.email.support.mail.MailboxSendRequest;
import com.chua.starter.email.support.mail.temp.TempMailService;
import com.chua.starter.email.support.mail.MailboxAccountView;
import com.chua.starter.email.support.mail.AccountInboxProvider;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.angus.mail.imap.IMAPStore;
import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.search.FlagTerm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 邮件收信实现（IMAP / IMAPS）。
 *
 * <p>为什么不用 {@code EmailClient#fetch()}：那个方法只回主题 / 发件人 / 正文，
 * 没有文件夹、UID 与已读标记，界面做「收件箱 / 已发送」切换和分页时需要这些信息；
 * 且它把异常吞掉后返回空列表，会让用户误以为「没有邮件」。这里直接用
 * {@code jakarta.mail} 打开 Store，异常原样抛出，由编排层翻译成可读提示。</p>
 *
 * <p>主机与端口的解析顺序：{@code config.imapHost} → 由 {@code endpoint}
 * （SMTP 主机）推导（{@code smtp.qq.com} → {@code imap.qq.com}）；
 * 端口：{@code config.imapPort} → SSL 用 993，否则用 143。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Spi("email-imap")
@Slf4j
public class EmailInboxProvider implements AccountInboxProvider {

    /**
     * 支持的账号种类
     */
    private static final String KIND_EMAIL = "EMAIL";

    /**
     * 收件箱服务端名（所有 IMAP 服务商统一）
     */
    private static final String INBOX = "INBOX";

    /**
     * 单张内嵌图体积上限：超过则不做 data URI 转换，正文保留原 {@code cid:} 引用
     */
    private static final int MAX_INLINE_IMAGE_BYTES = 512 * 1024;

    /**
     * 内嵌图总字节上限（base64 后体积约 +33%，避免详情响应体失控）
     */
    private static final long MAX_INLINE_TOTAL_BYTES = 4L * 1024 * 1024;

    /**
     * 单封邮件最多内嵌几张图
     */
    private static final int MAX_INLINE_IMAGES = 12;

    /**
     * IMAPS 默认端口
     */
    private static final int IMAPS_PORT = 993;

    /**
     * IMAP 默认端口
     */
    private static final int IMAP_PORT = 143;

    /**
     * 单次最多取多少封
     */
    private static final int MAX_LIMIT = 100;

    /**
     * 建连超时（毫秒）
     */
    private static final int CONNECT_TIMEOUT = 8000;

    /**
     * 读超时（毫秒）
     */
    private static final int READ_TIMEOUT = 20000;

    /**
     * 列表摘要长度
     */
    private static final int PREVIEW_LENGTH = 160;

    /**
     * 默认取信条数
     */
    private static final int DEFAULT_LIMIT = 20;

    /**
     * 按时间过滤时单次回扫的邮件数（分块避免一次拉全量信封）
     */
    private static final int SINCE_SCAN_CHUNK = 100;

    /**
     * 端口取值下界（不含，即最小合法端口）
     */
    private static final int PORT_MIN = 1;

    /**
     * 端口取值上界（含）
     */
    private static final int PORT_MAX = 65535;

    /**
     * HTML 标签
     */
    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    /**
     * 连续空白
     */
    private static final Pattern BLANK = Pattern.compile("\\s+");

    /**
     * 文件夹角色 → 界面名
     */
    private static final Map<String, String> ROLE_LABELS = Map.of(
            "INBOX", "收件箱",
            "ARCHIVE", "归档",
            "SENT", "已发送",
            "DRAFT", "草稿箱",
            "JUNK", "垃圾邮件",
            "TRASH", "已删除");

    /**
     * 文件夹角色顺序（界面展示顺序）
     */
    private static final List<String> ROLE_ORDER = List.of("INBOX", "ARCHIVE", "SENT", "DRAFT", "JUNK", "TRASH");

    /**
     * {@inheritDoc}
     */
    @Override
    public String provider() {
        return "email-imap";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Set<String> accountKinds() {
        return Set.of(KIND_EMAIL);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(MailboxAccountView account) {
        return account != null
                && !TempMailService.isTempMail(account)
                && KIND_EMAIL.equalsIgnoreCase(account.getKind())
                && !"pop3".equals(configString(account, "inboxMode"))
                && StringUtils.isNotBlank(account.getUsername())
                && StringUtils.isNotBlank(imapHost(account));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<MailboxFolder> folders(MailboxAccountView account, String secret) throws Exception {
        Store store = open(account, secret);
        Folder current = null;
        try {
            Map<String, Folder> candidates = discover(store);
            List<MailboxFolder> result = new ArrayList<>();
            for (String role : ROLE_ORDER) {
                Folder folder = candidates.get(role);
                if (folder == null) {
                    continue;
                }
                MailboxFolder view = new MailboxFolder();
                view.setKey(folder.getFullName());
                view.setName(ROLE_LABELS.getOrDefault(role, role));
                view.setRole(role);
                try {
                    folder.open(Folder.READ_ONLY);
                    current = folder;
                    view.setTotal(folder.getMessageCount());
                    view.setUnread(folder.getUnreadMessageCount());
                } catch (MessagingException e) {
                    // 单个文件夹打不开不影响其它文件夹展示
                    view.setTotal(0);
                    view.setUnread(0);
                } finally {
                    close(current);
                    current = null;
                }
                result.add(view);
            }
            return result;
        } finally {
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<MailboxMessage> messages(MailboxAccountView account, String secret, MailboxQuery query) throws Exception {
        MailboxQuery effective = query == null ? new MailboxQuery() : query;
        String folderName = StringUtils.isBlank(effective.getFolder()) ? INBOX : effective.getFolder().trim();
        int limit = clampLimit(effective.getLimit());
        int offset = effective.getOffset() == null ? 0 : Math.max(0, effective.getOffset());
        String keyword = StringUtils.trimToNull(effective.getKeyword());
        boolean unreadOnly = Boolean.TRUE.equals(effective.getUnreadOnly());
        // 已读 / 未读互斥：readOnly 优先（筛选项是单选，同传时兜底避免恒空）
        boolean readOnly = Boolean.TRUE.equals(effective.getReadOnly());
        if (readOnly) {
            unreadOnly = false;
        }
        boolean flaggedOnly = Boolean.TRUE.equals(effective.getFlaggedOnly());
        boolean attachmentOnly = Boolean.TRUE.equals(effective.getAttachmentOnly());
        boolean oldestFirst = Boolean.TRUE.equals(effective.getOldestFirst());
        boolean preferUnread = Boolean.TRUE.equals(effective.getPreferUnread());
        Long since = effective.getSince();

        Store store = open(account, secret);
        Folder folder = null;
        try {
            folder = store.getFolder(folderName);
            if (folder == null || !folder.exists()) {
                throw new MessagingException("邮箱文件夹不存在: " + folderName);
            }
            folder.open(Folder.READ_ONLY);
            // 未读优先只在首屏启用：翻页必须保持稳定顺序，否则「加载更多」会重复或漏信
            // 带标星/附件筛选时统一走过滤后分页，避免「先取一页再过滤」漏信；
            // 未读优先与筛选互斥：筛选时按时间序取，避免未读把筛选结果挤出首屏。
            // oldestFirst 从最旧一封起分页（offset 是 asc 方向上的位移），不能把最新页倒序冒充最旧页。
            // unreadOnly+oldestFirst 同理走 filteredPage 升序分页；preferUnread 时仍走现状首屏口径，互斥不叠加。
            List<MailboxMessage> result;
            if (oldestFirst && since == null && !flaggedOnly && !unreadOnly && !readOnly && keyword == null && !attachmentOnly) {
                result = new ArrayList<>();
                for (Message message : oldestPage(folder, offset, limit)) {
                    result.add(toView(message, folder, false));
                }
            } else if (flaggedOnly || attachmentOnly || keyword != null || readOnly || (oldestFirst && !preferUnread)) {
                result = filteredPage(folder, folderName, offset, limit, unreadOnly, readOnly,
                        flaggedOnly, attachmentOnly, keyword, since, oldestFirst);
            } else {
                List<Message> picked;
                if (since != null) {
                    // 轮询新邮件 / 收取范围：必须先按时间过滤再分页，否则最新一页全是旧邮件时会漏信
                    picked = sincePage(folder, since, offset, limit, unreadOnly);
                } else if (unreadOnly) {
                    picked = unreadPage(folder, offset, limit);
                } else if (preferUnread && offset == 0) {
                    picked = unreadFirstPage(folder, limit);
                } else {
                    picked = latestPage(folder, offset, limit);
                }
                result = new ArrayList<>(picked.size());
                for (Message message : picked) {
                    result.add(toView(message, folder, false));
                }
            }
            return result;
        } finally {
            close(folder);
            close(store);
        }
    }

    /**
     * 取最旧一页（按邮件序号正序，最旧在前）。
     *
     * @param folder 已打开的文件夹
     * @param offset 跳过多少封（从最旧一封起）
     * @param limit  取多少封
     * @return 邮件（最旧在前）
     * @throws MessagingException 协议异常
     */
    private List<Message> oldestPage(Folder folder, int offset, int limit) throws MessagingException {
        int total = folder.getMessageCount();
        if (total < 1 || offset >= total) {
            return List.of();
        }
        int start = offset + 1;
        int end = Math.min(total, start + limit - 1);
        return new ArrayList<>(Arrays.asList(folder.getMessages(start, end)));
    }

    /**
     * 取最新一页（按邮件序号倒序，最新在前）。
     *
     * @param folder 已打开的文件夹
     * @param offset 跳过多少封
     * @param limit  取多少封
     * @return 邮件（最新在前）
     * @throws MessagingException 协议异常
     */
    private List<Message> latestPage(Folder folder, int offset, int limit) throws MessagingException {
        int total = folder.getMessageCount();
        int end = total - offset;
        if (end < 1) {
            return List.of();
        }
        int start = Math.max(1, end - limit + 1);
        return descending(Arrays.asList(folder.getMessages(start, end)));
    }

    /**
     * 按发送时间取信：从最新一封往前扫，只保留 {@code sentAt >= since} 的邮件。
     *
     * <p>不能「先取最新一页再过滤」：若最新一页全是旧邮件，过滤后会是空列表，
     * 轮询会不断把空结果当正常；分页后再过滤还会让「加载更多」漏信。因此先按时间
     * 过滤、再套用 offset / limit，并按块回扫，避免一次拉取整个信箱。</p>
     *
     * @param folder     已打开的文件夹
     * @param since      起始时间（毫秒，含；发送时间为空的邮件视为不匹配）
     * @param offset     跳过多少封匹配邮件
     * @param limit      取多少封匹配邮件
     * @param unreadOnly 只看未读
     * @return 匹配邮件（最新在前）
     * @throws MessagingException 协议异常
     */
    private List<Message> sincePage(Folder folder, long since, int offset, int limit,
                                    boolean unreadOnly) throws MessagingException {
        int total = folder.getMessageCount();
        int need = offset + limit;
        List<Message> matched = new ArrayList<>(Math.min(need, 64));
        int end = total;
        while (end >= 1 && matched.size() < need) {
            int start = Math.max(1, end - SINCE_SCAN_CHUNK + 1);
            Message[] chunk = folder.getMessages(start, end);
            for (int i = chunk.length - 1; i >= 0; i--) {
                Message message = chunk[i];
                Date sent = message.getSentDate();
                if (sent == null || sent.getTime() < since) {
                    continue;
                }
                if (unreadOnly && message.isSet(Flags.Flag.SEEN)) {
                    continue;
                }
                matched.add(message);
                if (matched.size() >= need) {
                    break;
                }
            }
            end = start - 1;
        }
        int from = Math.min(offset, matched.size());
        int to = Math.min(from + limit, matched.size());
        return matched.subList(from, to);
    }

    /**
     * 未读分页：只返回未读邮件，按序号倒序。
     *
     * <p>用服务端 {@code SEARCH UNSEEN} 而不是「先取一页再过滤」，后者会让
     * 收件箱里未读很多但位置靠前时，第二页出现重复或漏信。</p>
     *
     * @param folder 已打开的文件夹
     * @param offset 跳过多少封未读
     * @param limit  取多少封
     * @return 未读邮件（最新在前）
     */
    private List<Message> unreadPage(Folder folder, int offset, int limit) {
        List<Message> unseen = descending(unseen(folder));
        if (offset >= unseen.size()) {
            return List.of();
        }
        return unseen.subList(offset, Math.min(unseen.size(), offset + limit));
    }

    /**
     * 未读优先首屏：未读在前按时间倒序，不足一页用最新已读补足。
     *
     * <p>这就是「进入收信箱即优先收信」：打开抽屉先看到新的通知，
     * 而不是被一堆已读订阅邮件顶到下面。</p>
     *
     * @param folder 已打开的文件夹
     * @param limit  取多少封
     * @return 邮件（未读在前）
     */
    private List<Message> unreadFirstPage(Folder folder, int limit) {
        List<Message> picked = new ArrayList<>(limit);
        Set<Integer> taken = new HashSet<>();
        for (Message message : descending(unseen(folder))) {
            if (picked.size() >= limit) {
                return picked;
            }
            picked.add(message);
            taken.add(numberOf(message));
        }
        try {
            for (Message message : latestPage(folder, 0, limit)) {
                if (picked.size() >= limit) {
                    break;
                }
                if (taken.add(numberOf(message))) {
                    picked.add(message);
                }
            }
        } catch (MessagingException e) {
            // 补足已读失败不影响已取到的未读列表
            return picked;
        }
        return picked;
    }

    /**
     * 过滤后分页：先按服务端标记与关键词过滤，再套用 offset / limit。
     *
     * <p>标星用服务端 {@code SEARCH FLAGGED} 先缩小集合；附件与关键词在视图层过滤，
     * 但分页在过滤之后执行，故不会出现「首屏全被已读挤占、筛选结果在第二页之外」的漏信。
     * 时间范围与既有 {@code since} 口径一致。排序：最新在前；{@code oldestFirst} 时整体翻转。</p>
     *
     * @param folder         已打开的文件夹
     * @param folderName     服务端文件夹名
     * @param offset         跳过多少封匹配邮件
     * @param limit          取多少封匹配邮件
     * @param unreadOnly     只看未读
     * @param readOnly       只看已读
     * @param flaggedOnly    只看已标星
     * @param attachmentOnly 只看带附件
     * @param keyword        主题 / 发件人模糊词（可空）
     * @param since          起始时间（毫秒，可空）
     * @param oldestFirst    最旧在前
     * @return 匹配邮件视图（按所选方向排序）
     * @throws MessagingException 协议异常
     * @throws IOException        读取正文异常
     */
    private List<MailboxMessage> filteredPage(Folder folder, String folderName, int offset, int limit,
                                              boolean unreadOnly, boolean readOnly, boolean flaggedOnly,
                                              boolean attachmentOnly, String keyword, Long since,
                                              boolean oldestFirst) throws MessagingException, IOException {
        List<Message> candidates;
        if (flaggedOnly) {
            candidates = descending(flagged(folder));
            if (oldestFirst) {
                java.util.Collections.reverse(candidates);
            }
        } else if (unreadOnly && since == null) {
            candidates = descending(unseen(folder));
            if (oldestFirst) {
                java.util.Collections.reverse(candidates);
            }
        } else if (oldestFirst) {
            // 升序分页：从最旧起遍历，matched 本身就是全局升序，offset 在升序集合上切
            candidates = new ArrayList<>(Arrays.asList(folder.getMessages()));
            candidates.sort((left, right) -> numberOf(left) - numberOf(right));
        } else if (unreadOnly) {
            candidates = descending(unseen(folder));
        } else {
            candidates = descending(Arrays.asList(folder.getMessages()));
        }
        List<MailboxMessage> matched = new ArrayList<>();
        for (Message message : candidates) {
            if (since != null) {
                Date sent = message.getSentDate();
                if (sent == null || sent.getTime() < since) {
                    continue;
                }
            }
            if (unreadOnly && message.isSet(Flags.Flag.SEEN)) {
                continue;
            }
            if (readOnly && !message.isSet(Flags.Flag.SEEN)) {
                continue;
            }
            MailboxMessage view = toView(message, folder, false);
            if (keyword != null && !matches(view, keyword)) {
                continue;
            }
            if (attachmentOnly && !Boolean.TRUE.equals(view.getHasAttachment())) {
                continue;
            }
            matched.add(view);
            if (matched.size() >= offset + limit) {
                break;
            }
        }
        int from = Math.min(offset, matched.size());
        int to = Math.min(from + limit, matched.size());
        return new ArrayList<>(matched.subList(from, to));
    }

    /**
     * 已标星邮件集合（服务端 SEARCH FLAGGED，不支持搜索时回退逐个读标记）。
     *
     * @param folder 已打开的文件夹
     * @return 已标星邮件
     */
    private List<Message> flagged(Folder folder) {
        try {
            Message[] found = folder.search(new FlagTerm(new Flags(Flags.Flag.FLAGGED), true));
            return Arrays.asList(found);
        } catch (MessagingException | RuntimeException e) {
            List<Message> fallback = new ArrayList<>();
            try {
                for (Message message : folder.getMessages()) {
                    if (message.isSet(Flags.Flag.FLAGGED)) {
                        fallback.add(message);
                    }
                }
            } catch (MessagingException ignored) {
                return List.of();
            }
            return fallback;
        }
    }

    /**
     * 未读邮件集合（服务端 SEARCH UNSEEN，不支持搜索时回退逐个读标记）。
     *
     * @param folder 已打开的文件夹
     * @return 未读邮件
     */
    private List<Message> unseen(Folder folder) {
        try {
            Message[] found = folder.search(new FlagTerm(new Flags(Flags.Flag.SEEN), false));
            return Arrays.asList(found);
        } catch (MessagingException | RuntimeException e) {
            List<Message> fallback = new ArrayList<>();
            try {
                for (Message message : folder.getMessages()) {
                    if (!message.isSet(Flags.Flag.SEEN)) {
                        fallback.add(message);
                    }
                }
            } catch (MessagingException ignored) {
                return List.of();
            }
            return fallback;
        }
    }

    /**
     * 按邮件序号倒序（最新在前）。
     *
     * @param messages 邮件
     * @return 倒序列表
     */
    private List<Message> descending(List<Message> messages) {
        List<Message> list = new ArrayList<>(messages);
        list.sort((left, right) -> numberOf(right) - numberOf(left));
        return list;
    }

    /**
     * 邮件序号（读取失败按 0 处理，仅用于排序与去重）。
     *
     * @param message 邮件
     * @return 序号
     */
    private int numberOf(Message message) {
        return message.getMessageNumber();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public MailboxMessage message(MailboxAccountView account, String secret, String folder, String messageId) throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null) {
            return null;
        }
        Store store = open(account, secret);
        Folder current = null;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return null;
            }
            current.open(Folder.READ_ONLY);
            Message msg = findMessage(current, id);
            return msg == null ? null : toView(msg, current, true);
        } finally {
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsMarkSeen() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsDelete() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean markSeen(MailboxAccountView account, String secret, String folder, String messageId, boolean seen)
            throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null) {
            return false;
        }
        Store store = open(account, secret);
        Folder current = null;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return false;
            }
            // 改标记必须读写模式：READ_ONLY 下 setFlag 会被服务端拒绝
            current.open(Folder.READ_WRITE);
            Message msg = findMessage(current, id);
            if (msg == null) {
                return false;
            }
            msg.setFlag(Flags.Flag.SEEN, seen);
            return true;
        } finally {
            // 标记靠 IMAP STORE 即时生效，这里不需要 expunge（避免误删别的 DELETED 邮件）
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean delete(MailboxAccountView account, String secret, String folder, String messageId) throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null) {
            return false;
        }
        Store store = open(account, secret);
        Folder current = null;
        boolean deleted = false;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return false;
            }
            current.open(Folder.READ_WRITE);
            Message msg = findMessage(current, id);
            if (msg == null) {
                return false;
            }
            msg.setFlag(Flags.Flag.DELETED, true);
            deleted = true;
        } finally {
            // 只有真的打了删除标记才 expunge；中途失败保持原样，避免误删相邻邮件
            closeExpunge(current, deleted);
            close(store);
        }
        return deleted;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsAttachments() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] attachment(MailboxAccountView account, String secret, String folder, String messageId, int index)
            throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null || index < 0) {
            return null;
        }
        Store store = open(account, secret);
        Folder current = null;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return null;
            }
            current.open(Folder.READ_ONLY);
            Message msg = findMessage(current, id);
            if (msg == null) {
                return null;
            }
            List<Part> parts = new ArrayList<>();
            collectAttachmentParts(msg, parts);
            if (index >= parts.size()) {
                return null;
            }
            // 附件不设业务上限（用户主动下载），只为 readBounded 的 max+1 预留余量
            return readBounded(parts.get(index), Integer.MAX_VALUE - 8);
        } finally {
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsMove() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean move(MailboxAccountView account, String secret, String folder, String messageId, String targetFolder)
            throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String target = StringUtils.trimToNull(targetFolder);
        String id = StringUtils.trimToNull(messageId);
        if (id == null || target == null) {
            return false;
        }
        if (target.equalsIgnoreCase(folderName)) {
            return true;
        }
        Store store = open(account, secret);
        Folder source = null;
        boolean moved = false;
        try {
            source = store.getFolder(folderName);
            if (source == null || !source.exists()) {
                return false;
            }
            Folder destination = store.getFolder(target);
            if (destination == null || !destination.exists()) {
                throw new MessagingException("目标文件夹不存在: " + target);
            }
            source.open(Folder.READ_WRITE);
            Message msg = findMessage(source, id);
            if (msg == null) {
                return false;
            }
            // 先复制、成功后再打删除标记：复制失败绝不能删原件，否则信就丢了
            source.copyMessages(new Message[]{msg}, destination);
            msg.setFlag(Flags.Flag.DELETED, true);
            moved = true;
        } finally {
            closeExpunge(source, moved);
            close(store);
        }
        return moved;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsFlag() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean setFlagged(MailboxAccountView account, String secret, String folder, String messageId, boolean flagged)
            throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null) {
            return false;
        }
        Store store = open(account, secret);
        Folder current = null;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return false;
            }
            // 改标记必须读写模式：READ_ONLY 下 setFlag 会被服务端拒绝
            current.open(Folder.READ_WRITE);
            Message msg = findMessage(current, id);
            if (msg == null) {
                return false;
            }
            msg.setFlag(Flags.Flag.FLAGGED, flagged);
            return true;
        } finally {
            // 标记即时生效，不 expunge（避免连带删掉别的已打删除标记的邮件）
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsRaw() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] raw(MailboxAccountView account, String secret, String folder, String messageId) throws Exception {
        String folderName = StringUtils.isBlank(folder) ? INBOX : folder.trim();
        String id = StringUtils.trimToNull(messageId);
        if (id == null) {
            return null;
        }
        Store store = open(account, secret);
        Folder current = null;
        try {
            current = store.getFolder(folderName);
            if (current == null || !current.exists()) {
                return null;
            }
            current.open(Folder.READ_ONLY);
            Message msg = findMessage(current, id);
            if (msg == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            msg.writeTo(out);
            return out.toByteArray();
        } finally {
            close(current);
            close(store);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supportsDraft() {
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean saveDraft(MailboxAccountView account, String secret, MailboxSendRequest request) throws Exception {
        if (request == null) {
            return false;
        }
        Store store = open(account, secret);
        try {
            Folder drafts = discover(store).get("DRAFT");
            if (drafts == null) {
                throw new MessagingException("该邮箱没有草稿箱文件夹");
            }
            MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
            message.setFrom(new InternetAddress(account.getUsername()));
            if (StringUtils.isNotBlank(request.getTo())) {
                message.setRecipients(Message.RecipientType.TO, request.getTo());
            }
            if (request.getCc() != null && !request.getCc().isEmpty()) {
                message.setRecipients(Message.RecipientType.CC,
                        InternetAddress.parse(String.join(",", request.getCc())));
            }
            String subject = request.getSubject() == null ? "" : request.getSubject();
            message.setSubject(subject, "UTF-8");
            boolean html = "html".equalsIgnoreCase(request.getContentType());
            String content = request.getContent() == null ? "" : request.getContent();
            message.setText(content, "UTF-8", html ? "html" : "plain");
            message.setSentDate(new Date());
            message.saveChanges();
            drafts.appendMessages(new Message[]{message});
            return true;
        } finally {
            close(store);
        }
    }

    /**
     * 按消息标识取邮件：UID 优先，其次按序号回退。
     *
     * @param folder    已打开的文件夹
     * @param messageId 消息标识
     * @return 邮件；不存在返回 {@code null}
     * @throws MessagingException 协议异常
     */
    private Message findMessage(Folder folder, String messageId) throws MessagingException {
        if (folder instanceof UIDFolder uidFolder) {
            try {
                Message byUid = uidFolder.getMessageByUID(Long.parseLong(messageId));
                if (byUid != null) {
                    return byUid;
                }
            } catch (NumberFormatException | MessagingException ignored) {
                // 序号形式的标识，走下面的回退
            }
        }
        try {
            int number = Integer.parseInt(messageId);
            if (number >= 1 && number <= folder.getMessageCount()) {
                return folder.getMessage(number);
            }
        } catch (NumberFormatException ignored) {
            // 无法解析的标识
        }
        return null;
    }

    /**
     * 发现可用文件夹（按角色去重）。
     *
     * @param store 已连接的 Store
     * @return 角色 → 文件夹
     * @throws MessagingException 协议异常
     */
    private Map<String, Folder> discover(Store store) throws MessagingException {
        Map<String, Folder> result = new LinkedHashMap<>();
        Folder inbox = store.getFolder(INBOX);
        if (inbox != null && inbox.exists()) {
            result.put("INBOX", inbox);
        }
        Folder defaultFolder = store.getDefaultFolder();
        Folder[] all = defaultFolder == null ? null : defaultFolder.list("*");
        if (all == null) {
            return result;
        }
        for (Folder folder : all) {
            String role = roleOf(folder.getFullName());
            if (role != null && !result.containsKey(role)) {
                result.put(role, folder);
            }
        }
        return result;
    }

    /**
     * 按服务端文件夹名判断角色。
     *
     * @param name 服务端文件夹名
     * @return 角色；无关文件夹返回 {@code null}
     */
    private String roleOf(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        String lower = name.toLowerCase();
        if (INBOX.equalsIgnoreCase(name)) {
            return "INBOX";
        }
        if (lower.contains("archive") || name.contains("归档")) {
            return "ARCHIVE";
        }
        if (lower.contains("sent") || name.contains("已发送")) {
            return "SENT";
        }
        if (lower.contains("draft") || name.contains("草稿")) {
            return "DRAFT";
        }
        if (lower.contains("junk") || lower.contains("spam") || name.contains("垃圾")) {
            return "JUNK";
        }
        if (lower.contains("trash") || lower.contains("deleted") || name.contains("已删除")) {
            return "TRASH";
        }
        return null;
    }

    /**
     * 打开 Store。
     *
     * @param account 账号
     * @param secret  明文凭据
     * @return 已连接的 Store（调用方负责关闭）
     * @throws MessagingException 连接失败
     */
    private Store open(MailboxAccountView account, String secret) throws MessagingException {
        return openStore(account, secret);
    }

    /**
     * 建立 IMAP / IMAPS 连接。
     *
     * <p>收信与「账号凭据校验」共用同一套主机 / 端口 / 加密推导，
     * 避免两处口径漂移（校验通过但打不开收件箱，或反之）。</p>
     *
     * @param account 账号
     * @param secret  明文凭据
     * @return 已连接的 Store（调用方负责关闭）
     * @throws MessagingException 连接失败
     */
    static Store openStore(MailboxAccountView account, String secret) throws MessagingException {
        String host = imapHost(account);
        boolean ssl = ssl(account);
        String protocol = ssl ? "imaps" : "imap";
        int port = imapPort(account);
        String prefix = "mail." + protocol + ".";

        Properties props = new Properties();
        props.setProperty(prefix + "host", host);
        props.setProperty(prefix + "port", String.valueOf(port));
        props.setProperty(prefix + "connectiontimeout", String.valueOf(CONNECT_TIMEOUT));
        props.setProperty(prefix + "timeout", String.valueOf(READ_TIMEOUT));
        props.setProperty(prefix + "writetimeout", String.valueOf(READ_TIMEOUT));
        if (ssl) {
            props.setProperty(prefix + "ssl.enable", "true");
        }
        props.setProperty("mail.imap.partialfetch", "false");
        // 列信 / 看详情都要读正文，默认的 BODY[] 会让服务端把邮件标成 \Seen：
        // 一次「打开收信箱」就会把整页未读清零，未读角标、未读优先、未读过滤全部失真。
        // BODY.PEEK 只取内容不改标记，改标记统一由 markSeen 显式执行。
        props.setProperty(prefix + "peek", "true");

        Session session = Session.getInstance(props);
        Store store = session.getStore(protocol);
        store.connect(host, port, account.getUsername(), secret == null ? "" : secret);
        sendImapId(store);
        return store;
    }

    /**
     * 部分邮件服务商（如 163 Coremail）要求登录后先发 IMAP {@code ID} 命令
     * （RFC 2971），否则后续 SELECT 会报 {@code Unsafe Login} 被拒。
     * 登录成功后补发一次，失败仅记 debug，不影响已建立的连接。
     *
     * @param store 已连接的 IMAP / IMAPS Store
     */
    private static void sendImapId(Store store) {
        if (!(store instanceof IMAPStore)) {
            return;
        }
        Map<String, String> client = new HashMap<>();
        client.put(IMAPStore.ID_NAME, "chua-mail");
        client.put(IMAPStore.ID_VERSION, "4.0");
        try {
            ((IMAPStore) store).id(client);
        } catch (MessagingException e) {
            log.debug("IMAP ID 命令未发送（服务器可能不支持 ID 扩展）: {}", e.getMessage());
        }
    }

    /**
     * 把邮件转成视图。
     *
     * @param msg         邮件
     * @param folder      所在文件夹（已打开）
     * @param withContent 是否读取正文
     * @return 视图
     * @throws MessagingException 协议异常
     * @throws IOException        读取正文异常
     */
    private MailboxMessage toView(Message msg, Folder folder, boolean withContent)
            throws MessagingException, IOException {
        MailboxMessage view = new MailboxMessage();
        view.setId(idOf(msg, folder));
        view.setFolder(folder.getFullName());
        view.setSubject(msg.getSubject());
        view.setFrom(addresses(msg.getFrom()));
        view.setTo(addresses(msg.getRecipients(Message.RecipientType.TO)));
        view.setCc(addresses(msg.getRecipients(Message.RecipientType.CC)));
        Date sent = msg.getSentDate();
        if (sent == null) {
            sent = msg.getReceivedDate();
        }
        view.setSentAt(sent == null ? null : sent.getTime());
        view.setUnread(!msg.isSet(Flags.Flag.SEEN));
        view.setFlagged(msg.isSet(Flags.Flag.FLAGGED));
        view.setMessageSize(msg.getSize());
        view.setMessageId(headerId(msg, "Message-ID"));
        String parentId = headerId(msg, "In-Reply-To");
        view.setThreadKey(parentId != null ? parentId : view.getMessageId());
        Address[] replyTo = msg.getReplyTo();
        if (replyTo != null && replyTo.length > 0) {
            view.setReplyTo(addresses(replyTo));
        }

        Body body = new Body();
        readBody(msg, body, withContent);
        String rich = body.html != null ? body.html : body.text;
        view.setContentType(body.html != null ? "html" : "text");
        view.setPreview(summary(rich));
        view.setContent(withContent ? rich : null);
        view.setAttachments(body.attachments);
        view.setHasAttachment(!body.attachments.isEmpty());
        view.setInlineImages(body.inlineImages.isEmpty() ? null : body.inlineImages);
        return view;
    }

    /**
     * 消息标识：IMAP 用 UID（跨连接稳定），不支持时回退序号。
     *
     * @param msg    邮件
     * @param folder 文件夹
     * @return 标识
     * @throws MessagingException 协议异常
     */
    private String idOf(Message msg, Folder folder) throws MessagingException {
        if (folder instanceof UIDFolder uidFolder) {
            long uid = uidFolder.getUID(msg);
            if (uid > 0) {
                return String.valueOf(uid);
            }
        }
        return String.valueOf(msg.getMessageNumber());
    }

    /**
     * 递归解析正文、附件元数据与内嵌图。
     *
     * <p>内嵌图只在取详情（{@code collectInline=true}）时转成 data URI：列表一页
     * 20 封，每封都解一遍图会把响应体与耗时一起放大；列表只登记附件名。</p>
     *
     * @param part          邮件部件
     * @param body          采集结果
     * @param collectInline 是否把内嵌图转成 data URI
     * @throws MessagingException 协议异常
     * @throws IOException        读取异常
     */
    private void readBody(Part part, Body body, boolean collectInline) throws MessagingException, IOException {
        // 正文内嵌图（Content-ID + image/*）不列进附件，改为随正文带回
        if (isInlineImage(part)) {
            if (collectInline) {
                collectInlineImage(part, body);
            }
            return;
        }
        if (isAttachmentPart(part)) {
            body.attachments.add(attachmentOf(part, fileNameOf(part), body.attachments.size()));
        }
        if (part.isMimeType("text/html")) {
            if (body.html == null) {
                body.html = String.valueOf(part.getContent());
            }
            return;
        }
        if (part.isMimeType("text/plain")) {
            if (body.text == null) {
                body.text = String.valueOf(part.getContent());
            }
            return;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart child = multipart.getBodyPart(i);
                readBody(child, body, collectInline);
            }
            return;
        }
        if (part.isMimeType("message/rfc822")) {
            Object nested = part.getContent();
            if (nested instanceof Part nestedPart) {
                readBody(nestedPart, body, collectInline);
            }
        }
    }

    /**
     * 收集附件部件（与 {@link #readBody} 同一判定与同一遍历顺序）。
     *
     * <p>下载按 {@code index} 定位，因此两处必须共用 {@link #isAttachmentPart} /
     * {@link #isInlineImage}，任何一处单独改判定都会让序号错位、下错附件。</p>
     *
     * @param part 邮件部件
     * @param out  收集结果
     * @throws MessagingException 协议异常
     * @throws IOException        读取异常
     */
    private void collectAttachmentParts(Part part, List<Part> out) throws MessagingException, IOException {
        if (isInlineImage(part)) {
            return;
        }
        if (isAttachmentPart(part)) {
            out.add(part);
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                collectAttachmentParts(multipart.getBodyPart(i), out);
            }
            return;
        }
        if (part.isMimeType("message/rfc822")) {
            Object nested = part.getContent();
            if (nested instanceof Part nestedPart) {
                collectAttachmentParts(nestedPart, out);
            }
        }
    }

    /**
     * 是否正文内嵌图：带 {@code Content-ID} 且是图片。
     *
     * @param part 邮件部件
     * @return 内嵌图返回 {@code true}
     * @throws MessagingException 协议异常
     */
    private boolean isInlineImage(Part part) throws MessagingException {
        return contentId(part) != null && part.isMimeType("image/*");
    }

    /**
     * 是否附件：有文件名且不是容器部件。
     *
     * @param part 邮件部件
     * @return 附件返回 {@code true}
     * @throws MessagingException 协议异常
     */
    private boolean isAttachmentPart(Part part) throws MessagingException {
        return !part.isMimeType("multipart/*") && fileNameOf(part) != null;
    }

    /**
     * 取 {@code Content-ID}（去掉尖括号）。
     *
     * @param part 邮件部件
     * @return 去掉尖括号的 Content-ID；没有返回 {@code null}
     * @throws MessagingException 协议异常
     */
    private String contentId(Part part) throws MessagingException {
        String[] values = part.getHeader("Content-ID");
        if (values == null || values.length == 0 || values[0] == null) {
            return null;
        }
        return StringUtils.trimToNull(values[0].replace("<", "").replace(">", ""));
    }

    /**
     * 取消息头里的第一个消息标识（去尖括号，多段只取第一段）。
     *
     * <p>{@code References} 是多行折叠头，按空白切开只取第一段即可拿到会话根；
     * {@code In-Reply-To} 理论上只有一段，同样按该规则处理。</p>
     *
     * @param msg  邮件
     * @param name 头名（{@code Message-ID} / {@code In-Reply-To}）
     * @return 消息标识；缺失返回 {@code null}
     * @throws MessagingException 协议异常
     */
    private String headerId(Message msg, String name) throws MessagingException {
        String[] values = msg.getHeader(name);
        if (values == null || values.length == 0) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isBlank(value)) {
                continue;
            }
            String first = value.trim().split("\\s+")[0].replace("<", "").replace(">", "");
            if (StringUtils.isNotBlank(first)) {
                return first;
            }
        }
        return null;
    }

    /**
     * 取附件文件名（解 RFC 2047 编码，解不开就原样返回）。
     *
     * @param part 邮件部件
     * @return 文件名；没有返回 {@code null}
     * @throws MessagingException 协议异常
     */
    private String fileNameOf(Part part) throws MessagingException {
        String raw = StringUtils.trimToNull(part.getFileName());
        if (raw == null) {
            return null;
        }
        try {
            return MimeUtility.decodeText(raw);
        } catch (Exception e) {
            return raw;
        }
    }

    /**
     * 组装附件元数据。
     *
     * @param part     邮件部件
     * @param fileName 已解码的文件名
     * @param index    下载序号
     * @return 附件元数据
     * @throws MessagingException 协议异常
     */
    private MailboxAttachment attachmentOf(Part part, String fileName, int index) throws MessagingException {
        MailboxAttachment attachment = new MailboxAttachment();
        attachment.setIndex(index);
        attachment.setName(fileName);
        attachment.setContentType(contentType(part));
        attachment.setSize(part.getSize());
        return attachment;
    }

    /**
     * 取 MIME 类型（去掉 {@code ; charset=...} 参数）。
     *
     * @param part 邮件部件
     * @return MIME 类型；未知时回落 {@code application/octet-stream}
     * @throws MessagingException 协议异常
     */
    private String contentType(Part part) throws MessagingException {
        String type = part.getContentType();
        if (StringUtils.isBlank(type)) {
            return "application/octet-stream";
        }
        int semicolon = type.indexOf(';');
        String base = semicolon > 0 ? type.substring(0, semicolon) : type;
        return base.trim().toLowerCase();
    }

    /**
     * 把内嵌图转成 data URI 放进采集结果。
     *
     * <p>体积超限、张数超限或读取失败都只跳过这一张：正文里保留原 {@code cid:}
     * 引用，表现为裂图，不影响其它内容阅读。</p>
     *
     * @param part 邮件部件
     * @param body 采集结果
     * @throws MessagingException 协议异常
     * @throws IOException        读取异常
     */
    private void collectInlineImage(Part part, Body body) throws MessagingException, IOException {
        if (body.inlineImages.size() >= MAX_INLINE_IMAGES) {
            return;
        }
        String cid = contentId(part);
        if (cid == null || body.inlineImages.containsKey(cid)) {
            return;
        }
        byte[] data;
        try {
            data = readBounded(part, MAX_INLINE_IMAGE_BYTES);
        } catch (Exception e) {
            log.debug("[mailbox] 内嵌图读取失败: cid={}, error={}", cid, e.getMessage());
            return;
        }
        if (data == null || data.length == 0 || body.inlineBytes + data.length > MAX_INLINE_TOTAL_BYTES) {
            return;
        }
        body.inlineBytes += data.length;
        body.inlineImages.put(cid,
                "data:" + contentType(part) + ";base64," + Base64.getEncoder().encodeToString(data));
    }

    /**
     * 读取部件内容，超过上限直接返回 {@code null}（先看声明大小，再按上限截断读取）。
     *
     * @param part 邮件部件
     * @param max  允许的最大字节数
     * @return 内容；超限返回 {@code null}
     * @throws MessagingException 协议异常
     * @throws IOException        读取异常
     */
    private byte[] readBounded(Part part, int max) throws MessagingException, IOException {
        int declared = part.getSize();
        if (declared > max) {
            return null;
        }
        try (InputStream in = part.getInputStream()) {
            byte[] data = in.readNBytes(max + 1);
            return data.length > max ? null : data;
        }
    }

    /**
     * 地址数组转文本。
     *
     * @param addresses 地址数组
     * @return 逗号分隔文本
     */
    private String addresses(Address[] addresses) {
        if (addresses == null || addresses.length == 0) {
            return "";
        }
        List<String> values = new ArrayList<>(addresses.length);
        for (Address address : addresses) {
            if (address instanceof InternetAddress internet) {
                String personal = internet.getPersonal();
                values.add(StringUtils.isBlank(personal)
                        ? internet.getAddress()
                        : personal + " <" + internet.getAddress() + ">");
            } else if (address != null) {
                values.add(address.toString());
            }
        }
        return String.join(", ", values);
    }

    /**
     * 生成纯文本摘要（去标签、压空白、截断）。
     *
     * @param value 正文
     * @return 摘要
     */
    private String summary(String value) {
        if (StringUtils.isBlank(value)) {
            return "";
        }
        String text = TAG.matcher(value).replaceAll(" ");
        text = text.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
        text = BLANK.matcher(text).replaceAll(" ").trim();
        return text.length() > PREVIEW_LENGTH ? text.substring(0, PREVIEW_LENGTH) + "…" : text;
    }

    /**
     * 关键字匹配（主题 / 发件人 / 收件人 / 摘要）。
     *
     * @param view    消息视图
     * @param keyword 关键字（小写）
     * @return 匹配返回 {@code true}
     */
    private boolean matches(MailboxMessage view, String keyword) {
        String lower = keyword.toLowerCase();
        return contains(view.getSubject(), lower)
                || contains(view.getFrom(), lower)
                || contains(view.getTo(), lower)
                || contains(view.getPreview(), lower);
    }

    /**
     * 忽略大小写包含。
     *
     * @param value 文本
     * @param lower 小写关键字
     * @return 包含返回 {@code true}
     */
    private boolean contains(String value, String lower) {
        return value != null && value.toLowerCase().contains(lower);
    }

    /**
     * 取信条数上限保护。
     *
     * @param limit 请求条数
     * @return 1..{@value #MAX_LIMIT} 之间的条数
     */
    private int clampLimit(Integer limit) {
        if (limit == null || limit < 1) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    /**
     * IMAP 主机（收信、凭据校验与连通性探测同一口径）。
     *
     * @param account 账号
     * @return 主机；无法解析返回 {@code null}
     */
    public static String imapHost(MailboxAccountView account) {
        String explicit = configString(account, "imapHost");
        if (explicit != null) {
            return explicit;
        }
        String endpoint = StringUtils.trimToNull(account.getEndpoint());
        if (endpoint == null) {
            return null;
        }
        String host = endpoint.replaceFirst("^[a-zA-Z]+://", "").split("/")[0].split(":")[0].toLowerCase();
        if (host.startsWith("smtp.") || host.startsWith("pop.") || host.startsWith("pop3.")
                || host.startsWith("mail.")) {
            return "imap." + host.substring(host.indexOf('.') + 1);
        }
        // IP / localhost / 单段主机名：不能再拼 imap. 前缀（会变成 imap.127.0.0.1 这类必然失败的名字），
        // 直接按原样使用——内网邮件服务器与本地测试都走这条路径。
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.equals("localhost") || !host.contains(".")) {
            return host;
        }
        return "imap." + host;
    }

    /**
     * IMAP 端口（收信、凭据校验与连通性探测同一口径）。
     *
     * @param account 账号
     * @return 端口
     */
    public static int imapPort(MailboxAccountView account) {
        Object explicit = account.getConfig() == null ? null : account.getConfig().get("imapPort");
        if (explicit != null) {
            try {
                int port = Integer.parseInt(String.valueOf(explicit).trim());
                if (port >= PORT_MIN && port <= PORT_MAX) {
                    return port;
                }
            } catch (NumberFormatException ignored) {
                // 落到默认端口
            }
        }
        return ssl(account) ? IMAPS_PORT : IMAP_PORT;
    }

    /**
     * 是否使用 SSL（包内共享）。
     *
     * @param account 账号
     * @return SSL 返回 {@code true}（未配置时默认 true）
     */
    static boolean ssl(MailboxAccountView account) {
        Object ssl = account.getConfig() == null ? null : account.getConfig().get("ssl");
        return ssl == null || Boolean.parseBoolean(String.valueOf(ssl));
    }

    /**
     * 读取配置字符串（包内共享）。
     *
     * @param account 账号
     * @param key     配置键
     * @return 非空字符串；不存在返回 {@code null}
     */
    static String configString(MailboxAccountView account, String key) {
        Object value = account.getConfig() == null ? null : account.getConfig().get(key);
        return value == null ? null : StringUtils.trimToNull(String.valueOf(value));
    }

    /**
     * 关闭文件夹（忽略异常）。
     *
     * @param folder 文件夹
     */
    private void close(Folder folder) {
        if (folder == null || !folder.isOpen()) {
            return;
        }
        try {
            folder.close(false);
        } catch (MessagingException ignored) {
            // 关闭失败不影响结果
        }
    }

    /**
     * 关闭文件夹，按需提交删除标记（忽略异常）。
     *
     * @param folder  文件夹
     * @param expunge {@code true} 时提交删除（真正从服务端移除）
     */
    private void closeExpunge(Folder folder, boolean expunge) {
        if (folder == null || !folder.isOpen()) {
            return;
        }
        try {
            folder.close(expunge);
        } catch (MessagingException ignored) {
            // 关闭失败不影响结果
        }
    }

    /**
     * 关闭连接（忽略异常）。
     *
     * @param store 连接
     */
    private void close(Store store) {
        if (store == null || !store.isConnected()) {
            return;
        }
        try {
            store.close();
        } catch (MessagingException ignored) {
            // 关闭失败不影响结果
        }
    }

    /**
     * 正文采集载体。
     */
    private static final class Body {

        /**
         * 纯文本正文
         */
        private String text;

        /**
         * HTML 正文
         */
        private String html;

        /**
         * 附件元数据（按遍历顺序，下标即下载序号）
         */
        private final List<MailboxAttachment> attachments = new ArrayList<>();

        /**
         * 正文内嵌图：Content-ID → data URI
         */
        private final Map<String, String> inlineImages = new LinkedHashMap<>();

        /**
         * 已收集的内嵌图字节数（用于总量上限）
         */
        private long inlineBytes;
    }
}
