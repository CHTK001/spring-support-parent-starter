package com.chua.starter.email.support.mail.tracking;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文本文件版的阅读回执存储。
 *
 * <p>所有文本字段按 Base64 存放，避免主题 / 收件人里的制表符与换行破坏行结构；
 * 每次写入整体重写（先写临时文件再原子替换），条数受 {@code maxRecords} 限制、
 * 超出淘汰最旧的。选它是因为阅读回执是辅助信号，不值得为它引入一张表与迁移。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public class FileMailTrackingStore implements MailTrackingStore {

    /** 行内分隔符 */
    private static final String SEP = "\t";

    /** 记录文件 */
    private final Path file;

    /** 保留上限 */
    private final int maxRecords;

    /** 内存视图（保持写入顺序，便于淘汰最旧） */
    private final Map<String, MailTrackingRecord> records = new LinkedHashMap<>();

    /** 并发保护 */
    private final Object lock = new Object();

    /** 是否已从文件装载 */
    private boolean loaded;

    /**
     * 构造文件存储。
     *
     * @param dir        存放目录（不存在会创建）
     * @param maxRecords 记录上限
     */
    public FileMailTrackingStore(Path dir, int maxRecords) {
        this.file = dir.resolve("mail-tracking.tsv");
        this.maxRecords = Math.max(50, maxRecords);
    }

    @Override
    public void save(MailTrackingRecord record) {
        if (record == null || record.id() == null) {
            return;
        }
        synchronized (lock) {
            ensureLoaded();
            records.put(record.id(), record);
            while (records.size() > maxRecords) {
                var iterator = records.keySet().iterator();
                if (!iterator.hasNext()) {
                    break;
                }
                iterator.next();
                iterator.remove();
            }
            flush();
        }
    }

    @Override
    public MailTrackingRecord find(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        synchronized (lock) {
            ensureLoaded();
            return records.get(id);
        }
    }

    @Override
    public List<MailTrackingRecord> list(String accountId, int limit) {
        int max = limit <= 0 ? 50 : limit;
        synchronized (lock) {
            ensureLoaded();
            List<MailTrackingRecord> result = new ArrayList<>();
            for (MailTrackingRecord record : records.values()) {
                if (accountId != null && !accountId.isBlank() && !accountId.equals(record.accountId())) {
                    continue;
                }
                result.add(record);
            }
            result.sort((left, right) -> Long.compare(right.sentAt(), left.sentAt()));
            return result.size() > max ? new ArrayList<>(result.subList(0, max)) : result;
        }
    }

    /**
     * 首次访问时从文件装载（文件不存在视为空）。
     */
    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                MailTrackingRecord record = parse(line);
                if (record != null) {
                    records.put(record.id(), record);
                }
            }
        } catch (IOException e) {
            // 回执文件损坏不应影响发信：丢掉内容重新开始，并在日志里留痕
            records.clear();
            System.err.println("[mail-tracking] 读取追踪文件失败，按空记录处理: " + e.getMessage());
        }
    }

    /**
     * 整表落盘（临时文件 + 原子替换）。
     */
    private void flush() {
        try {
            Path parent = file.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            List<String> lines = new ArrayList<>(records.size());
            for (MailTrackingRecord record : records.values()) {
                lines.add(format(record));
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("写入阅读回执失败", e);
        }
    }

    /**
     * 记录 → 一行文本。
     *
     * @param record 记录
     * @return 行文本
     */
    private String format(MailTrackingRecord record) {
        return String.join(SEP,
                encode(record.id()),
                encode(record.accountId()),
                encode(record.accountName()),
                encode(record.to()),
                encode(record.subject()),
                String.valueOf(record.sentAt()),
                String.valueOf(record.openCount()),
                record.firstOpenAt() == null ? "" : String.valueOf(record.firstOpenAt()),
                record.lastOpenAt() == null ? "" : String.valueOf(record.lastOpenAt()),
                encode(record.lastIp()),
                encode(record.lastUserAgent()));
    }

    /**
     * 一行文本 → 记录（字段数不足视为损坏行，直接跳过）。
     *
     * @param line 行文本
     * @return 记录；损坏返回 {@code null}
     */
    private MailTrackingRecord parse(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        String[] parts = line.split(SEP, -1);
        if (parts.length < 11) {
            return null;
        }
        try {
            return new MailTrackingRecord(
                    decode(parts[0]),
                    decode(parts[1]),
                    decode(parts[2]),
                    decode(parts[3]),
                    decode(parts[4]),
                    Long.parseLong(parts[5]),
                    Integer.parseInt(parts[6]),
                    parts[7].isEmpty() ? null : Long.parseLong(parts[7]),
                    parts[8].isEmpty() ? null : Long.parseLong(parts[8]),
                    decode(parts[9]),
                    decode(parts[10]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * UTF-8 文本 → Base64（空值写空串）。
     *
     * @param value 文本
     * @return Base64
     */
    private String encode(String value) {
        return value == null || value.isEmpty()
                ? ""
                : Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Base64 → UTF-8 文本（空串视为 {@code null}）。
     *
     * @param value Base64
     * @return 文本
     */
    private String decode(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
