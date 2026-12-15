package com.chua.starter.logger.arthas;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Arthas telnet 受限诊断客户端。
 * <p>
 * 每个诊断开一条短连接，按真 telnet 协议交互（字节核/嗅探实证）：
 * 先按官方口径应答 IAC 协商（ECHO/BINARY 接受、WINDOWSIZE 主动发尺寸，其余拒绝；
 * 全拒绝会卡在协商阶段见不到提示符），等行首 {@code [arthas@} 提示符出现后
 * 再发 {@code trace … | plaintext}，按采样行数/提示符回归收口，
 * 然后发 Ctrl-C 中断并关闭。只拼 trace，类名/方法名双重校验，不接受通配符、
 * 表达式或原始命令——与 server 侧 {@code ArthasMethodDiagnosticProvider}
 * 同口径（1~5 次、1~15 秒、48KiB 输出）。标记行由本客户端在采样结束后本地写入
 * （{@code LOGGER_ARTHAS_* COMPLETED}），与 server 侧 Python 探针的标记口径一致，
 * 供上层区分“正常结束”与“超时中断”。
 * </p>
 * <p>不直接用 {@code BufferedReader.readLine()} 读：真实 Arthas 首帧是
 * {@code FF FB 01}（IAC WILL ECHO）等二进制协商字节，不应答就永远等不到提示符，
 * 且 {@code BufferedReader} 会把控制字节连同文本一起堵在缓冲里直到超时。
 * 本类改为字节级状态机：逐字节识别 IAC 三字节序列并应答，其余字节进文本缓冲。
 * 纯文本桩（无协商字节）走同一状态机，行为不变。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public final class ArthasTelnetClient {

    private static final Pattern CLASS_PATTERN =
            Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+");
    private static final Pattern METHOD_PATTERN =
            Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");

    /** telnet 协商字节：IAC=255，WILL=251，WONT=252，DO=253，DONT=254 */
    private static final int IAC = 255;
    private static final int WILL = 251;
    private static final int WONT = 252;
    private static final int DO = 253;
    private static final int DONT = 254;

    private final LoggerArthasProperties properties;

    public ArthasTelnetClient(LoggerArthasProperties properties) {
        this.properties = properties;
    }

    /**
     * 执行一次受限方法诊断（trace 命令）。
     *
     * @param className 精确类全名（不支持通配符）
     * @param methodName 精确方法名
     * @param maxSamples 采样次数（1~5）
     * @param timeoutSeconds 采样期限（秒，1~15）
     * @param telnetPort Arthas telnet 端口
     * @return 原始输出与正常结束标记（parse 由上层完成）
     */
    public TelnetResult trace(String className, String methodName, int maxSamples,
                              int timeoutSeconds, int telnetPort) {
        validate(className, methodName, maxSamples, timeoutSeconds, telnetPort);
        String marker = "LOGGER_ARTHAS_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        // 与官方批处理同口径：命令后固定 "| plaintext" 关闭表格渲染，直接拿纯文本行解析
        // 官方 TelnetConsole.batchModeRun 字节码实证：cmd + " | plaintext\n"
        String command = "trace -n " + maxSamples + " " + className + " " + methodName + " | plaintext";
        int readBudgetMs = (int) Math.max(1000L, Math.min(properties.getTimeoutMs(),
                (timeoutSeconds + 5L) * 1000L));
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(readBudgetMs);
        boolean completed = false;
        StringBuilder output = new StringBuilder();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(properties.getHost(), telnetPort),
                    (int) Math.min(5000L, Math.max(1000L, properties.getTimeoutMs())));
            socket.setSoTimeout((int) Math.min(5000L, Math.max(1000L, properties.getTimeoutMs())));
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            TelnetReader reader = new TelnetReader(in, out);

            // 1) 先主动发初始协商（BINARY 双向 + NAWS 200x50），再被动应答并等提示符。
            //    实测：Arthas 服务端在客户端主动协商前只回 WILL ECHO 就停住、不发横幅；
            //    官方 commons-net 正是在 connect 后主动发这三组字节。
            reader.sendInitialNegotiation();
            reader.pumpUntilPrompt(deadline);
            out.write((command + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();

            // 2) 读采样：累计数据行，达标或提示符回归即完成
            int sampleLines = 0;
            StringBuilder pending = new StringBuilder();
            while (System.nanoTime() < deadline) {
                String text;
                try {
                    text = reader.readTextChunk();
                } catch (java.net.SocketTimeoutException softTimeout) {
                    // socket 5 秒超时只是"本轮没新字节"，不是失败：Arthas 增强+首采样可能慢于 5 秒，
                    // 继续按总 deadline（采样期限+5 秒）等提示符/采样行，超时才算中断。
                    continue;
                }
                if (text == null) {
                    break;
                }
                pending.append(text);
                int nl;
                while ((nl = indexOfNewline(pending)) >= 0) {
                    String line = pending.substring(0, nl);
                    pending.delete(0, nl + 1);
                    String trimmed = line.trim();
                    // 真实 Arthas trace 每采样块先输出 ts= 树头，随后是 ---/+--- 树节点行，
                    // 树节点本身不带 ts=/cost=，且 maxSamples 按“采样块数”计，不按节点行数计。
                    // 因此只在树头到达时计数，树节点和树头都进原始输出；命令回显/Affect 行不计数。
                    boolean sampleHeader = trimmed.startsWith("ts=") || trimmed.contains(";ts=");
                    boolean treeNode = isTraceTreeNode(trimmed);
                    // 真实 trace | plaintext 只输出树节点行（无 ts= 树头）：以根节点行作为采样块边界计数
                    boolean rootNode = trimmed.startsWith("`---[");
                    boolean legacyField = trimmed.contains("cost=") && !trimmed.contains("thread_name=");
                    if (sampleHeader || treeNode || legacyField) {
                        if (output.length() < properties.getMaxOutputChars()) {
                            output.append(line).append('\n');
                        }
                        // 达标只记账，不立刻截断当前采样块：后续树节点属于同一采样，必须读到提示符回归。
                        if (sampleHeader || rootNode) {
                            sampleLines++;
                        }
                    }
                }
                // 达标后只等提示符回归收口当前块；未达标但已有采样时提示符回归也算命令正常结束
                // （例如目标方法只命中不足 maxSamples 次，Arthas 仍会回提示符）。
                if (sampleLines > 0 && findPromptAtLineStart(pending) >= 0) {
                    completed = true;
                    break;
                }
            }
            try {
                out.write(3);
                out.flush();
            } catch (Exception ignored) {
                // 中断发送失败不影响已采集输出的返回
            }
            output.append(marker).append(completed ? " COMPLETED\n" : " INTERRUPTED\n");
            log.info("[Arthas] 本进程 telnet 诊断结束 class={} method={} completed={} samples={} chars={}",
                    className, methodName, completed, sampleLines, output.length());
            return new TelnetResult(completed, output.toString(), marker);
        } catch (Exception e) {
            log.warn("[Arthas] 本进程 telnet 诊断失败 class={} method={} port={}: {}",
                    className, methodName, telnetPort, e.getMessage());
            return new TelnetResult(false, output.toString(), marker);
        }
    }

    /**
     * 官方提示符定位（{@code TelnetConsole.findPromptAtLineStart} 同口径）：
     * {@code [arthas@} 出现在文本起始或紧跟换行后才算提示符回归，
     * 中间文本里的同形子串不算。
     *
     * @param text 累计文本
     * @return 提示符起始下标，未出现返回 -1
     */
    static int findPromptAtLineStart(CharSequence text) {
        int from = 0;
        while (true) {
            int idx = indexOf(text, "[arthas@", from);
            if (idx < 0) {
                return -1;
            }
            if (idx == 0 || text.charAt(idx - 1) == '\n') {
                return idx;
            }
            from = idx + 1;
        }
    }

    private static int indexOf(CharSequence text, String needle, int from) {
        outer:
        for (int i = Math.max(0, from); i + needle.length() <= text.length(); i++) {
            for (int j = 0; j < needle.length(); j++) {
                if (text.charAt(i + j) != needle.charAt(j)) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    /**
     * 是否是 Arthas trace 命令的树节点行。
     * <p>真实格式（TraceView 字节码实证）：根节点 {@code `---[Xms] FQCN:method() #行号}，
     * 普通子节点 {@code +---[Xms] ...}，竖线延续 {@code |---[Xms] ...}；
     * 异常节点为 {@code throw:exception #行号}。命令回显不以这三类前缀开头，不算。</p>
     *
     * @param trimmed 已 trim 的单行
     * @return 是否为树节点行
     */
    static boolean isTraceTreeNode(String trimmed) {
        return trimmed.startsWith("`---[") || trimmed.startsWith("+---[") || trimmed.startsWith("|---[")
                || trimmed.contains("---[") && trimmed.indexOf('[') > 0
                || trimmed.startsWith("throw:");
    }

    private static int indexOfNewline(CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                return i;
            }
        }
        return -1;
    }

    /**
     * telnet 字节级读取器：逐字节识别 IAC 协商并应答，文本字节进缓冲。
     * <p>状态机三态：普通、见 IAC（等命令字节）、见 IAC+命令（等选项字节）。
     * 应答口径与官方 TelnetConsole 一致（commons-net SimpleOptionHandler(0,true,true,true,true)
     * + WindowSizeOptionHandler(width,height,true,false,false) 实证）：
     * 服务器 WILL ECHO/BINARY 等我们同意的选项回 DO 接受；
     * 服务器 DO WINDOWSIZE 回 WILL 并随即发窗口尺寸子协商；
     * 其余选项拒绝（WILL→DONT、DO→WONT）。全拒绝会让 Arthas 服务端直接停在
     * 协商阶段、不给提示符（实测：回 DONT 后只回协商字节、再无文本）。</p>
     */
    static final class TelnetReader {
        private static final int S_TEXT = 0;
        private static final int S_IAC = 1;
        private static final int S_OPTION = 2;
        private static final int S_SUB = 3;
        private static final int S_SUB_IAC = 4;

        private final InputStream in;
        private final OutputStream out;
        private final ByteArrayOutputStream textBuffer = new ByteArrayOutputStream();
        private int state = S_TEXT;
        private int pendingCommand = -1;

        TelnetReader(InputStream in, OutputStream out) {
            this.in = in;
            this.out = out;
        }

        /**
         * 读一块文本（协商字节已应答并剥离）；流结束返回 null。
         * <p>批量读：一次 {@code read} 多字节喂状态机，攒到出现换行或提示符才返回。
         * 逐字节返回会把 Arthas 的多字节 chunk 拆成单字符，提示符判定永远拼不齐
         * （实测：协商应答后仍读超时）。</p>
         */
        String readTextChunk() throws Exception {
            byte[] chunk = new byte[8192];
            int n = in.read(chunk);
            if (n < 0) {
                if (textBuffer.size() == 0) {
                    return null;
                }
            } else {
                for (int i = 0; i < n; i++) {
                    feed(chunk[i] & 0xFF);
                }
            }
            if (textBuffer.size() == 0) {
                // 整块都是协商字节：继续读下一块直到攒到文本或流结束
                return readTextChunk();
            }
            String text = textBuffer.toString(StandardCharsets.UTF_8);
            textBuffer.reset();
            return text;
        }

        /** 连接后主动发初始协商（与官方 commons-net 一致）：WILL BINARY、DO BINARY、WILL NAWS + 200x50 子协商。 */
        void sendInitialNegotiation() throws Exception {
            out.write(new byte[]{(byte) IAC, (byte) WILL, (byte) OPT_BINARY});
            out.write(new byte[]{(byte) IAC, (byte) DO, (byte) OPT_BINARY});
            out.write(new byte[]{(byte) IAC, (byte) WILL, (byte) OPT_WINDOWSIZE});
            out.write(new byte[]{(byte) IAC, (byte) SB, (byte) OPT_WINDOWSIZE,
                    0, (byte) 200, 0, (byte) 50, (byte) IAC, (byte) SE});
            out.flush();
        }

        /** 应答协商直到提示符文本出现或截止时间到。 */
        void pumpUntilPrompt(long deadlineNanos) throws Exception {
            StringBuilder seen = new StringBuilder();
            while (System.nanoTime() < deadlineNanos) {
                String chunk = readTextChunk();
                if (chunk == null) {
                    return;
                }
                seen.append(chunk);
                if (findPromptAtLineStart(seen) >= 0) {
                    return;
                }
                // 缓冲上限：横幅异常长时只留尾部，避免无限积累
                if (seen.length() > 8192) {
                    seen.delete(0, seen.length() - 4096);
                }
            }
        }

        /** telnet 选项码：ECHO=1、BINARY=0、WINDOWSIZE=31（与官方 Option 常量一致） */
        private static final int OPT_BINARY = 0;
        private static final int OPT_ECHO = 1;
        private static final int OPT_WINDOWSIZE = 31;
        private static final int SB = 250;
        private static final int SE = 240;

        private void feed(int b) throws Exception {
            switch (state) {
                case S_TEXT -> {
                    if (b == IAC) {
                        state = S_IAC;
                    } else if (b != 0) {
                        textBuffer.write(b);
                    }
                }
                case S_IAC -> {
                    if (b == IAC) {
                        textBuffer.write(IAC);
                        state = S_TEXT;
                    } else if (b == SB) {
                        // 子协商开始：吞掉直到 SE（窗口尺寸等由我们主动发，不需要应答）
                        state = S_SUB;
                    } else {
                        pendingCommand = b;
                        state = S_OPTION;
                    }
                }
                case S_SUB -> {
                    if (b == IAC) {
                        state = S_SUB_IAC;
                    }
                }
                case S_SUB_IAC -> {
                    state = b == SE ? S_TEXT : S_SUB;
                }
                case S_OPTION -> {
                    // 官方口径：ECHO/BINARY 接受（WILL→DO），WINDOWSIZE 接受并主动发尺寸，
                    // 其余拒绝。直觉的“全拒绝”会让 Arthas 卡在协商阶段不回提示符（实测）。
                    if (pendingCommand == WILL) {
                        if (b == OPT_ECHO || b == OPT_BINARY) {
                            out.write(new byte[]{(byte) IAC, (byte) DO, (byte) b});
                        } else {
                            out.write(new byte[]{(byte) IAC, (byte) DONT, (byte) b});
                        }
                    } else if (pendingCommand == DO) {
                        if (b == OPT_WINDOWSIZE) {
                            out.write(new byte[]{(byte) IAC, (byte) WILL, (byte) OPT_WINDOWSIZE});
                            // 官方 WindowSizeOptionHandler 初值：200x50，紧接着发尺寸子协商
                            out.write(new byte[]{(byte) IAC, (byte) SB, (byte) OPT_WINDOWSIZE,
                                    0, (byte) 200, 0, (byte) 50, (byte) IAC, (byte) SE});
                        } else {
                            out.write(new byte[]{(byte) IAC, (byte) WONT, (byte) b});
                        }
                    }
                    out.flush();
                    pendingCommand = -1;
                    state = S_TEXT;
                }
                default -> state = S_TEXT;
            }
        }
    }

    /**
     * 双重校验：与 server 侧受限诊断同口径；参数不可诊断时抛可读异常由上层转业务错误。
     *
     * @throws IllegalArgumentException 参数不合法时
     */
    void validate(String className, String methodName, int maxSamples, int timeoutSeconds, int telnetPort) {
        List<String> denied = properties.getDeniedClassPrefixes();
        boolean deniedClass = className != null && denied != null
                && denied.stream().anyMatch(prefix -> prefix != null && className.startsWith(prefix));
        if (className == null || methodName == null || className.length() > 256 || methodName.length() > 128
                || !CLASS_PATTERN.matcher(className).matches()
                || !METHOD_PATTERN.matcher(methodName).matches()
                || deniedClass
                || maxSamples < 1 || maxSamples > 5
                || timeoutSeconds < 1 || timeoutSeconds > 15
                || telnetPort < 1 || telnetPort > 65535) {
            throw new IllegalArgumentException("仅支持精确业务类名与方法名、1~5 次采样、1~15 秒以及有效端口；不接受通配符或表达式");
        }
    }

    /**
     * telnet 诊断原始结果。
     *
     * @param completed 命令是否正常结束（采样达标或提示符回归）
     * @param output    原始输出（已按配置上限截断，末尾带本次标记行）
     * @param marker    本次会话标记
     * @author CH
     * @since 4.0.0.51
     */
    public record TelnetResult(boolean completed, String output, String marker) {
    }
}
