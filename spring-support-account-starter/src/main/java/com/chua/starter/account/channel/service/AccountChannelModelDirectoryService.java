package com.chua.starter.account.channel.service;

import com.chua.common.support.ai.chat.AuthHeaders;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.ModelDefinition;
import com.chua.common.support.ai.chat.indicator.HttpChatClientIndicator;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.support.*;
import com.chua.starter.account.common.ApiErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.ProxySelector;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import static com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebPlatform;

/** 渠道模型目录读取：账号模块负责协议、鉴权与解析，宿主只扩展自己的只读目录。 */
@Service
public class AccountChannelModelDirectoryService {
    private static final String CHAT_CHANNEL_PREFIX = "chat-";
    private static final Duration UPSTREAM_TIMEOUT = Duration.ofSeconds(15);
    private final ObjectProvider<AccountChannelModelDirectoryContributor> contributors;
    private final HttpClient upstreamHttpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String,HttpClient> proxyHttpClients = new java.util.concurrent.ConcurrentHashMap<>();
    private final ThreadLocal<Map<String,List<String>>> lastUpstreamHeaders = new ThreadLocal<>();

    /** 延迟读取可选宿主目录，避免账号模块选择 AI 实现。 */
    public AccountChannelModelDirectoryService(ObjectProvider<AccountChannelModelDirectoryContributor> contributors) {
        this.contributors = contributors;
    }

    /** 保留原目录分支、地址修正与原生标签接口回退顺序。 */
    public Map<String,Object> fetch(ChannelModelDirectoryRequest request) {
        for (AccountChannelModelDirectoryContributor contributor : contributors.orderedStream().toList()) {
            if (contributor.supports(request)) return contributor.fetch(request);
        }
        String platform = request.platform();
        if (isWebPlatform(platform)) return fetchWebModelsCatalog();
        Map<String,Object> builtin = fetchKeylessBuiltinModels(platform, request.baseUrl(), request.auth());
        if (builtin != null) return builtin;
        String baseUrl = request.baseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "base_url 未配置，无法拉取模型列表");
        }
        String platformLower = platform == null ? "" : platform.toLowerCase();
        String apiKey = ProviderCredentials.firstApiKey(request.credentials());
        boolean googleProtocol = platformLower.contains("gemini") || platformLower.contains("google");
        boolean ollamaProtocol = platformLower.contains("ollama");
        List<Map<String,Object>> models = requestUpstreamModels(baseUrl, apiKey, googleProtocol,
                request.proxy(), request.auth(), platform);
        String fixedBaseUrl = null;
        if (models == null && request.tryFix() && !googleProtocol) {
            String fixed = baseUrl.endsWith("/") ? baseUrl + "v1" : baseUrl + "/v1";
            models = requestUpstreamModels(fixed, apiKey, false, request.proxy(), request.auth(), platform);
            if (models != null) fixedBaseUrl = fixed;
        }
        if (models == null && ollamaProtocol) {
            models = requestOllamaTags(baseUrl.replaceAll("/v1/?$", ""), apiKey, request.proxy());
        }
        if (models == null) {
            throw new ChannelManagementException(ApiErrorCode.BAD_GATEWAY, "无法从供应商拉取模型列表，请检查 API 地址和 Key");
        }
        Map<String,Object> out = new LinkedHashMap<>(4);
        out.put("models",models);
        if (fixedBaseUrl != null) out.put("fixed_base_url",fixedBaseUrl);
        return out;
    }

    /** 消费同一线程上最后一次成功模型请求的响应头，供宿主限额探测复用。 */
    public Map<String,List<String>> takeUpstreamHeaders() {
        Map<String,List<String>> headers = lastUpstreamHeaders.get();
        lastUpstreamHeaders.remove();
        return headers;
    }

    /** 在校验渠道行之前读取宿主明确支持的虚拟目录。 */
    public Map<String, Object> fetchVirtual(String providerId) {
        for (AccountChannelModelDirectoryContributor contributor : contributors.orderedStream().toList()) {
            Map<String, Object> result = contributor.fetchVirtual(providerId);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    /**
     * 免登录内置渠道的模型清单（不发任何 HTTP 请求）。
     *
     * <p>DuckDuckGo 这类渠道由 {@code ChatClient} 扩展自身提供模型表（{@code models()}），
     * 供应商行没有 base_url、也没有 Key。此前「从提供商获取模型列表」固定按
     * {@code {base_url}/models} 拉取，这类渠道一律卡在「base_url 未配置」。</p>
     *
     * <p>触发条件（同时满足，避免误伤正常云端供应商）：</p>
     * <ul>
     *   <li>base_url 为空；</li>
     *   <li>auth_scheme=none，或 platform 是渠道管理物化的 {@code chat-<渠道>} 行。</li>
     * </ul>
     *
     * @param platform 平台标识（{@code duckduckgo} / {@code CHAT-DUCKDUCKGO} 等）
     * @param baseUrl  基础地址（为空才走本分支）
     * @param auth     鉴权参数
     * @return 与其它供应商同形态的 {@code {models:[...]}}；不适用时返回 {@code null}
     */
    private Map<String, Object> fetchKeylessBuiltinModels(String platform, String baseUrl, ChannelDirectoryAuth auth) {
        if (baseUrl != null && !baseUrl.isBlank()) {
            return null;
        }
        String platformLower = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        boolean keyless = platformLower.startsWith(CHAT_CHANNEL_PREFIX)
                || (auth != null && "none".equalsIgnoreCase(String.valueOf(auth.scheme()).trim()));
        if (!keyless || platformLower.isEmpty()) {
            return null;
        }
        String clientName = platformLower.startsWith(CHAT_CHANNEL_PREFIX)
                ? platformLower.substring(CHAT_CHANNEL_PREFIX.length())
                : platformLower;
        ChatClient client = ChatClient.create(ChatClientSetting.builder().provider(clientName).build());
        if (client == null) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM,
                    "该供应商没有上游地址，且未找到内置对话客户端: " + clientName);
        }
        List<ModelDefinition> definitions;
        try {
            definitions = client.models();
        } catch (Exception e) {
            throw new ChannelManagementException(ApiErrorCode.BAD_GATEWAY,
                    "内置对话客户端读取模型清单失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
        List<Map<String, Object>> models = new ArrayList<>(8);
        if (definitions != null) {
            for (ModelDefinition definition : definitions) {
                if (definition == null || definition.getId() == null || definition.getId().isBlank()) {
                    continue;
                }
                String modelId = definition.getId().trim();
                Map<String, Object> row = new LinkedHashMap<>(6);
                row.put("id", modelId);
                String displayName = definition.getName();
                row.put("name", displayName == null || displayName.isBlank() ? modelId : displayName);
                row.put("tasks", inferTasks(modelId));
                row.put("traits", List.of("streaming"));
                String description = definition.getDescription();
                if (description != null && !description.isBlank()) {
                    row.put("description", description);
                }
                models.add(row);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("models", models);
        if (models.isEmpty()) {
            out.put("hint", "该渠道未提供模型清单");
        }
        return out;
    }

    /**
     * Web 浏览器推理的内置模型清单（不发任何 HTTP 请求）。
     *
     * <p>Web 供应商与 ONNX 同构：没有上游地址，「从提供商获取」返回随前端
     * 发布的脚本模型（JS 路径指向前端静态资源目录 {@code /web-chat/}）。
     * 其中聊天模型为真实 Hugging Face 仓库 id，经 {@code js_path} 的
     * {@code ?model=} 查询参数指定权重；演示 / 工具脚本（回显、文生图、
     * OCR、人脸检测、上色）保持内置脚本行。用户导入后可在模型表单里把
     * JS 路径改成自己的推理脚本 —— 脚本以
     * ES Module 形式被前端动态 import，默认导出 {@code createClient(modelInfo)}
     * 工厂，返回 {@code load/chat/dispose} 客户端。</p>
     *
     * @return 与其它供应商同形态的 {@code {models:[...]}}
     */
    private Map<String, Object> fetchWebModelsCatalog() {
        Map<String, Object> echo = new LinkedHashMap<>(8);
        echo.put("id", "web-echo-demo");
        echo.put("name", "浏览器回显演示（Echo Demo）");
        echo.put("tasks", List.of("chat"));
        echo.put("traits", List.of("streaming"));
        echo.put("js_path", "/web-chat/echo-demo.js");
        echo.put("description", "浏览器端推理演示模型：逐字回显输入，用于验证 Web 推理链路；"
                + "可将 JS 路径替换为自定义推理脚本。");

        Map<String, Object> imageGen = new LinkedHashMap<>(8);
        imageGen.put("id", "web-image-gen");
        imageGen.put("name", "浏览器文生图（Image Gen）");
        imageGen.put("tasks", List.of("image"));
        imageGen.put("traits", List.of("streaming"));
        imageGen.put("js_path", "/web-chat/image-gen.js");
        imageGen.put("description", "浏览器端文生图模型：以提示词为种子经 Canvas 2D 程序化渲染，"
                + "结果以 Markdown 图片回显，无外部依赖；可将 JS 路径替换为自定义推理脚本。");

        Map<String, Object> ocr = new LinkedHashMap<>(8);
        ocr.put("id", "web-ocr");
        ocr.put("name", "浏览器 OCR 识别（Tesseract）");
        ocr.put("tasks", List.of("ocr"));
        ocr.put("traits", List.of("streaming"));
        ocr.put("js_path", "/web-chat/ocr.js");
        ocr.put("description", "浏览器端 OCR 模型：基于 Tesseract.js（CDN 加载）识别上传图片中的"
                + "中英文文字，首次运行需下载语言包；可将 JS 路径替换为自定义推理脚本。");

        Map<String, Object> faceDetect = new LinkedHashMap<>(8);
        faceDetect.put("id", "web-face-detect");
        faceDetect.put("name", "浏览器人脸检测（Face Detect）");
        faceDetect.put("tasks", List.of("face"));
        faceDetect.put("traits", List.of("streaming"));
        faceDetect.put("js_path", "/web-chat/face-detect.js");
        faceDetect.put("description", "浏览器端人脸检测模型：基于 face-api.js（CDN 加载）检测上传图片中"
                + "的人脸数量、置信度与位置，首次运行需下载 tiny 权重；可将 JS 路径替换为自定义推理脚本。");

        // 聊天模型：目录 id 直接用真实 Hugging Face 仓库 id（已逐个核对 onnx/ 目录有权重文件），
        // 经 js_path 的 ?model= 查询参数落到 chat-local.js；导入后真实 id 落模型列（batchModelInput）。
        List<Map<String, Object>> chatModels = List.of(
                webChatModel("HuggingFaceTB/SmolLM2-135M-Instruct", "SmolLM2 135M Instruct（轻量默认）",
                        "约 100MB（q4f16），体积最小、加载最快，适合首次体验与低配设备；中文能力有限。"),
                webChatModel("onnx-community/Qwen2.5-0.5B-Instruct", "Qwen2.5 0.5B Instruct",
                        "约 0.5B 参数，中文对话质量明显优于 135M 档，日常问答性价比首选。"),
                webChatModel("onnx-community/Qwen2.5-1.5B-Instruct", "Qwen2.5 1.5B Instruct",
                        "约 1.5B 参数，中文与指令跟随更强，首次运行需下载数百 MB 至 1GB+ 权重。"),
                webChatModel("onnx-community/Qwen2.5-Coder-0.5B-Instruct", "Qwen2.5 Coder 0.5B Instruct",
                        "代码补全与生成特化，适合代码片段编写、解释与改写。"),
                webChatModel("onnx-community/Qwen3-0.6B-ONNX", "Qwen3 0.6B",
                        "Qwen3 新一代小模型，支持思考模式，推理质量优于同体积 Qwen2.5。"),
                webChatModel("onnx-community/Qwen3-1.7B-ONNX", "Qwen3 1.7B",
                        "Qwen3 新一代 1.7B，质量与速度均衡，适合作为浏览器端主力对话模型。"),
                webChatModel("onnx-community/Llama-3.2-1B-Instruct", "Llama 3.2 1B Instruct",
                        "Meta Llama 3.2 1B，英文能力强，多语言对话可用。"),
                webChatModel("onnx-community/Llama-3.2-3B-Instruct", "Llama 3.2 3B Instruct",
                        "Meta Llama 3.2 3B，质量更高，首次运行需下载约 1GB+ 权重，建议 WebGPU 环境。"));

        Map<String, Object> colorize = new LinkedHashMap<>(8);
        colorize.put("id", "web-colorize");
        colorize.put("name", "浏览器图片上色（DDColor）");
        colorize.put("tasks", List.of("image"));
        colorize.put("traits", List.of("streaming"));
        colorize.put("js_path", "/web-chat/colorize.js");
        colorize.put("description", "浏览器端图片上色模型：基于 DDColor fp16 ONNX（onnxruntime-web CDN 加载，"
                + "WebGPU 优先、WASM 兜底），黑白照片本地还原成彩色，结果以 Markdown 图片回显，"
                + "首次运行需下载约 108MB 权重；可将 JS 路径替换为自定义推理脚本。");

        List<Object> models = new ArrayList<>(12);
        models.add(echo);
        models.add(imageGen);
        models.add(ocr);
        models.add(faceDetect);
        models.addAll(chatModels);
        models.add(colorize);
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("models", models);
        return out;
    }

    /**
     * 构造一个 Web 浏览器本地对话模型目录行。
     *
     * <p>目录 id 即真实 Hugging Face 仓库 id；推理脚本固定为内置
     * {@code chat-local.js}，模型经 {@code ?model=} 查询参数注入 ——
     * 脚本按该参数从镜像拉取对应 ONNX 权重。</p>
     *
     * @param modelId     真实模型仓库 id（如 onnx-community/Qwen2.5-0.5B-Instruct）
     * @param label       目录展示名（导入后退为模型别名）
     * @param description 一句话说明（体积 / 能力定位）
     * @return 与其它供应商目录行同形态的模型条目
     */
    private Map<String, Object> webChatModel(String modelId, String label, String description) {
        Map<String, Object> row = new LinkedHashMap<>(8);
        row.put("id", modelId);
        row.put("name", label);
        row.put("tasks", List.of("chat"));
        row.put("traits", List.of("streaming"));
        row.put("js_path", "/web-chat/chat-local.js?model=" + modelId);
        row.put("description", "浏览器端本地对话（transformers.js，WebGPU 优先、WASM 兜底，权重按需从镜像下载）："
                + description + "；可将 JS 路径替换为自定义推理脚本。");
        return row;
    }

    /**
     * 请求 Ollama 原生 {@code GET {base}/api/标签} 模型列表。
     *
     * @param baseUrl 基础地址（不含 /v1）
     * @param apiKey  API Key（Ollama 通常无需鉴权，可为 空）
     * @param proxy   HTTP 代理地址（可为空）
     * @return 模型条目列表；请求失败返回 空
     */
    private List<Map<String, Object>> requestOllamaTags(String baseUrl, String apiKey, String proxy) {
        String url = baseUrl.endsWith("/") ? baseUrl + "api/tags" : baseUrl + "/api/tags";
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(UPSTREAM_TIMEOUT)
                .GET();
        try {
            HttpResponse<String> response = httpClient(proxy).send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return null;
            }
            List<Map<String, Object>> models = new ArrayList<>(8); // 模型数量不可预估
            com.fasterxml.jackson.databind.JsonNode root = readJson(response.body());
            com.fasterxml.jackson.databind.JsonNode data = root == null ? null : root.get("models");
            if (data != null && data.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode item : data) {
                    String name = item.path("name").asText(null);
                    // 跳过无名条目
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    Map<String, Object> m = new LinkedHashMap<>(4);
                    m.put("id", name);
                    m.put("name", name);
                    m.put("tasks", inferTasks(name));
                    m.put("traits", List.of("streaming"));
                    models.add(m);
                }
            }
            return models;
        } catch (Exception e) {
            // 网络层异常按不可达处理
            return null;
        }
    }

    /**
     * 请求上游模型列表接口。
     *
     * @param baseUrl        基础地址
     * @param apiKey         API Key（可能为 空，如 Ollama 本地实例）
     * @param googleProtocol 是否使用 Gemini 协议
     * @param proxy          HTTP 代理地址（可为空）
     * @param auth           鉴权参数（方案 + 头名 + 前缀）
     * @param platform       供应商平台标识（价格口径换算用，可为空）
     * @return 模型条目列表；请求失败返回 空（由调用方决定是否重试/报错）
     */
    public List<Map<String, Object>> requestUpstreamModels(String baseUrl, String apiKey, boolean googleProtocol,
                                                           String proxy, ChannelDirectoryAuth auth, String platform) {
        // 地址为空时必须在拼 URL 之前拦住：原实现的 baseUrl.endsWith(...) 会直接 NPE，
        // 异常 message 为 null，最终在界面上显示成「无法连接供应商模型接口: null」。
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "base_url 未配置，无法拉取模型列表");
        }
        // 每次请求前清空，避免线程池复用时带上上一次的响应头
        lastUpstreamHeaders.remove();
        baseUrl = baseUrl.trim();
        // 凭证里的 Key 可能带首尾空白（复制粘贴 / 多行输入），先归一化再发请求
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        // 拼接模型列表地址，兼容接口使用标准路径，生成式接口附带密钥参数
        StringBuilder url = new StringBuilder(baseUrl.endsWith("/") ? baseUrl + "models" : baseUrl + "/models");
        if (googleProtocol && apiKey != null && !apiKey.isBlank()) {
            url.append(url.indexOf("?") >= 0 ? "&" : "?").append("key=").append(apiKey);
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url.toString()))
                .timeout(UPSTREAM_TIMEOUT)
                .GET();
    // 按供应商配置的认证方案发送认证头。
        // 历史实现恒发 Authorization: Bearer，导致 Dots Studio 这类只认 api-key 头的
        // 服务商拉取模型必然 401；auth_scheme / extra.auth_header 此前被完全忽略。
        if (!googleProtocol) {
            Map.Entry<String, String> resolved = auth == null ? null
                    : AuthHeaders.resolve(auth.scheme(), auth.header(), auth.prefix(), apiKey);
            if (resolved != null) {
                builder.header(resolved.getKey(), resolved.getValue());
            }
        }
        try {
            HttpResponse<String> response = httpClient(proxy).send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            // 按前端契约映射错误码
            if (status == 401) {
                throw new ChannelManagementException(ApiErrorCode.UNAUTHORIZED, "API Key 无效或已过期");
            }
            if (status == 403) {
                throw new ChannelManagementException(ApiErrorCode.FORBIDDEN, "该 API Key 没有读取模型列表的权限");
            }
            if (status == 429) {
                throw new ChannelManagementException(ApiErrorCode.RATE_LIMITED, "供应商请求过于频繁，请稍后重试");
            }
            if (status == 404) {
                // 返回空结果，由调用方决定是否尝试修复后重试
                return null;
            }
            if (status < 200 || status >= 300) {
                throw new ChannelManagementException(ApiErrorCode.BAD_GATEWAY, "供应商模型接口返回 " + status);
            }
            // 限制探测复用同一次请求的响应头（x-ratelimit-* / ratelimit-*），不额外发一次。
            // 只在拿到 2xx 时留存：401 / 429 的响应头来自失败的候选（鉴权不对 / 已被限流），
            // 拿它当这家供应商的限额只会写进一条假口径。
            lastUpstreamHeaders.set(new LinkedHashMap<>(response.headers().map()));
            return googleProtocol ? parseGoogleModels(response.body(), platform) : parseOpenAiModels(response.body(), platform);
        } catch (ChannelManagementException e) {
            // 业务异常直接向上抛出
            throw e;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new ChannelManagementException(ApiErrorCode.TIMEOUT, "供应商模型接口请求超时");
        } catch (Exception e) {
            // 网络层异常统一按网关错误处理。e.getMessage() 可能为 null（如 NPE），
            // 不能拼进字符串，否则界面出现「无法连接供应商模型接口: null」这种无信息量的报错。
            // 按异常类型给出可操作的文案，别再笼统显示「（网络异常）」。
            String reason = friendlyNetworkReason(e);
            throw new ChannelManagementException(ApiErrorCode.BAD_GATEWAY,
                    "无法连接供应商模型接口" + (reason == null ? "" : "：" + reason));
        }
    }

    /**
     * 把上游请求的网络异常翻译成可操作的提示。
     *
     * <p>测试延迟报「（网络异常）」= 原始 message 为 null/空，对排查没有帮助。
     * 这里按根因分类：DNS / 拒连 / TLS / 超时 / IO 中断，各自给一句话。</p>
     */
    private String friendlyNetworkReason(Exception e) {
        Throwable root = e;
        for (int i = 0; i < 8 && root.getCause() != null && root.getCause() != root; i++) {
            root = root.getCause();
        }
        if (root instanceof java.net.UnknownHostException) {
            return "域名解析失败（DNS），请检查 baseUrl 的域名";
        }
        if (root instanceof java.net.ConnectException) {
            return "连接被拒绝（端口未开或地址错误）";
        }
        if (root instanceof javax.net.ssl.SSLException || root instanceof java.security.cert.CertificateException) {
            return "TLS/SSL 握手失败，请确认地址是否应为 https";
        }
        if (root instanceof java.net.SocketTimeoutException || root instanceof java.net.http.HttpTimeoutException) {
            return "请求超时，请检查网络或加大超时时间";
        }
        if (root instanceof java.io.IOException) {
            return "网络不可达（连接或读取中断）";
        }
        String msg = e.getMessage();
        return (msg == null || msg.isBlank()) ? null : msg;
    }

    /**
     * 解析 打开AI 兼容的模型列表响应（数据[].标识）。
     *
     * <p>除了 {@code id/name}，上游条目里的上下文窗口、输出上限、价格、能力开关、
     * 输入输出模态等元数据也一并解析（见 {@link #upstreamModelRow}）——
     * 这正是「模型元数据必须来自真实 {@code /models} 响应」的入口，
     * 不能用模型名猜。</p>
     *
     * @param body     响应体 JSON
     * @param platform 供应商平台标识（价格口径换算用，可为空）
     * @return 模型条目列表
     */
    private List<Map<String, Object>> parseOpenAiModels(String body, String platform) {
        List<Map<String, Object>> models = new ArrayList<>(8); // 模型数量不可预估
        com.fasterxml.jackson.databind.JsonNode root = readJson(body);
        // 响应格式为数据数组，每个元素包含模型标识等字段。
        // 少数网关直接回裸数组或把列表放在 models 键下，这里一并兼容，
        // 避免「Key 有效但列表为空」被误判。
        com.fasterxml.jackson.databind.JsonNode data = root == null ? null
                : (root.isArray() ? root : root.get("data"));
        if (data == null && root != null) {
            data = root.get("models");
        }
        if (data != null && data.isArray()) {
            for (com.fasterxml.jackson.databind.JsonNode item : data) {
                String id = item.path("id").asText(null);
            // 跳过缺少模型标识的条目
                if (id == null || id.isBlank()) {
                    continue;
                }
                models.add(upstreamModelRow(id, item.path("name").asText(id), item, platform));
            }
        }
        return models;
    }

    /**
     * 解析 Google Gemini 的模型列表响应（模型[].名称，形如 模型/gemini-xx）。
     *
     * <p>Gemini 的条目用 {@code inputTokenLimit} / {@code outputTokenLimit} 表达窗口与
     * 输出上限（已由统一解析口径识别），这里只补 Gemini 特有的
     * {@code temperature} 能力与 {@code description / version}。</p>
     *
     * @param body     响应体 JSON
     * @param platform 供应商平台标识（价格口径换算用，可为空）
     * @return 模型条目列表
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseGoogleModels(String body, String platform) {
        List<Map<String, Object>> models = new ArrayList<>(8); // 模型数量不可预估
        com.fasterxml.jackson.databind.JsonNode root = readJson(body);
        com.fasterxml.jackson.databind.JsonNode data = root == null ? null : root.get("models");
        if (data != null && data.isArray()) {
            for (com.fasterxml.jackson.databind.JsonNode item : data) {
                String name = item.path("name").asText(null);
            // 去掉模型路径前缀作为模型标识
                String id = name != null && name.startsWith("models/") ? name.substring("models/".length()) : name;
                if (id == null || id.isBlank()) {
                    continue;
                }
                String displayName = item.path("displayName").asText(id);
                Map<String, Object> m = upstreamModelRow(id, displayName, item, platform);
                // description 已由 upstreamModelRow 统一读取（description / summary），
                // 这里不再单独补一次，避免两处口径分叉。
                Map<String, Object> extra = new LinkedHashMap<>(4);
                // temperature 字段存在即表示支持采样温度（默认 1.0），不是「取值」
                if (item.has("temperature") && item.get("temperature").isNumber()) {
                    extra.put("temperature", true);
                }
                Long version = longOrNull(item, "version");
                if (version != null && version > 0) {
                    extra.put("created", version);
                }
                if (!extra.isEmpty()) {
                    Map<String, Object> merged = m.get("metrics") instanceof Map<?, ?> raw
                            ? new LinkedHashMap<>((Map<String, Object>) raw)
                            : new LinkedHashMap<>(4);
                    merged.putAll(extra);
                    m.put("metrics", merged);
                    applyUpstreamMetrics(m, merged);
                }
                models.add(m);
            }
        }
        return models;
    }

    /**
     * 上游模型条目 → 「从提供商获取」列表行（含可落库的指标元数据）。
     *
     * <p>上游 {@code /models} 的元数据字段各家差异很大（OpenRouter 的
     * {@code pricing} / {@code limit}、intern-ai schema 2.4 的模态数组、
     * Pollinations 的 {@code supported_parameters} 等），统一交给
     * {@link HttpChatClientIndicator#parseModelMetrics} 归一成标准指标键，
     * 再推导出模型弹框与批量录入认识的实体列键。</p>
     *
     * <p><b>只放上游真实给过的值</b>：解析不到的键不写入，前端按「未知」处理。
     * 后续指标库快照只在字段仍为空时兜底，不会覆盖上游真实元数据。</p>
     *
     * @param id       模型标识
     * @param name     模型展示名
     * @param item     上游条目 JSON
     * @param platform 供应商平台标识（价格口径换算用，可为空）
     * @return 列表行
     */
    private Map<String, Object> upstreamModelRow(String id, String name,
                                                 com.fasterxml.jackson.databind.JsonNode item, String platform) {
        Map<String, Object> m = new LinkedHashMap<>(12);
        m.put("id", id);
        m.put("name", name);
        m.put("tasks", inferTasks(id));
        m.put("traits", List.of("streaming"));
        // 模型描述：OpenAI 兼容目录（OpenRouter / intern-ai 等）用 description，
        // 少数网关用 summary。此前只有 Google 分支单独补了 description，其余协议
        // 一律拿不到 —— 「从提供商获取」列表与保存后的模型副标题都因此为空。
        String description = textOrNull(item, "description");
        if (description == null) {
            description = textOrNull(item, "summary");
        }
        if (description != null) {
            m.put("description", description);
        }
        Map<String, Object> metrics = HttpChatClientIndicator.parseModelMetrics(item, platform);
        if (!metrics.isEmpty()) {
            m.put("metrics", metrics);
            applyUpstreamMetrics(m, metrics);
        }
        return m;
    }

    /**
     * 标准指标键 → 模型实体列键（字段名与「保存提供者模型」接口完全一致）。
     *
     * <p>映射口径与 {@link AccountChannelModelMetadata#enrich} 相同，
     * 提前做一次是为了让「从提供商获取」列表与批量录入拿到同一份元数据，
     * 避免列表里看得到、落库后却丢了。</p>
     *
     * @param row     列表行（就地写入）
     * @param metrics 标准指标
     */
    public void applyUpstreamMetrics(Map<String, Object> row, Map<String, Object> metrics) {
        // 免费渠道 / 路由聚合行的「模型」是路由键，没有上游指标；调用方会传 null，
        // 这里直接跳过，否则 NPE 会把整个 remote_models 打成 500（实测）。
        if (CollectionUtils.isEmpty(metrics)) {
            return;
        }
        putIfPresent(row, "context_window", metrics.get("context_window_tokens"));
        putIfPresent(row, "max_tokens", metrics.get("max_output_tokens"));
        putIfPresent(row, "family", metrics.get("model_family"));
        putIfPresent(row, "knowledge", metrics.get("knowledge_cutoff"));
        putIfPresent(row, "release_date", metrics.get("release_date"));
        putIfPresent(row, "last_updated", metrics.get("last_updated"));
        putIfPresent(row, "open_weights", metrics.get("open_weights"));
        putIfPresent(row, "attachment", metrics.get("attachment"));
        putIfPresent(row, "reasoning", metrics.get("reasoning"));
        putIfPresent(row, "tool_call", metrics.get("function_calling"));
        putIfPresent(row, "temperature_supported", metrics.get("temperature"));
        // 价格：上游 /models 的 pricing 已由 parseModelMetrics 归一成「每百万 token 美元」。
        // 提到行顶层是为了让「从提供商获取」列表能直接标注价格/免费，
        // 落库时仍走 metrics 同一份数据（见 mergeUpstreamMetadata）。
        putIfPresent(row, "price_input_per_musd", metrics.get("price_input_per_musd"));
        putIfPresent(row, "price_output_per_musd", metrics.get("price_output_per_musd"));
        putIfPresent(row, "price_cache_hit_per_musd", metrics.get("price_cache_hit_per_musd"));
        putIfPresent(row, "price_cache_write_per_musd", metrics.get("price_cache_write_per_musd"));
        putIfPresent(row, "cost_per_task", metrics.get("cost_per_task"));
        Map<String, Object> modalities = modalityMapOf(metrics);
        if (!modalities.isEmpty()) {
            row.put("modalities", modalities);
        }
    }

    /**
     * 由标准指标组装 {@code {input:[...], output:[...]}} 模态结构。
     *
     * <p>优先使用上游显式声明的 {@code input_modalities} / {@code output_modalities}；
     * 输入侧缺失时按 image / audio / video / file 能力标记补齐。元素一定是字符串，
     * 与前端 {@code modalities} 契约一致。</p>
     *
     * @param metrics 标准指标
     * @return 模态 Map；两侧都无信息时返回空 Map
     */
    private static Map<String, Object> modalityMapOf(Map<String, Object> metrics) {
        Map<String, Object> result = new LinkedHashMap<>(4);
        List<String> inputs = stringValues(metrics.get("input_modalities"));
        if (inputs.isEmpty()) {
            inputs = new ArrayList<>(4);
            inputs.add("text");
            for (String[] pair : new String[][]{{"image_input", "image"}, {"audio_input", "audio"},
                    {"video_input", "video"}, {"file_input", "file"}}) {
                if (Boolean.TRUE.equals(metrics.get(pair[0]))) {
                    inputs.add(pair[1]);
                }
            }
        }
        if (!inputs.isEmpty()) {
            result.put("input", inputs);
        }
        List<String> outputs = stringValues(metrics.get("output_modalities"));
        if (!outputs.isEmpty()) {
            result.put("output", outputs);
        }
        return result;
    }

    /**
     * 宽松转字符串列表（字符串元素 / {@code {name}} 对象都接受）。
     *
     * @param value 原始值
     * @return 字符串列表；无法识别时返回空列表
     */
    private static List<String> stringValues(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> values = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof String text) {
                if (!text.isBlank()) {
                    values.add(text);
                }
            } else if (item instanceof Map<?, ?> map) {
                Object name = map.get("name") != null ? map.get("name") : map.get("type");
                if (name != null) {
                    values.add(String.valueOf(name));
                }
            }
        }
        return values;
    }

    /**
     * 值非空时写入行。
     *
     * @param row   目标行
     * @param key   键
     * @param value 值
     */
    private static void putIfPresent(Map<String, Object> row, String key, Object value) {
        if (value != null) {
            row.put(key, value);
        }
    }

    /**
     * 读取文本字段（缺失 / 非文本 / 空白返回 null）。
     *
     * <p>{@code asText(null)} 在节点存在但为 JSON null 时会回字符串 {@code "null"}，
     * 直接用会把字面量 {@code "null"} 写进模型描述；这里统一走一次判空与去空白。</p>
     *
     * @param node 节点
     * @param key  字段名
     * @return 文本；无有效值时 null
     */
    private static String textOrNull(com.fasterxml.jackson.databind.JsonNode node, String key) {
        if (node == null) {
            return null;
        }
        com.fasterxml.jackson.databind.JsonNode value = node.get(key);
        if (value == null || value.isNull() || !value.isValueNode()) {
            return null;
        }
        String text = value.asText();
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }

    /**
     * 读取 Long 字段（缺失或非数值返回 null）。
     *
     * @param node 节点
     * @param key  字段名
     * @return 数值
     */
    private static Long longOrNull(com.fasterxml.jackson.databind.JsonNode node, String key) {
        if (node == null) {
            return null;
        }
        com.fasterxml.jackson.databind.JsonNode value = node.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            return Long.parseLong(value.asText().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 解析 JSON 字符串，失败返回 空。
     *
     * @param body JSON 字符串
     * @return JsonNode 或 空
     */
    private com.fasterxml.jackson.databind.JsonNode readJson(String body) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 依据模型 标识 关键字推断任务类型。
     *
     * @param modelId 模型 标识
     * @return 任务类型列表（默认 对话）
     */
    public static List<String> inferTasks(String modelId) {
        String lower = modelId.toLowerCase();
        // 按关键字匹配任务类型
        if (lower.contains("embedding") || lower.contains("embed") || lower.contains("-bge-")) {
            return List.of("embedding");
        }
        if (lower.contains("rerank")) {
            return List.of("rerank");
        }
        if (lower.contains("tts") || lower.contains("speech-synthesis") || lower.contains("speech_synthesis")) {
            return List.of("speech_synthesis");
        }
        if (lower.contains("whisper") || lower.contains("asr") || lower.contains("speech-recognition")
                || lower.contains("transcribe") || lower.contains("transcription")) {
            return List.of("speech_recognition");
        }
        // 图像/视频：除 dall-e/cogview 这类专名，还要认裸 token。
        // 「厂商-类型-版本」命名（agnes-image-2.1-flash / agnes-video-2.5）原先只匹配
        // image-gen/video-gen，全部回落成 chat —— 人工建模时是手选类型，批量录入没
        // 这个机会，模型选择器就会把图像/视频模型分进「文本」组。
        // 代价：视频理解类对话模型（video-llava 之类）会被误判成生成类，罕见且只影响分组。
        if (lower.contains("image") || lower.contains("dall-e") || lower.contains("cogview")
                || lower.contains("flux") || lower.contains("sdxl")) {
            return List.of("image_generation");
        }
        if (lower.contains("video")) {
            return List.of("video_generation");
        }
        if (lower.contains("realtime")) {
            return List.of("realtime_conversation");
        }
        return List.of("chat");
    }

    /**
     * 按代理地址获取（缓存）的 HTTP 客户端。
     *
     * <p>未配置代理时返回共享 {@link #upstreamHttpClient}；配置了代理（如
     * {@code http://127.0.0.1:7890}、{@code socks5://127.0.0.1:1080}）时按代理地址
     * 复用缓存的带 {@link ProxySelector} 客户端，避免每个请求重复创建。</p>
     *
     * @param proxy HTTP 代理地址，可为空
     * @return HttpClient
     */
    private HttpClient httpClient(String proxy) {
        if (proxy == null || proxy.isBlank()) {
            return upstreamHttpClient;
        }
        return proxyHttpClients.computeIfAbsent(proxy.trim(), addr -> HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(ProxySelector.of(new java.net.InetSocketAddress(
                        proxyHost(addr), proxyPort(addr))))
                .build());
    }

    /**
     * 解析代理地址的主机名（支持 {@code http://host:port} 与 {@code socks5://host:port}）。
     * @param proxy 代理
     * @return 代理主机的结果
     */
    private static String proxyHost(String proxy) {
        String trimmed = proxy.trim();
        int scheme = trimmed.indexOf("://");
        String rest = scheme >= 0 ? trimmed.substring(scheme + 3) : trimmed;
        int colon = rest.lastIndexOf(':');
        return colon > 0 ? rest.substring(0, colon) : rest;
    }

    /**
     * 解析代理地址的端口（默认 8080）。
     * @param proxy 代理
     * @return 代理端口的结果
     */
    private static int proxyPort(String proxy) {
        String trimmed = proxy.trim();
        int scheme = trimmed.indexOf("://");
        String rest = scheme >= 0 ? trimmed.substring(scheme + 3) : trimmed;
        int colon = rest.lastIndexOf(':');
        if (colon <= 0 || colon == rest.length() - 1) {
            return 8080;
        }
        try {
            return Integer.parseInt(rest.substring(colon + 1));
        } catch (NumberFormatException ex) {
            return 8080;
        }
    }

    private String extractApiKey(Map<String,Object> credentials) {
        return ProviderCredentials.firstApiKey(credentials);
    }
}
