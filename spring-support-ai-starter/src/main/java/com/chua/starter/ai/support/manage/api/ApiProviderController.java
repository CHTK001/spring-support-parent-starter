package com.chua.starter.ai.support.manage.api;

import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.ai.chat.AuthHeaders;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatClientIndicator;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.ModelDefinition;
import com.chua.common.support.ai.chat.indicator.ChatClientIndicators;
import com.chua.common.support.ai.chat.indicator.HttpChatClientIndicator;
import com.chua.common.support.ai.chat.route.RouteTarget;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.StringUtils;
import com.chua.deeplearning.support.engine.ModelHardwareFilter;
import com.chua.deeplearning.support.engine.ModelRegistry;
import com.chua.starter.common.support.channel.KeylessMediaChannel;
import com.chua.starter.common.support.message.StationMessage;
import com.chua.starter.common.support.message.StationMessageSender;
import com.chua.starter.common.support.service.MailService;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.UUID;
import com.chua.starter.ai.support.entity.SysAiUsageDaily;
import com.chua.starter.ai.support.manage.common.ApiErrorCode;
import com.chua.starter.ai.support.manage.common.ApiException;
import com.chua.starter.ai.support.manage.common.ApiResult;
import com.chua.starter.ai.support.manage.service.OnnxModelTaxonomy;
import com.chua.starter.ai.support.manage.service.PlatformAccessKeyService;
import com.chua.starter.ai.support.manage.service.SysAiModelMetricsService;
import com.chua.starter.ai.support.manage.service.ProviderCreditAlertLogService;
import com.chua.starter.account.channel.service.ProviderCreditLoginService;
import com.chua.starter.account.channel.service.AccountChannelCreditCredentialService;
import com.chua.starter.account.channel.service.AccountChannelCreditProviderService;
import com.chua.starter.account.channel.service.AccountChannelCreditRenewalService;
import com.chua.starter.account.channel.service.AccountChannelCreditQueryService;
import com.chua.starter.account.channel.service.AccountChannelCreditQueryService.CreditReading;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService.CreditPanelPayload;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService.CreditSyncReport;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService.CreditTotal;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService.CreditWarn;

import static com.chua.starter.ai.support.manage.service.ProviderCreditReadService.creditTotal;
import static com.chua.starter.ai.support.manage.service.ProviderCreditReadService.withMask;
import com.chua.starter.account.channel.service.AccountChannelCreditRenewalService.CreditRenewReport;
import com.chua.starter.account.channel.event.ChannelCreditTokenRejectedEvent;
import com.chua.starter.ai.support.manage.store.SysAiProviderCredit;
import com.chua.starter.ai.support.manage.store.SysAiProviderCreditAlertLog;
import com.chua.starter.ai.support.manage.store.SysAiProviderCreditHistory;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.ai.support.chat.MagpieRouteSource;
import com.chua.starter.ai.support.schedule.CreditRefreshScheduler;
import com.chua.starter.ai.support.schedule.CreditTokenRenewScheduler;
import com.chua.starter.ai.support.util.ProviderRouteTargets;
import com.chua.starter.datasearch.provider.support.ProviderRegistries;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.spi.impl.HostCreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditQueries;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.ObjectUtils;

/**
 * 前端 提供者 / 模型 / 协议管理控制器（对接 nomicore 契约）。
 *
 * <p>替代原 Rust 后端的厂商管理能力，提供 providers、provider-models、provider 连接、
 * 托管免费模型服务以及模型协议清单五类纯 Spring 接口。数据通过 MyBatis-Plus 持久化到
 * {@code sys_nomifun_provider} / {@code sys_nomifun_provider_model} /
 * {@code sys_nomifun_provider_connection} 三张表。</p>
 *
 * <p>凭证字段（credentials）写入后不回显，响应仅以 {@code has_credentials} 布尔标识是否存在。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class ApiProviderController {

    /**
     * 渠道生命周期业务（账号模块）：渠道列表、判重、extra 落库
     */
    private final com.chua.starter.account.channel.service.AccountChannelService accountChannelService;

    /**
     * 渠道模型业务（账号模块）：模型清单与元数据写入
     */
    private final com.chua.starter.account.channel.service.AccountChannelModelService accountChannelModelService;

    /** Shared account model projection. */
    private final com.chua.starter.account.channel.view.AccountChannelModelView accountChannelModelView;

    /** 渠道基础投影与宿主运行时展示扩展。 */
    private final com.chua.starter.account.channel.view.AccountChannelView accountChannelView;

    /** AI-owned metadata enrichment. */
    private final com.chua.starter.ai.support.manage.service.AiChannelModelMetadataService modelMetadataService;

    /** Route cache invalidation after a successful transaction. */
    private final com.chua.starter.ai.support.manage.service.AiChannelRouteCacheInvalidator modelRouteCacheInvalidator;

    /**
     * 渠道连接业务（账号模块）：归属隔离的连接查询
     */
    private final com.chua.starter.account.channel.service.AccountChannelConnectionService accountChannelConnectionService;

    /**
     * 平台访问密钥校验（ONNX / Web 模型目录与使用的逐请求门禁）
     */
    private final PlatformAccessKeyService platformAccessKeyService;

    /**
     * Magpie 网关路由源：免费渠道的模型清单要并入网关当前动态模型
     */
    private final MagpieRouteSource magpieRouteSource;

    /**
     * JSON 序列化（读写 ONNX 外部目录清单）
     */
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    /**
     * 本地模型门面（ONNX 提供商的模型目录来源）
     */
    private final com.chua.starter.ai.support.service.AiModelCatalogService aiModelCatalogService;

    /**
     * 模型指标库服务（sync-pricing 同步入库）
     */
    private final com.chua.starter.ai.support.manage.service.SysAiModelMetricsService sysAiModelMetricsService;

    /**
     * 余额快照持久化服务：按 Key 落库 sys_ai_provider_credit，重启不丢
     */
    private final com.chua.starter.ai.support.manage.service.ProviderCreditSnapshotService providerCreditSnapshotService;

    /**
     * 余额告警推送留痕服务：投递成功后写一行 sys_ai_provider_credit_alert_log，
     * 供「上次推送时间」展示与事后核对
     */
    private final ProviderCreditAlertLogService providerCreditAlertLogService;

    /**
     * 余额「账号密码登录」执行器：查询类型 account-login 时自动登录上游门户、
     * 按余额 SPI 钩子截获会话令牌并回填余额密钥
     */
    private final ProviderCreditLoginService providerCreditLoginService;

    /** 余额凭据候选与存量回填由账号模块统一编排。 */
    private final AccountChannelCreditCredentialService creditCredentialService;

    /** 余额候选、登录入口及网关指纹由账号模块维护。 */
    private final AccountChannelCreditProviderService creditProviderService;

    /** 渠道余额令牌续期与状态回写。 */
    private final AccountChannelCreditRenewalService creditRenewalService;

    /** 渠道逐密钥查询。 */
    private final AccountChannelCreditQueryService creditQueryService;

    /** AI 余额面板、快照与进程内缓存。 */
    private final ProviderCreditReadService creditReadService;

    /**
     * 用量日汇总 Mapper：余额消耗归因「按模型」维度的取数口（ai 自有表 sys_ai_usage_daily，
     * 定时任务已按天聚合好，直接查汇总行，不扫明细大表）。
     */
    private final com.chua.starter.ai.support.mapper.SysAiUsageDailyMapper usageDailyMapper;

    /**
     * 站内消息服务：余额低量告警的投递出口。
     *
     * <p>消息发送能力由 common-starter 提供契约，system 侧适配器提供实现。
     * 宿主未装配适配器时容器里没有该 Bean，因此用 ObjectProvider 承接；
     * 拿不到就跳过告警，不影响余额查询主链路。</p>
     */
    private final ObjectProvider<StationMessageSender> stationMessageSenderProvider;

    /**
     * 邮件服务：余额告警的邮件渠道出口。
     *
     * <p>{@code MailService} 契约由 common-starter 提供，真实实现由独立邮件模块装配。
     * 宿主没接邮件能力时容器里没有该 Bean，直接注入会启动失败，
     * 所以与消息中心一样用 ObjectProvider 承接，拿不到就跳过邮件渠道。</p>
     */
    private final ObjectProvider<MailService> mailServiceProvider;

    /**
     * Spring 环境配置：发信前判定宿主是否真的配置了 spring.mail.host。
     *
     * <p>SMTP 尚未配置时跳过邮件告警，避免把能力缺失记成发送成功。</p>
     */
    private final Environment environment;

    /**
     * 余额定时刷新任务（可观测状态出口）。
     *
     * <p>按需读取任务状态；宿主未装配任务时保留空态降级。</p>
     */
    private final ObjectProvider<CreditRefreshScheduler> creditRefreshScheduler;

    /**
     * 余额令牌自动续期任务（可观测端点回其运行快照；任务未装配时端点降级回空态）
     */
    private final ObjectProvider<CreditTokenRenewScheduler> creditTokenRenewScheduler;

    /**
     * AK/SK 签名型余额查询的占位 Key：供应商没有余额令牌（extra.credit_key 为空）
     * 但配齐了 extra.credit_access_key / credit_secret_key 时，用这个占位串走
     * AK/SK 签名链路（火山 Billing / 百度财务 / 七牛 / 阿里云 BSS 等）。
     */
    private static final String CREDIT_AKSK_KEY = AccountChannelCreditCredentialService.CREDIT_AKSK_KEY;

    /**
     * AK/SK 占位 Key 在页面与快照里的展示掩码（不脱敏成 ****，让用户知道走的是签名链路）。
     */
    private static final String CREDIT_AKSK_MASK = "AK/SK";

    /**
     * 余额低量告警的进程内冷却窗口：同一供应商两次推送的最小间隔（6 小时）。
     *
     * <p>余额没充值就会一直低于阈值，而告警挂在实时回源路径上——不冷却的话，
     * 管理员每次打开余额面板（5 分钟缓存过期后）都会收到一条重复消息。</p>
     */
    private static final long CREDIT_WARN_COOLDOWN_MS = 6L * 60L * 60L * 1000L;

    /** 余额告警冷却登记：providerId -> 上次成功推送时间（epoch 毫秒） */
    private final Map<String, Long> creditWarnLastSent = new ConcurrentHashMap<>();

    /**
     * 余额低量告警去抖轮数：连续多少轮实时回源都低于阈值才推送（单轮波动不告警）。
     *
     * <p>「轮」= 一次实时回源评估（面板强制刷新 / 5 分钟缓存过期后打开）；
     * 缓存命中与快照回放不计轮。读数在阈值附近抖动时，连续达标才认定真低，
     * 避免「刚好卡线的单次读数」触发一条告警。</p>
     */
    private static final int CREDIT_WARN_STREAK = 2;

    /** 余额告警去抖登记：providerId -> 连续低于阈值的轮数 */
    private final Map<String, Integer> creditWarnLowStreak = new ConcurrentHashMap<>();

    /** 已推送低量告警且尚未推送恢复通知的供应商：回升过阈值后据此补一条恢复通知 */
    private final Set<String> creditWarnAlertOpen = ConcurrentHashMap.newKeySet();

    /** 最近一次实际推送的告警档位：providerId -> level（warn/critical/urgent），用于升级放行与恢复通知选渠道 */
    private final Map<String, String> creditWarnLastLevel = new ConcurrentHashMap<>();

    /** 分级告警档位代码：warn=警告（最轻）→ critical=严重 → urgent=危急（最重），按阈值从高到低命中最重档 */
    private static final String CREDIT_LEVEL_WARN = "warn";
    private static final String CREDIT_LEVEL_CRITICAL = "critical";
    private static final String CREDIT_LEVEL_URGENT = "urgent";

    /**
     * ONNX 供应商物化服务：ONNX 供应商与模型镜像同步
     */
    private final com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer onnxProviderMaterializer;

    /**
     * ONNX 外部模型目录服务：目录选取（对接后台文件系统接口）与登记、注销、启动恢复。
     */
    private final com.chua.starter.ai.support.manage.service.OnnxExternalDirectoryService onnxExternalDirectoryService;

    /**
     * 路由组业务：成员表（来自已添加的模型库）读写、顺序调整、成员删除级联
     */
    private final com.chua.starter.ai.support.chat.RouterGroupService routerGroupService;

    /**
     * 模型 → 客户端解析器（路由组配置变更后让缓存立即失效）
     */
    private final com.chua.starter.ai.support.chat.ModelClientResolver modelClientResolver;

    /**
     * 服务访问日志映射器：路由拓扑页的「入站流量」按 AppKey 聚合
     */
    private final com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper accessLogMapper;

    /**
     * AppKey 映射器：拓扑页入站节点回填名称 / 余额 / 配额（网关鉴权身份）
     */
    private final com.chua.starter.ai.support.mapper.SysAiAppKeyMapper appKeyMapper;

    /**
     * ONNX 供应商标识：与其余提供商一样是 {@code sys_account_channel} 表里的真实一行，
     * 由<strong>用户自己添加</strong>（落库时统一用该标识），
     * {@link com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer}
     * 只在该行存在时同步模型镜像，不再自动建行。
     */
    private static final String ONNX_PROVIDER_ID =
            com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer.ONNX_PROVIDER_ID;

    /**
     * Web 浏览器推理供应商标识：与 ONNX 同构的「用户自添加」单行供应商，
     * 平台固定为 {@code web}。模型行由用户在模型表单里登记 JS 路径
     * （{@code capabilities[0].js_path}），推理发生在浏览器端（前端动态加载
     * 该 JS 模块），后端只负责供应商/模型目录的管理，不参与对话路由。
     */
    private static final String WEB_PROVIDER_ID = "web";

    /**
     * GGUF 本地推理供应商标识：与 ONNX / Web 同构的「用户自添加」单行供应商，
     * 平台固定为 {@code gguf}。模型目录来自本地模型注册表（{@link ModelRegistry}，
     * 由 jitllm 的 GGUF 注册器集中登记常用/最新/多类型 GGUF 模型），权重文件由
     * 用户下载/放置到本地；目录只返回当前硬件可运行的模型
     * （{@link ModelHardwareFilter} 按显存/内存自动过滤，避免选中后 OOM/崩溃）。
     */
    private static final String GGUF_PROVIDER_ID = "gguf";

    /**
     * 渠道管理为「内置模型渠道」物化出来的 provider 行前缀。
     *
     * <p>渠道标识形如 {@code chat-duckduckgo}，落库时统一大写成
     * {@code CHAT-DUCKDUCKGO}；对应的 ChatClient SPI 扩展名是去掉前缀后的
     * {@code duckduckgo}。模型拉取与运行时解析都按同一口径还原。</p>
     */
    private static final String CHAT_CHANNEL_PREFIX = "chat-";

    /**
     * 判断供应商标识是否为 ONNX 本地推理供应商。
     *
     * @param providerId 供应商标识
     * @return true=ONNX 供应商
     */
    private static boolean isOnnxProvider(String providerId) {
        return com.chua.starter.ai.support.manage.service.AiChannelModelViewContributor.isOnnxProvider(providerId);
    }

    /**
     * 判断供应商标识是否为 GGUF 本地推理供应商。
     *
     * @param providerId 供应商标识
     * @return true=GGUF 供应商
     */
    private static boolean isGgufProvider(String providerId) {
        return providerId != null && GGUF_PROVIDER_ID.equalsIgnoreCase(providerId.trim());
    }

    /**
     * 判断平台标识是否属于 ONNX 本地推理。
     *
     * <p>前端选「ONNX 本地推理」模板后落的 platform 就是 onnx；这里用包含判断，
     * 与 {@link #isOnnxRow} / 模型拉取的平台分支同口径。</p>
     *
     * @param platform 平台标识
     * @return true=ONNX 平台
     */
    private static boolean isOnnxPlatform(String platform) {
        return com.chua.starter.ai.support.manage.service.AiChannelModelViewContributor.isOnnxPlatform(platform);
    }

    /**
     * 判断供应商行是否为 ONNX 供应商（按标识或平台判定）。
     *
     * @param provider 供应商行
     * @return true=ONNX 供应商
     */
    private static boolean isOnnxRow(SysAccountChannel provider) {
        return com.chua.starter.ai.support.manage.service.AiChannelModelViewContributor.isOnnxRow(provider);
    }

    /**
     * 判断供应商标识是否为 Web 浏览器推理供应商。
     *
     * @param providerId 供应商标识
     * @return true=Web 供应商
     */
    private static boolean isWebProvider(String providerId) {
        return com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebProvider(providerId);
    }

    /**
     * 判断平台标识是否属于 Web 浏览器推理。
     *
     * <p>前端选「浏览器推理（Web）」模板后落的 platform 就是 web；这里用精确比较
     * （忽略大小写），避免误伤名称里恰好带 web 字样的云端供应商。</p>
     *
     * @param platform 平台标识
     * @return true=Web 平台
     */
    private static boolean isWebPlatform(String platform) {
        return com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebPlatform(platform);
    }

    /**
     * 判断供应商行是否为 Web 浏览器推理供应商（按标识或平台判定）。
     *
     * @param provider 供应商行
     * @return true=Web 供应商
     */
    private static boolean isWebRow(SysAccountChannel provider) {
        return com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebRow(provider);
    }

    /**
     * 上游模型列表接口超时时间（秒）
     */
    private static final Duration UPSTREAM_TIMEOUT = Duration.ofSeconds(15);

    /** 渠道目录由账号模块统一读取，AI 仅消费探测结果。 */
    private final com.chua.starter.account.channel.service.AccountChannelModelDirectoryService channelModelDirectory;

    /**
     * uuidv7 格式正则：xxxxxxxx-xxxx-7xxx-xxxx-xxxxxxxxxxxx
     */
    private static final java.util.regex.Pattern UUID_V7_PATTERN = 
        java.util.regex.Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");


    /**
     * 余额自动回落时依次尝试的通用中转站实现（厂商官方与 OpenAI 官方由品牌/地址单独前置）。
     *
     * <p>只保留各站点普遍沿用的 OpenAI dashboard 计费接口（one-api / new-api / voapi 系通用）。
     * new-api 的 {@code /api/usage/token} 与 sub2api 的订阅接口不再无差别自动探测：
     * 自定义供应商先按站点指纹自动适配网关（见 {@link #relayCreditKinds}），认出后才把
     * 专属实现排到它前面；登记了平台名（platform=sub2api）或显式配置 credit_kind 的行不受此限。</p>
     *
     * <p>只在「上游不是厂商官方站点」时才进候选：官方站点上没有这个接口，
     * 拿官方 Key 去打只会 404。判定见 {@link #isOfficialSite(SysAccountChannel)}。</p>
     */
    private static final List<String> AUTO_CREDIT_KINDS = List.of("billing");

    // ==================== 提供者 ====================


    /**
     * 按模型名从服务商指标端点拉取指标快照，供模型新增/编辑页「自动获取」按钮回填表单。
     *
     * <p>返回可直接回填的字段集（Models.dev 等 indicator 的标准键，口径与价格同步一致）：</p>
     * <ul>
     *   <li>实体列键：family / knowledge / release_date / last_updated / modalities /
     *       open_weights / attachment / reasoning / tool_call / temperature_supported</li>
     *   <li>思考档位：reasoning_efforts（Models.dev reasoning_options 解析，如
     *       claude-opus-5 → [low,medium,high,xhigh,max]）</li>
     *   <li>常规：context_window_tokens / max_output_tokens / 价格</li>
     * </ul>
     *
     * <p>未收录该模型时 {@code found=false}，前端提示「该模型未被指标源收录」并保持表单不动。</p>
     *
     * @param providerId 提供者标识
     * @param model      模型名（query 参数）
     * @return 指标快照
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/models/metrics")
    public ApiResult<Map<String, Object>> recommendModelMetrics(
            @PathVariable("provider_id") String providerId,
            @RequestParam(value = "model", required = false) String model) {
        SysAccountChannel entity = requireProvider(providerId);
        Map<String, Object> out = new LinkedHashMap<>(8);
        if (model == null || model.isBlank()) {
            out.put("found", false);
            out.put("message", "模型名不能为空");
            return ApiResult.ok(out);
        }
        Map<String, Object> hit = findIndicatorMetrics(entity, model.trim());
        if (CollectionUtils.isEmpty(hit)) {
            out.put("found", false);
            out.put("message", "该模型未被指标源收录，可手动填写配置");
            return ApiResult.ok(out);
        }
        out.put("found", true);
        out.put("model", model.trim());
        // 只回传前端表单能消费的字段，避免整包指标泄漏
        for (String key : new String[]{
                "family", "knowledge", "release_date", "last_updated",
                "modalities", "open_weights", "attachment", "reasoning",
                "tool_call", "temperature_supported",
        }) {
            String indicatorKey = switch (key) {
                case "knowledge" -> "knowledge_cutoff";
                case "family" -> "model_family";
                case "tool_call" -> "function_calling";
                case "temperature_supported" -> "temperature";
                default -> key;
            };
            Object value = hit.get(indicatorKey);
            if (value != null) {
                out.put(key, value);
            }
        }
        out.put("reasoning_efforts", hit.get("reasoning_efforts"));
        out.put("context_window_tokens", hit.get("context_window_tokens"));
        out.put("max_output_tokens", hit.get("max_output_tokens"));
        out.put("price_input_per_musd", hit.get("price_input_per_musd"));
        out.put("price_output_per_musd", hit.get("price_output_per_musd"));
        return ApiResult.ok(out);
    }

    /**
     * 从服务商官方指标源同步价格 / 能力指标。
     *
     * <p>来源解析统一委托给
     * {@link com.chua.common.support.ai.chat.indicator.ChatClientIndicators}：
     * 优先使用服务商 {@code extra.metrics_url} 配置的端点；否则按平台路由到
     * OpenRouter / Pollinations / Vercel AI Gateway 官方目录或 Models.dev 聚合
     * （见各厂商的 {@code ChatClientIndicator} 实现）。同步结果同时写入
     * {@code sys_ai_model_metrics}（计费取价）与该服务商的
     * {@code sys_account_channel_model.metrics}（前端模型卡片立即刷新）。</p>
     *
     * @param providerId 提供者标识
     * @return 同步统计；无可用来源时 {@code supported=false}
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/models/sync-pricing")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> syncPricing(@PathVariable("provider_id") String providerId) {
        SysAccountChannel entity = requireProvider(providerId);
        ChatClientIndicator indicator = resolveIndicator(entity);
        if (indicator == null) {
            log.info("[SyncPricing] provider={} 无可用指标端点，跳过", providerId);
            Map<String, Object> empty = new LinkedHashMap<>(8);
            empty.put("supported", false);
            empty.put("updated", 0);
            empty.put("inserted", 0);
            empty.put("provider_models", 0);
            empty.put("source", null);
            empty.put("source_url", null);
            empty.put("pricing_url", ChatClientIndicators.officialPricingUrl(entity.getPlatform()));
            empty.put("models", 0);
            return ApiResult.ok(empty);
        }
        int modelsCount = indicator.modelMetrics() == null ? 0 : indicator.modelMetrics().size();
        SysAiModelMetricsService.SyncResult result =
                sysAiModelMetricsService.syncFromIndicator(indicator, providerId);
        Map<String, Object> out = new LinkedHashMap<>(12);
        out.put("supported", true);
        out.put("updated", result.getUpdated());
        out.put("inserted", result.getInserted());
        out.put("provider_models", result.getProviderModels());
        out.put("source", indicator.source());
        out.put("source_url", indicator.sourceUrl());
        out.put("pricing_url", ChatClientIndicators.officialPricingUrl(entity.getPlatform()));
        out.put("models", modelsCount);
        out.put("captured_at", indicator.capturedAt());
        return ApiResult.ok(out);
    }

    /**
     * 按服务商平台解析对应的 {@link ChatClientIndicator}。
     *
     * <p>使用统一的
     * {@link com.chua.common.support.ai.chat.indicator.ChatClientIndicators} 解析，
     * 与 {@code ChatClient.indicator()} 走同一套映射，避免前后端登记不一致。</p>
     *
     * @param entity 供应商行
     * @return indicator 实现或 空
     */
    private ChatClientIndicator resolveIndicator(SysAccountChannel entity) {
        return modelMetadataService.resolveIndicator(entity);
    }


    /**
     * 从 extra 中读取字符串值（extra 为 {@code null} 或键不存在时返回 {@code null}）。
     * @param Map<String 参数
     * @param extra 参数
     * @param key 字符串
     * @return 返回值
    */
    private static String extraString(Map<String, Object> extra, String key) {
        return com.chua.starter.ai.support.manage.service.AiChannelModelMetadataService.extraString(extra, key);
    }

    /**
    /**
     * 从 extra 的 {@code custom_headers} 字段提取附加请求头 Map；无则返回 {@code null}。
     * @param Map<String 参数
     * @param extra 参数
     * @return 返回值
    */
    private static Map<String, String> extractExtraHeaders(Map<String, Object> extra) {
        return com.chua.starter.ai.support.manage.service.AiChannelModelMetadataService.extractExtraHeaders(extra);
    }


    /**
     * 逐个测试 提供者 凭证中的每个 API Key（多 Key 有效标记）。
     *
     * <p>对 {@code credentials.api_keys} 中的每个 key 单独调用上游
     * {@code GET {base_url}/models}，返回每个 key 的连通性结果
     * （{@code ok} / {@code error}），供前端标记「哪个 Key 有效、哪个无效」。
     * 只读，不修改数据库。</p>
     *
     * @param providerId 提供者 标识
     * @return 每个 Key 的测试结果列表 + 汇总
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/test-keys")
    public ApiResult<Map<String, Object>> testProviderKeys(@PathVariable("provider_id") String providerId) {
        SysAccountChannel entity = requireProvider(providerId);
        Map<String, Object> credentials = entity.getCredentials();
        List<String> keys = extractAllKeys(credentials);
        List<Map<String, Object>> results = new ArrayList<>(8); // 密钥数量不可预估
        int okCount = 0;
        for (int i = 0; i < keys.size(); i++) {
            Map<String, Object> r = testSingleKey(entity.getPlatform(), entity.getBaseUrl(),
                    keys.get(i), UpstreamAuth.of(entity.getAuthScheme(), entity.getExtra()), entity.getProxy(), i);
            if (Boolean.TRUE.equals(r.get("ok"))) {
                okCount++;
            }
            results.add(r);
        }
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("provider_id", providerId);
        out.put("total", keys.size());
        out.put("ok_count", okCount);
        out.put("results", results);
        return ApiResult.ok(out);
    }

    /**
     * 余额历史点（前端迷你走势图取数；契约字段名保持 snake_case）。
     *
     * @param syncedAt 回源时间（毫秒）
     * @param keyMask  密钥掩码（不落明文）
     * @param ok       本次是否查到余额
     * @param remain   剩余余额
     * @param used     已用余额
     * @param currency 币种
     * @param source   命中的余额实现
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditHistoryPoint(@JsonProperty("synced_at") Long syncedAt,
                              @JsonProperty("key_mask") String keyMask,
                              Boolean ok, BigDecimal remain, BigDecimal used,
                              String currency, String source) {
    }

    /**
     * 分级告警档位配置（extra.credit_warn_levels 数组元素）。
     *
     * @param level         档位代码（warn/critical/urgent）
     * @param threshold     该档告警阈值（余额 ≤ 阈值触发）
     * @param channels      该档推送渠道（inbox/email/webhook；空 = 回落全局 credit_warn_channels）
     * @param cooldownHours 该档冷却时长（小时；null = 默认 {@link #CREDIT_WARN_COOLDOWN_MS}）
     */
    record CreditWarnLevel(String level, BigDecimal threshold, List<String> channels, Long cooldownHours) {
    }

    /**
     * 余额告警推送留痕行（{@code /credit/alerts} 的 alerts 元素）。
     *
     * @param type      推送类型（WARN=低量告警 / RECOVERY=恢复通知）
     * @param remain    推送时的剩余余额
     * @param threshold 推送时的告警阈值
     * @param receivers 接收人用户 ID（逗号分隔）
     * @param title     消息标题
     * @param content   消息摘要
     * @param channels  实际送达渠道（逗号分隔：inbox / email / webhook；多渠道送达记全部）
     * @param pushedAt  推送时间（epoch 毫秒）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditAlertLogItem(String type, Double remain, Double threshold, String receivers,
                              String title, String content, String channels,
                              @JsonProperty("pushed_at") Long pushedAt) {
    }

    /**
     * 余额告警推送留痕载荷（{@code /credit/alerts} 响应体）。
     *
     * @param providerId   供应商标识
     * @param total        返回的留痕条数
     * @param lastPushedAt 最近一次推送时间（epoch 毫秒；无记录为 null）
     * @param alerts       留痕列表（按推送时间倒序）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditAlertLogPayload(@JsonProperty("provider_id") String providerId, int total,
                                 @JsonProperty("last_pushed_at") Long lastPushedAt,
                                 List<CreditAlertLogItem> alerts) {
    }

    /**
     * 余额消耗归因·密钥维度行（{@code /credit/attribution} 的 keys 元素）。
     *
     * @param keyMask       密钥掩码（不落明文）
     * @param samples       窗口内成功读数条数
     * @param firstSyncedAt 期初读数时间（epoch 毫秒）
     * @param lastSyncedAt  期末读数时间（epoch 毫秒）
     * @param startRemain   期初剩余余额
     * @param endRemain     期末剩余余额
     * @param consumed      余额变化（期末-期初；负数=消耗，正数=充值）
     * @param usedDelta     已用余额变化（上游报了 used 才有）
     * @param currency      币种（取期末读数）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditKeyAttribution(@JsonProperty("key_mask") String keyMask, int samples,
                                @JsonProperty("first_synced_at") Long firstSyncedAt,
                                @JsonProperty("last_synced_at") Long lastSyncedAt,
                                @JsonProperty("start_remain") BigDecimal startRemain,
                                @JsonProperty("end_remain") BigDecimal endRemain,
                                BigDecimal consumed,
                                @JsonProperty("used_delta") BigDecimal usedDelta,
                                String currency) {
    }

    /**
     * 余额消耗归因·模型维度行（{@code /credit/attribution} 的 models 元素）。
     *
     * @param model            模型名
     * @param calls            调用次数
     * @param promptTokens     输入 token 合计
     * @param completionTokens 输出 token 合计
     * @param totalTokens      总 token 合计
     * @param cost             成本合计（元，4 位小数）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditModelAttribution(String model, long calls,
                                  @JsonProperty("prompt_tokens") long promptTokens,
                                  @JsonProperty("completion_tokens") long completionTokens,
                                  @JsonProperty("total_tokens") long totalTokens,
                                  double cost) {
    }

    /**
     * 余额消耗归因载荷（{@code /credit/attribution} 响应体）。
     *
     * @param providerId  供应商标识
     * @param days        统计窗口（天）
     * @param windowStart 窗口起点（epoch 毫秒）
     * @param keys        密钥维度归因（按消耗绝对值降序）
     * @param models      模型维度归因（按成本降序；渠道无模型清单时为空列表）
     * @param modelNote   模型维度口径说明（前端提示用）
     * @param providers   命中的用量服务商取值（透明展示用）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditAttributionPayload(@JsonProperty("provider_id") String providerId, int days,
                                    @JsonProperty("window_start") Long windowStart,
                                    List<CreditKeyAttribution> keys,
                                    List<CreditModelAttribution> models,
                                    @JsonProperty("model_note") String modelNote,
                                    List<String> providers) {
    }

    /**
     * 拆分余额密钥：支持多账号，换行 / 逗号 / 分号（含全角）分隔，保序去重去空。
     *
     * @param raw 页面保存的余额密钥原文
     * @return Key 列表
     */
    private static List<String> splitCreditKeys(String raw) {
        return AccountChannelCreditCredentialService.splitCreditKeys(raw);
    }

    /**
     * 解析参与余额查询的 Key。
     *
     * <p>只认显式配置的余额密钥（{@code extra.credit_key}），不再静默沿用渠道 API Key：
     * 沿用会让编辑页看不见真正查余额的 Key、无法删除，且同 Key 的新供应商会显示同一份
     * 余额。存量兼容：历史数据没配余额密钥（extra 里无该键）时，首次查询把渠道 API Key
     * 回填为显式余额密钥；页面清空余额密钥保存的是空串，与「历史未配置」可区分，
     * 删除后不会被再次回填。</p>
     *
     * @param entity 供应商行
     * @param extra  供应商扩展配置（回填成功后同步写入该 Map）
     * @return 参与查询的 Key；未配置时为空列表
     */
    private List<String> resolveCreditKeys(SysAccountChannel entity, Map<String, Object> extra) {
        return creditCredentialService.resolveCreditKeys(entity, extra);
    }

    /**
     * 参与余额查询的有效 Key：显式余额密钥优先；没有令牌但配齐了 AK/SK 时用占位 Key
     * （{@link #CREDIT_AKSK_KEY}）走签名链路，让火山 Billing / 百度财务 / 七牛 /
     * 阿里云 BSS 这类「账户级 AK/SK 签名」供应商不填余额密钥也能查余额。
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 参与查询的 Key；两者都没有时为空列表
     */
    private List<String> effectiveCreditKeys(SysAccountChannel entity, Map<String, Object> extra) {
        return creditCredentialService.effectiveCreditKeys(entity, extra);
    }

    /**
     * 是否配齐了 AK/SK 签名密钥（extra.credit_access_key 与 credit_secret_key 均非空）。
     *
     * <p>两者必须同时存在：签名类实现校验 AK 与 SK 成对，只填一个必然签名失败，
     * 不如视为未配置、维持「未配置余额密钥」的引导文案。</p>
     *
     * @param extra 供应商扩展配置
     * @return 是否配齐
     */
    private boolean hasCreditAkSk(Map<String, Object> extra) {
        return creditCredentialService.hasCreditAkSk(extra);
    }

    /**
     * 供应商的余额查询口径（由后端按实际支持情况固定，表单只读展示）。
     *
     * @param kind        主查询实现标识（运行时候选链首项）；无可用实现时为 null
     * @param label       主查询实现展示名；{@code kind} 为 null 时同 null
     * @param chain       运行时候选链（主实现 + 按尝试顺序的回落实现），与余额面板「已尝试」一致
     * @param chainLabels 候选链展示名，与 {@code chain} 一一对应
     * @param locked      是否为绑定厂商官方口径的 AK/SK 签名族（类型不可改，也不写 extra.credit_kind）
     * @param canLogin    是否可用「账号密码登录」截获令牌（候选链里有可登录实现，或已配 credit_login_url）
     * @param level       余额口径分级：official / openai / relay / manual / uncovered / none
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditKindSpec(String kind, String label, List<String> chain, List<String> chainLabels,
            Boolean locked, Boolean canLogin, String level) {
    }

    /**
     * 供应商的余额查询口径：返回后端实际会跑的候选链，供表单只读展示。
     *
     * <p>查询类型不是用户可选项：{@link #candidateKinds} 才是运行期唯一口径（显式配置优先，
     * 否则按厂商 / 地址 / 网关指纹自动排列）。表单据此显示「主类型 + 失败回落链」，
     * 用户不再自由选择，避免出现「显示自定义、实际跑自动链」的不一致。</p>
     *
     * <p>「账号密码登录」（{@link ProviderCreditLoginService#KIND}）是令牌来源而非查询实现，
     * 通过 {@code canLogin} 单独下发；只有候选链本身含 {@code custom}（即显式登录口径下
     * 配了 credit_url / credit_mapping）时它才会出现在链里。</p>
     *
     * <p>已保存的行按库里的平台 / 地址 / extra 计算；未保存的新行按用户正在填写的
     * 平台与上游地址计算（内存临时实体，不落库）。链为空时 {@code kind} 为 null，
     * 前端按「保存后确定」降级展示。</p>
     *
     * @param providerId 供应商标识（已保存的行）
     * @param baseUrl    上游地址（未保存的新行用）
     * @param platform   平台标识（未保存的新行用）
     * @param proxy      代理地址（未保存的新行用；自建网关的指纹探测也要走同一代理）
     * @return 固定的查询口径（主类型 + 回落链 + 登录可用性）
     */
    @Permission("admin")
    @GetMapping("/providers/credit-kinds")
    public ApiResult<CreditKindSpec> providerCreditKinds(
            @RequestParam(value = "provider_id", required = false) String providerId,
            @RequestParam(value = "base_url", required = false) String baseUrl,
            @RequestParam(value = "platform", required = false) String platform,
            @RequestParam(value = "proxy", required = false) String proxy) {
        SysAccountChannel entity;
        Map<String, Object> extra;
        if (providerId != null && !providerId.isBlank()) {
            entity = requireProvider(providerId.trim());
            extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        } else {
            entity = new SysAccountChannel();
            entity.setPlatform(platform == null ? null : platform.trim());
            entity.setBaseUrl(baseUrl == null ? null : baseUrl.trim());
            entity.setProxy(proxy == null || proxy.isBlank() ? null : proxy.trim());
            extra = new HashMap<>(4);
        }
        List<String> chain = new ArrayList<>(candidateKinds(entity, extra));
        List<String> chainLabels = new ArrayList<>(chain.size());
        for (String kind : chain) {
            chainLabels.add(creditKindLabel(kind));
        }
        String primary = chain.isEmpty() ? null : chain.get(0);
        // 账密登录仅当候选链里存在可登录 SPI（或已显式配置登录页）时可用
        boolean canLogin = findLoginUrl(entity, extra) != null;
        return ApiResult.ok(new CreditKindSpec(primary,
                primary == null ? null : creditKindLabel(primary),
                List.copyOf(chain), List.copyOf(chainLabels),
                isCreditKindLockedProvider(entity), canLogin, creditLevel(entity, extra)));
    }

    /**
     * 余额实现标识的展示名（与余额面板 KIND_LABELS 同一口径）。
     *
     * @param kind 实现标识
     * @return 展示名；未登记的标识原样返回
     */
    private String creditKindLabel(String kind) {
        return switch (kind) {
            case "host" -> "厂商官方";
            case "registry" -> "厂商官方";
            case "custom" -> "自定义";
            case CreditQueries.KIND_EXPRESSION -> "自定义口径";
            case "openai" -> "OpenAI 官方";
            case "billing" -> "OpenAI 兼容计费";
            case "deepseek" -> "DeepSeek 门户余额";
            case "opencode" -> "OpenCode 官方用量";
            case "opencode-console" -> "OpenCode 控制台余额";
            case "volc-plan" -> "火山方舟订阅聚合";
            case "agnes" -> "Agnes 官方";
            case "sensenova" -> "SenseNova 官方";
            case "shusheng" -> "书生·端砚";
            case "sub2api" -> "sub2api 订阅";
            case "minimax-platform" -> "MiniMax 平台余额";
            case "modelscope" -> "魔搭限流配额";
            case "zai" -> "z.ai 官方";
            case "openrouter" -> "OpenRouter 官方";
            case "ppio" -> "PPIO 派欧云官方";
            case "anthropic" -> "Anthropic 控制台余额";
            case "xai" -> "xAI 管理接口余额";
            case "new-api" -> "new-api 站点额度";
            case "moss" -> "Moss 门户余额";
            case "100milionseek" -> "100milionseek 每日配额";
            case "tokenrhythm" -> "基元律动余额";
            case "qianfan" -> "百度千帆控制台余额";
            case "copilot" -> "GitHub Copilot 配额";
            default -> kind;
        };
    }

    /**
     * 供应商余额与用量（只读）。
     *
     * <p>把一个供应商的每个 Key 当成一次独立的余额读数：Key 即令牌（或
     * {@code extra.credit_key} 余额专用密钥），地址取供应商的上游地址（或
     * {@code extra.credit_url}），查询实现由 {@code extra.credit_kind} 指定；
     * 没指定时按「厂商官方 → OpenAI 官方 → OpenAI 兼容计费 → Moss 非官方」
     * 依次回落，第一条查到数的实现胜出。余额口径完全复用 {@link CreditQueries}
     * （与渠道管理页同一套 SPI），本接口只负责把 N 个 Key 的读数收成一份可直接渲染的
     * 结构，不承载任何厂商特有的字段解析。</p>
     *
     * <p>失败不抛异常：单个 Key 查不到只在该行写 {@code error}，页面照常有数据可看。
     * 汇总余额只累加与第一条成功读数同币种的行，避免 USD 与 CNY 直接相加。</p>
     *
     * <p>余额密钥支持多账号（换行 / 逗号 / 分号分隔），逐 Key 查询后分别展示并汇总；
     * 读数带 5 分钟缓存（{@code refresh=true} 强制回源），命中时响应多出
     * {@code cached / cached_at / age_seconds} 三个字段。失败读数不进缓存：
     * 全部 Key 都查失败只代表当下（上游抖动 / 配置未就绪），缓存或回放它会让面板
     * 首刷吃到上一轮的陈旧错误，因此只有至少一个 Key 成功的结果才可缓存复用。</p>
     *
     * @param providerId 供应商标识
     * @param refresh    跳过缓存强制回源
     * @return { provider_id, url, kind, ok, currency, total:{remain,used,total}, keys:[...] }
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credit")
    public ApiResult<CreditPanelPayload> providerCredit(@PathVariable("provider_id") String providerId,
            @RequestParam(value = "refresh", required = false, defaultValue = "false") boolean refresh) {
        SysAccountChannel entity = requireProvider(providerId);
        return creditReadService.providerCredit(providerId, entity, refresh, this::evaluateCreditWarn);
    }

    /**
     * 余额低量告警：支持分级阈值（extra.credit_warn_levels：警告/严重/危急三档，
     * 每档可配阈值、推送渠道组合与冷却时长），未配分级时回落旧口径
     * （extra.credit_warn_threshold 单档）。余额命中最重档、连续
     * {@link #CREDIT_WARN_STREAK} 轮且配置了告警接收目标时，按该档渠道分发告警
     * （站内信 / 邮件 / Webhook，进程内分档冷却防重复）；余额较上次推送升档
     * （升级）时无视该档冷却立即推送；余额回升到最低档阈值之上后补一条恢复通知。
     *
     * <p>只在实时回源路径调用；判定结果无论是否触发都随载荷返回，
     * 前端据此在余额面板展示「已低于告警阈值」及命中档位。全部 Key 都没查到
     * 读数时不告警也不计轮——占位空值不代表真实余额，既不算低也不算恢复。</p>
     *
     * @param entity 渠道（供应商标识与名称来源）
     * @param extra  供应商扩展配置（credit_warn_levels / credit_warn_threshold / credit_warn_receivers 等）
     * @param anyOk  本次是否至少一个 Key 查到读数
     * @param total  汇总余额
     * @return 告警信息（阈值配置全缺时返回 null）
     */
    private CreditWarn evaluateCreditWarn(SysAccountChannel entity, Map<String, Object> extra,
                                          boolean anyOk, CreditTotal total) {
        String providerId = entity.getProviderId();
        List<CreditWarnLevel> levels = creditWarnLevels(extra.get("credit_warn_levels"));
        if (levels.isEmpty()) {
            // 未配分级：回落旧口径——extra.credit_warn_threshold 单档（渠道/冷却走全局配置）
            BigDecimal legacy = decimalOf(extra.get("credit_warn_threshold"));
            if (legacy == null) {
                // 阈值配置被移除：清掉去抖、冷却与恢复登记，避免残留旧判定
                creditWarnLowStreak.remove(providerId);
                creditWarnAlertOpen.remove(providerId);
                creditWarnLastLevel.remove(providerId);
                return null;
            }
            levels = List.of(new CreditWarnLevel(CREDIT_LEVEL_WARN, legacy, List.of(), null));
        }
        BigDecimal mildest = levels.get(0).threshold();
        BigDecimal remain = anyOk && total != null ? total.remain() : null;
        // 命中最重档：档位已按阈值降序排列，从最重往最轻找第一个「余额 ≤ 阈值」的档
        CreditWarnLevel hit = null;
        if (remain != null) {
            for (int i = levels.size() - 1; i >= 0; i--) {
                if (remain.compareTo(levels.get(i).threshold()) <= 0) {
                    hit = levels.get(i);
                    break;
                }
            }
        }
        CreditWarn warn = new CreditWarn(hit != null ? hit.threshold() : mildest, remain,
                hit != null, hit == null ? null : hit.level());
        if (remain == null) {
            // 本轮读数未知：不累计去抖轮数，也不当「已恢复」
            return warn;
        }
        if (hit != null) {
            // 低于最低档阈值：连续达到 CREDIT_WARN_STREAK 轮才推送（单轮波动不告警）
            int streak = creditWarnLowStreak.merge(providerId, 1, Integer::sum);
            if (streak < CREDIT_WARN_STREAK) {
                log.debug("[credit] 供应商 {} 余额 {} 已低于阈值 {}（连续 {} 轮，未达 {} 轮，暂不推送）",
                        providerId, remain.toPlainString(), mildest.toPlainString(), streak, CREDIT_WARN_STREAK);
                return warn;
            }
            List<Integer> receivers = creditWarnReceivers(extra.get("credit_warn_receivers"));
            if (!creditWarnHasTarget(extra, hit, receivers)) {
                log.debug("[credit] 供应商 {} 余额 {} 已低于{}阈值 {}，该档未配置任何告警接收渠道，跳过推送",
                        providerId, remain.toPlainString(), creditLevelLabel(hit.level()),
                        hit.threshold().toPlainString());
                return warn;
            }
            long now = System.currentTimeMillis();
            long cooldownMs = hit.cooldownHours() != null
                    ? hit.cooldownHours() * 60L * 60L * 1000L
                    : CREDIT_WARN_COOLDOWN_MS;
            // 升级放行：本次命中档比上次实际推送的档更重时，无视冷却立即推送（升级不等冷却）
            String lastLevel = creditWarnLastLevel.get(providerId);
            boolean escalate = lastLevel != null && creditLevelRank(hit.level()) > creditLevelRank(lastLevel);
            Long last = creditWarnLastSent.get(providerId + "|" + hit.level());
            if (!escalate && last != null && now - last < cooldownMs) {
                return warn;
            }
            if (escalate) {
                log.info("[credit] 供应商 {} 余额告警升级：{} → {}，无视冷却立即推送",
                        providerId, creditLevelLabel(lastLevel), creditLevelLabel(hit.level()));
            }
            if (broadcastCreditWarn(entity, remain, hit, extra, receivers)) {
                creditWarnLastSent.put(providerId + "|" + hit.level(), now);
                creditWarnLastLevel.put(providerId, hit.level());
                // 已推送告警且尚未恢复：回升过最低档阈值时补一条恢复通知
                creditWarnAlertOpen.add(providerId);
            }
            return warn;
        }
        // 回升过最低档阈值：若之前推送过低量告警且尚未发过恢复通知，补一条恢复通知收尾
        creditWarnLowStreak.remove(providerId);
        String lastLevel = creditWarnLastLevel.get(providerId);
        if (creditWarnAlertOpen.remove(providerId)) {
            List<Integer> receivers = creditWarnReceivers(extra.get("credit_warn_receivers"));
            // 恢复通知走上次实际推送档的渠道组合（该档已删/未配渠道时回落全局配置）
            CreditWarnLevel lastCfg = lastLevel == null ? null
                    : levels.stream().filter(l -> l.level().equals(lastLevel)).findFirst().orElse(null);
            if (!creditWarnHasTarget(extra, lastCfg, receivers)) {
                log.debug("[credit] 供应商 {} 余额 {} 已回升过阈值 {}，未配置任何告警接收渠道，跳过恢复通知",
                        providerId, remain.toPlainString(), mildest.toPlainString());
                return warn;
            }
            if (!broadcastCreditRecovery(entity, remain, mildest, lastCfg, extra, receivers)) {
                // 恢复通知投递失败：保留登记，下次实时回源重试
                creditWarnAlertOpen.add(providerId);
            } else {
                creditWarnLastLevel.remove(providerId);
            }
        }
        return warn;
    }

    /**
     * 余额低量告警投递：按命中档位组织标题与文案，按该档渠道组合分发
     * （站内信 / 邮件 / Webhook）。
     *
     * <p>任一渠道投递成功即算成功并留痕（记录实际送达的渠道）；
     * 全部失败才不登记冷却——下次实时回源会重试。</p>
     *
     * @return 是否至少一个渠道投递成功
     */
    private boolean broadcastCreditWarn(SysAccountChannel entity, BigDecimal remain, CreditWarnLevel level,
                                        Map<String, Object> extra, List<Integer> receivers) {
        String label = creditLevelLabel(level.level());
        String title = "供应商余额低量告警（" + label + "）";
        String content = "供应商「" + entity.getName() + "」(" + entity.getProviderId()
                + ") 当前余额 " + remain.toPlainString() + "，已达到" + label + "档告警阈值 "
                + level.threshold().toPlainString() + "，请及时充值或调整阈值。";
        return dispatchCreditAlert(entity, SysAiProviderCreditAlertLog.TYPE_WARN,
                remain, level.threshold(), receivers, creditDispatchChannels(extra, level), extra, title, content);
    }

    /**
     * 余额恢复通知投递：余额从「低于阈值」回升到最低档阈值之上时，按告警同款渠道配置
     * 补一条恢复通知收尾，让接收人知道该供应商余额已恢复、上次告警可以不处理了。
     *
     * @return 是否至少一个渠道投递成功
     */
    private boolean broadcastCreditRecovery(SysAccountChannel entity, BigDecimal remain, BigDecimal threshold,
                                            CreditWarnLevel lastLevel, Map<String, Object> extra, List<Integer> receivers) {
        String title = "供应商余额恢复通知";
        String content = "供应商「" + entity.getName() + "」(" + entity.getProviderId()
                + ") 当前余额 " + remain.toPlainString() + "，已回升至告警阈值 " + threshold.toPlainString()
                + " 之上。";
        return dispatchCreditAlert(entity, SysAiProviderCreditAlertLog.TYPE_RECOVERY,
                remain, threshold, receivers, creditDispatchChannels(extra, lastLevel), extra, title, content);
    }

    /**
     * 余额告警推送留痕：投递成功后把「谁、什么时候、以什么余额/阈值、
     * 推给了谁、走了哪些渠道、推了什么」落一行到 {@code sys_ai_provider_credit_alert_log}。
     * 留痕失败只记日志：不影响已完成的投递，也不打断告警主链路。
     */
    private void recordCreditAlert(SysAccountChannel entity, String type, BigDecimal remain, BigDecimal threshold,
                                   List<Integer> receivers, String title, String content, String channels) {
        try {
            SysAiProviderCreditAlertLog row = new SysAiProviderCreditAlertLog();
            row.setProviderId(entity.getProviderId());
            row.setType(type);
            row.setRemain(remain == null ? null : remain.doubleValue());
            row.setThreshold(threshold == null ? null : threshold.doubleValue());
            row.setReceivers(receivers.stream().map(String::valueOf).collect(Collectors.joining(",")));
            row.setChannels(channels);
            row.setTitle(title);
            row.setContent(content);
            long now = System.currentTimeMillis();
            row.setPushedAt(now);
            row.setCreateTime(now);
            if (providerCreditAlertLogService.record(row)) {
                log.debug("[credit] 余额告警留痕完成 provider={} type={}", entity.getProviderId(), type);
            }
        } catch (Exception ex) {
            log.warn("[credit] 余额告警留痕失败 provider={} type={} err={}",
                    entity.getProviderId(), type, ex.getMessage());
        }
    }

    /**
     * 按给定渠道清单分发一条余额告警 / 恢复通知。
     *
     * <p>渠道清单由调用方按档位解析（{@link #creditDispatchChannels}）；
     * 逐个渠道投递，任一成功即算成功。实际送达的渠道写入留痕的 channels 列；
     * 全部失败返回 false，由调用方保留登记、下次实时回源重试。</p>
     *
     * @return 是否至少一个渠道投递成功
     */
    private boolean dispatchCreditAlert(SysAccountChannel entity, String type, BigDecimal remain, BigDecimal threshold,
                                        List<Integer> receivers, List<String> channels, Map<String, Object> extra,
                                        String title, String content) {
        List<String> emails = creditWarnEmails(extra.get("credit_warn_emails"));
        String webhook = creditWarnWebhook(extra.get("credit_warn_webhook"));
        List<String> delivered = new ArrayList<>(channels.size());
        for (String channel : channels) {
            boolean ok = switch (channel) {
                case "inbox" -> deliverCreditInbox(type, title, content, receivers);
                case "email" -> deliverCreditEmails(title, content, emails);
                case "webhook" -> deliverCreditWebhook(title, content, webhook);
                default -> false;
            };
            if (ok) {
                delivered.add(channel);
            }
        }
        if (delivered.isEmpty()) {
            return false;
        }
        // 投递成功才留痕：失败不写，留痕只记真实发出去的推送（channels = 实际送达渠道）
        recordCreditAlert(entity, type, remain, threshold, receivers, title, content,
                String.join(",", delivered));
        return true;
    }

    /**
     * 站内信渠道：写一条消息到消息中心（sys_message），登录后在消息中心可见。
     *
     * <p>复用平台既有消息中心（通过 common-starter 的
     * {@link StationMessageSender#broadcast} 契约）。消息中心服务拿不到（宿主未接该依赖）、
     * 未配置接收人或写库失败都只记日志并返回 false。</p>
     */
    private boolean deliverCreditInbox(String type, String title, String content, List<Integer> receivers) {
        if (receivers == null || receivers.isEmpty()) {
            log.debug("[credit] 站内信渠道未配置接收人，跳过");
            return false;
        }
        StationMessageSender sender = stationMessageSenderProvider.getIfAvailable();
        if (sender == null) {
            log.debug("[credit] 宿主未接入消息中心，站内信渠道跳过");
            return false;
        }
        boolean warn = SysAiProviderCreditAlertLog.TYPE_WARN.equals(type);
        StationMessage message = new StationMessage(title, content, warn ? "warning" : "info",
                warn ? "high" : "normal", "PLATFORM", 0, "模型管理");
        try {
            ReturnResult<Integer> result = sender.broadcast(message, receivers);
            boolean ok = result != null && result.isOk();
            if (ok) {
                log.info("[credit] 余额告警站内信已推送 receivers={}", receivers.size());
            } else {
                log.warn("[credit] 余额告警站内信写入消息中心失败 msg={}",
                        result == null ? "无返回" : result.getMsg());
            }
            return ok;
        } catch (Exception ex) {
            log.warn("[credit] 余额告警站内信写入消息中心异常 err={}", ex.getMessage());
            return false;
        }
    }

    /**
     * 邮件渠道：给 extra.credit_warn_emails 里的地址发通知邮件。
     *
     * <p>复用 common-starter 的 {@link MailService}（宿主接了 spring.mail.* 才有真实能力）。
     * 先用 Environment 判定 spring.mail.host 是否真的配置了——本地 Mock 的
     * JavaMailSender 会让 MailService 存在但发不出信，这里拦掉避免「假成功」污染留痕。
     * 任一地址发送成功即算成功；全部失败返回 false。</p>
     */
    private boolean deliverCreditEmails(String title, String content, List<String> emails) {
        if (CollectionUtils.isEmpty(emails)) {
            log.debug("[credit] 邮件渠道未配置收件邮箱，跳过");
            return false;
        }
        MailService service = mailServiceProvider.getIfAvailable();
        if (service == null) {
            log.debug("[credit] 宿主未接入邮件服务，邮件渠道跳过");
            return false;
        }
        if (!environment.containsProperty("spring.mail.host")) {
            log.debug("[credit] 宿主未配置 spring.mail.host，邮件渠道跳过");
            return false;
        }
        boolean any = false;
        for (String to : emails) {
            try {
                String html = "<p>" + content.replace("&", "&amp;")
                        .replace("<", "&lt;").replace(">", "&gt;") + "</p>";
                ReturnResult<Void> result = service.sendNoticeMail(to, title, html);
                if (result != null && result.isOk()) {
                    any = true;
                } else {
                    log.warn("[credit] 余额告警邮件发送失败 to={} msg={}",
                            to, result == null ? "无返回" : result.getMsg());
                }
            } catch (Exception ex) {
                log.warn("[credit] 余额告警邮件发送异常 to={} err={}", to, ex.getMessage());
            }
        }
        return any;
    }

    /**
     * Webhook 渠道：向 extra.credit_warn_webhook 的机器人地址 POST 一条卡片消息。
     *
     * <p>按地址主机自动适配卡片格式（见 {@link #creditWebhookBody}）。10 秒超时，
     * 2xx 视为成功；失败只记日志，不打断其它渠道。</p>
     */
    private boolean deliverCreditWebhook(String title, String content, String webhook) {
        if (webhook == null || webhook.isBlank()) {
            log.debug("[credit] Webhook 渠道未配置地址，跳过");
            return false;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(webhook))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(creditWebhookBody(webhook, title, content),
                            StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient(null).send(request, HttpResponse.BodyHandlers.ofString());
            boolean ok = response.statusCode() >= 200 && response.statusCode() < 300;
            if (ok) {
                log.info("[credit] 余额告警 Webhook 已推送 status={}", response.statusCode());
            } else {
                log.warn("[credit] 余额告警 Webhook 投递失败 status={} body={}",
                        response.statusCode(), response.body());
            }
            return ok;
        } catch (Exception ex) {
            log.warn("[credit] 余额告警 Webhook 投递异常 err={}", ex.getMessage());
            return false;
        }
    }

    /**
     * 组装机器人 Webhook 卡片报文，按地址主机适配三种常见格式：
     * 飞书（open.feishu.cn）走 {@code msg_type/text}；企业微信（qyapi.weixin.qq.com）
     * 走 {@code msgtype/markdown}；其余（含钉钉 oapi.dingtalk.com 与自建机器人）
     * 走钉钉的 {@code msgtype/markdown}（带 title，@真人时需要）。
     */
    private String creditWebhookBody(String webhook, String title, String content) {
        URI uri = URI.create(webhook);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String text = "**" + title + "**\n\n" + content;
        Map<String, Object> body = new LinkedHashMap<>();
        if (host.contains("feishu") || host.contains("larksuite")) {
            body.put("msg_type", "text");
            body.put("content", Map.of("text", title + "\n" + content));
        } else if (host.contains("qyapi.weixin.qq.com") || host.contains("weixin") || host.contains("wecom")) {
            body.put("msgtype", "markdown");
            body.put("markdown", Map.of("content", text));
        } else {
            body.put("msgtype", "markdown");
            Map<String, Object> markdown = new LinkedHashMap<>();
            markdown.put("title", title);
            markdown.put("text", text);
            body.put("markdown", markdown);
        }
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            // 理论不可达（纯 Map 序列化）；兜底成最小文本报文
            return "{\"msg_type\":\"text\",\"content\":{\"text\":\"" + title + "\"}}";
        }
    }

    /**
     * 是否配置了至少一个可投递的告警目标：档位未显式配渠道时维持旧口径
     * （回落全局 credit_warn_channels；连全局也未配则只看站内信接收人）；
     * 配了渠道则按渠道检查各自的收件配置（接收人 / 邮箱 / Webhook 地址）。
     */
    private boolean creditWarnHasTarget(Map<String, Object> extra, CreditWarnLevel level, List<Integer> receivers) {
        List<String> channels = creditDispatchChannels(extra, level);
        if (channels.isEmpty()) {
            return !receivers.isEmpty();
        }
        if (channels.contains("inbox") && !receivers.isEmpty()) {
            return true;
        }
        if (channels.contains("email") && !creditWarnEmails(extra.get("credit_warn_emails")).isEmpty()) {
            return true;
        }
        return channels.contains("webhook") && creditWarnWebhook(extra.get("credit_warn_webhook")) != null;
    }

    /**
     * 解析分级告警档位：extra.credit_warn_levels 为 JSON 数组，元素
     * {@code {level, threshold, channels, cooldown_hours}}；level 只认
     * warn / critical / urgent，threshold 非负数字，channels 复用全局渠道解析，
     * cooldown_hours 为正整数小时。不合法项跳过并记日志。
     *
     * <p>返回按阈值降序（最轻档在前）的清单；原样为空 / 解析全失败时返回空清单，
     * 调用方据此回落旧的单阈值口径。</p>
     */
    private List<CreditWarnLevel> creditWarnLevels(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<CreditWarnLevel> levels = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object levelRaw = map.get("level");
            String level = levelRaw == null ? "" : String.valueOf(levelRaw).trim().toLowerCase();
            if (!CREDIT_LEVEL_WARN.equals(level) && !CREDIT_LEVEL_CRITICAL.equals(level)
                    && !CREDIT_LEVEL_URGENT.equals(level)) {
                log.debug("[credit] 分级告警档位不识别，跳过：{}", levelRaw);
                continue;
            }
            BigDecimal threshold = decimalOf(map.get("threshold"));
            if (threshold == null || threshold.signum() < 0) {
                log.debug("[credit] 分级告警档位 {} 阈值无效，跳过", level);
                continue;
            }
            List<String> channels = creditWarnChannels(map.get("channels"));
            Long cooldownHours = creditCooldownHours(map.get("cooldown_hours"));
            levels.add(new CreditWarnLevel(level, threshold, channels, cooldownHours));
        }
        levels.sort(Comparator.comparing(CreditWarnLevel::threshold).reversed());
        return levels;
    }

    /**
     * 档位冷却时长（小时）：正数字 / 数字字符串均可，非法或缺省返回 null（用默认冷却）。
     */
    private static Long creditCooldownHours(Object raw) {
        if (raw instanceof Number number) {
            return number.doubleValue() > 0 ? number.longValue() : null;
        }
        String text = raw == null ? "" : String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            long value = Long.parseLong(text);
            return value > 0 ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 档位实际投递渠道：档位配了渠道用档位的；未配回落全局 credit_warn_channels；
     * 连全局也没有时默认站内信（兼容既有行为）。
     */
    private List<String> creditDispatchChannels(Map<String, Object> extra, CreditWarnLevel level) {
        if (level != null && level.channels() != null && !level.channels().isEmpty()) {
            return level.channels();
        }
        List<String> channels = creditWarnChannels(extra.get("credit_warn_channels"));
        return channels.isEmpty() ? List.of("inbox") : channels;
    }

    /** 档位严重度排序：warn=0 < critical=1 < urgent=2（升级判定用） */
    private static int creditLevelRank(String level) {
        if (CREDIT_LEVEL_URGENT.equals(level)) {
            return 2;
        }
        return CREDIT_LEVEL_CRITICAL.equals(level) ? 1 : 0;
    }

    /** 档位中文名（标题 / 文案 / 日志用） */
    private static String creditLevelLabel(String level) {
        if (CREDIT_LEVEL_URGENT.equals(level)) {
            return "危急";
        }
        return CREDIT_LEVEL_CRITICAL.equals(level) ? "严重" : "警告";
    }

    /**
     * 解析告警渠道清单：extra.credit_warn_channels 兼容 JSON 数组与逗号分隔文本，
     * 仅认 inbox / email / webhook；未识别项跳过并记日志。
     */
    private static List<String> creditWarnChannels(Object raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        if (raw instanceof Collection<?> values) {
            for (Object item : values) {
                if (item != null) {
                    tokens.add(String.valueOf(item).trim());
                }
            }
        } else {
            for (String part : String.valueOf(raw).split("[,，;；\\s]+")) {
                tokens.add(part.trim());
            }
        }
        List<String> channels = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            String channel = token.toLowerCase(Locale.ROOT);
            if (channel.isEmpty()) {
                continue;
            }
            if (!channel.equals("inbox") && !channel.equals("email") && !channel.equals("webhook")) {
                log.warn("[credit] 余额告警渠道未识别，已跳过: {}", token);
                continue;
            }
            if (!channels.contains(channel)) {
                channels.add(channel);
            }
        }
        return channels;
    }

    /**
     * 解析邮件收件人：extra.credit_warn_emails 兼容 JSON 数组与逗号分隔文本；
     * 不含 @ 或 . 的项跳过并记日志。
     */
    private static List<String> creditWarnEmails(Object raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        if (raw instanceof Collection<?> values) {
            for (Object item : values) {
                if (item != null) {
                    tokens.add(String.valueOf(item).trim());
                }
            }
        } else {
            for (String part : String.valueOf(raw).split("[,，;；\\s]+")) {
                tokens.add(part.trim());
            }
        }
        List<String> emails = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (!token.contains("@") || !token.contains(".")) {
                log.warn("[credit] 余额告警邮件收件人不是邮箱地址，已跳过: {}", token);
                continue;
            }
            if (!emails.contains(token)) {
                emails.add(token);
            }
        }
        return emails;
    }

    /**
     * 解析 Webhook 地址：extra.credit_warn_webhook 必须是 http(s) 地址，否则返回 null。
     */
    private static String creditWarnWebhook(Object raw) {
        if (raw == null) {
            return null;
        }
        String url = String.valueOf(raw).trim();
        if (url.isEmpty()) {
            return null;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            log.warn("[credit] 余额告警 Webhook 地址必须是 http(s) URL，已忽略: {}", url);
            return null;
        }
        return url;
    }

    /**
     * 解析告警接收人为用户 ID 列表：extra.credit_warn_receivers 兼容 JSON 数组
     * （数字 / 字符串）与逗号分隔文本；非正整数项跳过并记日志。
     */
    private static List<Integer> creditWarnReceivers(Object raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        if (raw instanceof Collection<?> values) {
            for (Object item : values) {
                if (item != null) {
                    tokens.add(String.valueOf(item).trim());
                }
            }
        } else {
            for (String part : String.valueOf(raw).split("[,，;；\\s]+")) {
                tokens.add(part.trim());
            }
        }
        List<Integer> ids = new ArrayList<>();
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            try {
                int id = Integer.parseInt(token);
                if (id > 0 && !ids.contains(id)) {
                    ids.add(id);
                }
            } catch (NumberFormatException ex) {
                log.warn("[credit] 余额告警接收人不是用户 ID，已跳过: {}", token);
            }
        }
        return ids;
    }

    /**
     * 宽松转 BigDecimal：数字 / 数字字符串均可，失败返回 null（告警配置不参与严格校验）。
     */
    private static BigDecimal decimalOf(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof BigDecimal value) {
            return value;
        }
        if (raw instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue());
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 余额历史（前端迷你走势图取数）。
     *
     * <p>每次余额回源（手动刷新 / 时间轮定时刷新）都会向
     * {@code sys_ai_provider_credit_history} 追加逐 Key 读数；本端点按时间升序
     * 返回最近 {@code days} 天的记录，前端按回源时间聚合后画走势。历史是
     * 展示数据，查不到返回空列表，不报错。</p>
     *
     * @param providerId 供应商标识
     * @param days       拉取最近几天（夹取 1~90，默认 7）
     * @param limit      最多返回行数（夹取 1~2000，默认 500）
     * @return 历史点（时间升序；无记录为空列表）
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credit/history")
    public ApiResult<List<CreditHistoryPoint>> providerCreditHistory(
            @PathVariable("provider_id") String providerId,
            @RequestParam(value = "days", required = false, defaultValue = "7") int days,
            @RequestParam(value = "limit", required = false, defaultValue = "500") int limit) {
        int window = Math.max(1, Math.min(90, days));
        int cap = Math.max(1, Math.min(2000, limit));
        long since = System.currentTimeMillis() - window * 24L * 60L * 60L * 1000L;
        List<SysAiProviderCreditHistory> rows =
                providerCreditSnapshotService.listHistory(providerId, since, cap);
        List<CreditHistoryPoint> points = new ArrayList<>(rows.size());
        for (SysAiProviderCreditHistory row : rows) {
            points.add(new CreditHistoryPoint(row.getSyncedAt(), row.getKeyMask(), row.getOk(),
                    row.getRemain() == null ? null : BigDecimal.valueOf(row.getRemain()),
                    row.getUsed() == null ? null : BigDecimal.valueOf(row.getUsed()),
                    row.getCurrency(), row.getSource()));
        }
        return ApiResult.ok(points);
    }

    /**
     * 余额告警推送留痕（最近几次推送记录 + 上次推送时间）。
     *
     * <p>低量告警 / 恢复通知经消息中心投递<b>成功</b>后各留一行；本端点按
     * 推送时间倒序返回最近记录，余额面板的告警设置浮层据此展示
     * 「上次推送时间」。没推送过返回空列表与 null 上次时间，不报错。</p>
     *
     * @param providerId 供应商标识
     * @param limit      最多返回条数（夹取 1~100，默认 20）
     * @return 留痕载荷（alerts 按推送时间倒序）
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credit/alerts")
    public ApiResult<CreditAlertLogPayload> providerCreditAlerts(
            @PathVariable("provider_id") String providerId,
            @RequestParam(value = "limit", required = false, defaultValue = "20") int limit) {
        requireProvider(providerId);
        int cap = Math.max(1, Math.min(100, limit));
        List<SysAiProviderCreditAlertLog> rows = providerCreditAlertLogService.recent(providerId, cap);
        List<CreditAlertLogItem> items = new ArrayList<>(rows.size());
        Long lastPushedAt = null;
        for (SysAiProviderCreditAlertLog row : rows) {
            if (row.getPushedAt() != null && (lastPushedAt == null || row.getPushedAt() > lastPushedAt)) {
                lastPushedAt = row.getPushedAt();
            }
            items.add(new CreditAlertLogItem(row.getType(), row.getRemain(), row.getThreshold(),
                    row.getReceivers(), row.getTitle(), row.getContent(), row.getChannels(), row.getPushedAt()));
        }
        return ApiResult.ok(new CreditAlertLogPayload(providerId, items.size(), lastPushedAt, items));
    }

    /**
     * 余额消耗归因：这个渠道的钱花在哪。
     *
     * <p>两个维度回答「余额消耗归因」：</p>
     * <ul>
     *   <li><b>按密钥</b>：{@code sys_ai_provider_credit_history} 窗口内每个 Key 的
     *       最早 / 最新两条成功读数做差——余额下降即消耗、上升即充值。读数本来就
     *       是逐 Key 采的，这是密钥维度的精确归因。</li>
     *   <li><b>按模型</b>：{@code sys_ai_usage_daily} 窗口内按模型聚合调用数 /
     *       token / 成本，只统计落在本渠道模型清单（{@code AccountChannelModelService}
     *       查询接口）内的模型。用量表没有渠道维度列，同名模型被多个渠道共用时
     *       无法进一步拆分——这是模型维度的口径边界，随载荷带 {@code model_note} 说明。</li>
     * </ul>
     *
     * <p>纯只读统计：不回源上游、不写任何表；查不到返回空列表，不报错。</p>
     *
     * @param providerId 供应商标识
     * @param days       统计窗口（天，夹取 1~90，默认 7）
     * @return 归因载荷（keys 按消耗绝对值降序、models 按成本降序）
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credit/attribution")
    public ApiResult<CreditAttributionPayload> providerCreditAttribution(
            @PathVariable("provider_id") String providerId,
            @RequestParam(value = "days", required = false, defaultValue = "7") int days) {
        requireProvider(providerId);
        int window = Math.max(1, Math.min(90, days));
        long since = System.currentTimeMillis() - window * 24L * 60L * 60L * 1000L;

        // ---- 按密钥：余额快照历史逐 Key 期初 / 期末差分 ----
        List<SysAiProviderCreditHistory> history =
                providerCreditSnapshotService.listHistory(providerId, since, 2000);
        Map<String, List<SysAiProviderCreditHistory>> byKey = new LinkedHashMap<>();
        for (SysAiProviderCreditHistory row : history) {
            if (!Boolean.TRUE.equals(row.getOk()) || row.getRemain() == null) {
                continue;
            }
            String key = row.getKeyHash() == null || row.getKeyHash().isBlank()
                    ? String.valueOf(row.getKeyMask()) : row.getKeyHash();
            byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        List<CreditKeyAttribution> keys = new ArrayList<>(byKey.size());
        for (List<SysAiProviderCreditHistory> readings : byKey.values()) {
            if (readings.size() < 2) {
                continue; // 窗口内只有一次成功读数，算不出变化
            }
            readings.sort(Comparator.comparingLong(SysAiProviderCreditHistory::getSyncedAt));
            SysAiProviderCreditHistory first = readings.get(0);
            SysAiProviderCreditHistory last = readings.get(readings.size() - 1);
            BigDecimal startRemain = BigDecimal.valueOf(first.getRemain());
            BigDecimal endRemain = BigDecimal.valueOf(last.getRemain());
            BigDecimal usedDelta = first.getUsed() == null || last.getUsed() == null
                    ? null : BigDecimal.valueOf(last.getUsed()).subtract(BigDecimal.valueOf(first.getUsed()));
            keys.add(new CreditKeyAttribution(first.getKeyMask(), readings.size(),
                    first.getSyncedAt(), last.getSyncedAt(), startRemain, endRemain,
                    endRemain.subtract(startRemain), usedDelta, last.getCurrency()));
        }
        keys.sort(Comparator.comparing((CreditKeyAttribution k) -> k.consumed().abs()).reversed());

        // ---- 按模型：日汇总聚合，范围限定在本渠道模型清单内 ----
        Set<String> channelModels = new HashSet<>();
        try {
            for (SysAccountChannelModel m : accountChannelModelService.listEnabled(providerId)) {
                if (m.getModel() != null && !m.getModel().isBlank()) {
                    channelModels.add(m.getModel().trim().toLowerCase(Locale.ROOT));
                }
            }
        } catch (Exception ex) {
            log.warn("[credit] 用量归因读取渠道模型清单失败 provider={} err={}", providerId, ex.getMessage());
        }
        List<CreditModelAttribution> models = new ArrayList<>();
        Set<String> seenProviders = new LinkedHashSet<>();
        if (!channelModels.isEmpty()) {
            LocalDate startDate = Instant.ofEpochMilli(since).atZone(ZoneId.systemDefault()).toLocalDate();
            List<SysAiUsageDaily> daily = usageDailyMapper.selectList(new LambdaQueryWrapper<SysAiUsageDaily>()
                    .select(SysAiUsageDaily::getModel, SysAiUsageDaily::getProvider,
                            SysAiUsageDaily::getTotalCalls, SysAiUsageDaily::getTotalPromptTokens,
                            SysAiUsageDaily::getTotalCompletionTokens, SysAiUsageDaily::getTotalTokens,
                            SysAiUsageDaily::getTotalCost)
                    .ge(SysAiUsageDaily::getStatDate, startDate));
            Map<String, long[]> tokens = new LinkedHashMap<>();
            Map<String, Double> costs = new LinkedHashMap<>();
            for (SysAiUsageDaily row : daily) {
                String model = row.getModel() == null ? "" : row.getModel().trim();
                if (model.isEmpty() || !channelModels.contains(model.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                if (row.getProvider() != null && !row.getProvider().isBlank()) {
                    seenProviders.add(row.getProvider());
                }
                long[] t = tokens.computeIfAbsent(model, k -> new long[4]);
                t[0] += row.getTotalCalls() == null ? 0 : row.getTotalCalls();
                t[1] += row.getTotalPromptTokens() == null ? 0 : row.getTotalPromptTokens();
                t[2] += row.getTotalCompletionTokens() == null ? 0 : row.getTotalCompletionTokens();
                t[3] += row.getTotalTokens() == null ? 0 : row.getTotalTokens();
                costs.merge(model, row.getTotalCost() == null ? 0D : row.getTotalCost(), Double::sum);
            }
            for (Map.Entry<String, long[]> e : tokens.entrySet()) {
                long[] t = e.getValue();
                models.add(new CreditModelAttribution(e.getKey(), t[0], t[1], t[2], t[3],
                        Math.round(costs.getOrDefault(e.getKey(), 0D) * 1e4) / 1e4));
            }
            models.sort(Comparator.comparingDouble(CreditModelAttribution::cost).reversed()
                    .thenComparing(Comparator.comparingLong(CreditModelAttribution::calls).reversed()));
        }
        String modelNote = channelModels.isEmpty()
                ? "渠道未配置模型清单，无法按模型归因"
                : "按「本渠道模型清单内的同名模型」归因；同名模型被多个渠道共用时无法进一步拆分";
        return ApiResult.ok(new CreditAttributionPayload(providerId, window, since,
                keys, models, modelNote, List.copyOf(seenProviders)));
    }

    /**
     * 余额定时采样运行状态（可观测）。
     *
     * <p>暴露 {@link CreditRefreshScheduler} 的开关 / 周期 / 最近一轮执行情况 /
     * 下次计划时间，让「余额走势由定时任务在后台喂」这件事在页面上可确认，
     * 而不是只进日志。</p>
     *
     * @return 状态快照（任务未装配时 enabled=false、其余字段为 null）
     */
    @Permission("admin")
    @GetMapping("/providers/credit/sample-status")
    public ApiResult<Map<String, Object>> providerCreditSampleStatus() {
        Map<String, Object> out = new LinkedHashMap<>(12);
        CreditRefreshScheduler scheduler = creditRefreshScheduler.getIfAvailable();
        if (scheduler == null) {
            out.put("enabled", false);
            out.put("running", false);
            out.put("interval_seconds", null);
            out.put("last_run_at", null);
            out.put("last_duration_ms", null);
            out.put("next_run_at", null);
            out.put("providers", null);
            out.put("touched", null);
            out.put("succeeded", null);
            return ApiResult.ok(out);
        }
        CreditRefreshScheduler.SampleStatus status = scheduler.status();
        boolean ran = status.lastRunAt() > 0;
        out.put("enabled", status.enabled());
        out.put("running", status.running());
        out.put("interval_seconds", status.intervalSeconds());
        out.put("last_run_at", ran ? status.lastRunAt() : null);
        out.put("last_duration_ms", ran ? status.lastDurationMs() : null);
        out.put("next_run_at", status.nextRunAt() > 0 ? status.nextRunAt() : null);
        out.put("providers", ran ? status.providers() : null);
        out.put("touched", ran ? status.touched() : null);
        out.put("succeeded", ran ? status.succeeded() : null);
        return ApiResult.ok(out);
    }

    /**
     * 余额密钥试查（编辑页「测试查询」按钮）。
     *
     * <p>把表单里「即将保存」的余额配置（上游地址 / 查询口径 / 密钥 / AK·SK / UA /
     * 自定义头 / 字段映射）当场跑一遍：每个密钥一行，回成功读数或失败原因，
     * 用户不必先保存再进详情页碰运气。与 {@link #providerCredit} 同一套
     * {@link CreditQueries} 口径，但供应商由请求体临时合成，不落库、不进缓存、
     * 不写按 Key 快照，因此测试结果不影响详情页的缓存与历史读数。</p>
     *
     * <p>失败不抛异常：单个 Key 查不到只在该行写 {@code error}，页面照常渲染。</p>
     *
     * @param request { url, platform, auth_scheme, extra:{credit_* / auth_*}, keys:[...] }
     * @return 与详情页余额面板同构的载荷（provider_id 固定为 test）
     */
    @Permission("admin")
    @PostMapping("/providers/credit-test")
    public ApiResult<CreditPanelPayload> providerCreditTest(@RequestBody CreditTestRequest request) {
        SysAccountChannel entity = new SysAccountChannel();
        entity.setBaseUrl(request.url() == null ? "" : request.url().trim());
        entity.setPlatform(request.platform());
        entity.setAuthScheme(request.authScheme());
        Map<String, Object> extra = request.extra() == null
                ? new HashMap<>(4) : new HashMap<>(request.extra());
        List<String> keys = request.keys() == null ? List.of() : request.keys().stream()
                .filter(k -> k != null).map(String::trim)
                .filter(s -> !s.isEmpty()).distinct().toList();
        // 无余额令牌但表单里配齐 AK/SK（火山 Billing / 百度财务 / 七牛 / 阿里云 BSS 等）：
        // 用占位 Key 走签名链路试查，读数行标「AK/SK」
        boolean akSkOnly = keys.isEmpty() && hasCreditAkSk(extra);
        if (akSkOnly) {
            keys = List.of(CREDIT_AKSK_KEY);
        }
        String baseUrl = entity.getBaseUrl();
        String configuredKind = str(extra, "credit_kind");
        String kind = configuredKind == null ? "auto" : configuredKind;
        List<String> candidates = candidateKinds(entity, extra);
        String level = creditLevel(entity, extra);
        // 「账号密码登录」：令牌来自页面「登录」按钮（弹出内嵌浏览器窗口，用户手动登录）。
        // 试查不弹窗——没令牌时直接提示先登录，拿到回填的令牌后密钥框自然有值
        String loginUrl = findLoginUrl(entity, extra);
        boolean accountLogin = loginUrl != null;
        CreditPanelPayload blocked = null;
        if (baseUrl.isBlank() && str(extra, "credit_url") == null) {
            blocked = new CreditPanelPayload("test", baseUrl, kind, candidates, level, loginUrl,
                    false, null, null, List.of(), null, null, null, "请先填写上游地址再测试");
        } else if (keys.isEmpty()) {
            blocked = new CreditPanelPayload("test", baseUrl, kind, candidates, level, loginUrl,
                    false, null, null, List.of(), null, null, null,
                    accountLogin
                            ? "账密登录：请先点击「登录」按钮完成上游门户登录（令牌会自动回填为余额密钥），再测试查询。"
                            : "请先填写余额密钥再测试");
        }
        if (blocked != null) {
            return ApiResult.ok(blocked);
        }
        List<CreditReading> rows = queryCreditRows(entity, extra, keys);
        BigDecimal sumRemain = BigDecimal.ZERO;
        BigDecimal sumUsed = BigDecimal.ZERO;
        boolean anyRemain = false;
        String currency = null;
        for (CreditReading row : rows) {
            if (row.remain() == null) {
                continue;
            }
            anyRemain = true;
            if (currency == null) {
                currency = row.currency();
            }
            if (currency == null || currency.equals(row.currency())) {
                sumRemain = sumRemain.add(row.remain());
                if (row.used() != null) {
                    sumUsed = sumUsed.add(row.used());
                }
            }
        }
        if (akSkOnly && !rows.isEmpty()) {
            rows.set(0, withMask(rows.get(0), CREDIT_AKSK_MASK));
        }
        boolean anyOk = rows.stream().anyMatch(CreditReading::ok);
        CreditPanelPayload payload = new CreditPanelPayload("test", baseUrl, kind, candidates, level,
                loginUrl, anyOk, currency, creditTotal(anyRemain ? sumRemain : null, sumUsed), rows,
                false, null, null, null);
        return ApiResult.ok(payload);
    }

    /**
     * 供应商余额「账号密码登录」：弹出内嵌浏览器登录窗口，用户在窗口内完成上游门户
     * 登录后，把截获的会话令牌回填为余额密钥。
     *
     * <p>查询类型为 {@code account-login} 时可从编辑页 / 余额面板的「登录」按钮触发；
     * 令牌失效后也可再次点击重新登录。请求会阻塞到登录完成或超时（前端需放长超时）。
     * 令牌只回掩码，不回明文；账号密码只出现在弹出的浏览器窗口里，不落库。</p>
     *
     * @param providerId 供应商标识
     * @return 登录结果（成功带令牌掩码与登录页地址，失败带原因）
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/credit/login")
    public ApiResult<CreditLoginPayload> providerCreditLogin(@PathVariable("provider_id") String providerId) {
        SysAccountChannel entity = requireProvider(providerId);
        Map<String, Object> extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        ProviderCreditLoginService.LoginOutcome outcome = providerCreditLoginService.login(
                entity, loginSpiFor(entity, extra), true);
        String configuredKind = str(extra, "credit_kind");
        return ApiResult.ok(new CreditLoginPayload(outcome.ok(), outcome.message(), outcome.loginUrl(),
                outcome.token() == null ? null : maskKey(outcome.token()),
                configuredKind == null ? "auto" : configuredKind));
    }

    /**
     * {@code /credit/login} 登录结果。
     *
     * @param ok        是否成功截获并回填令牌
     * @param message   结果说明（失败时为原因）
     * @param loginUrl  实际使用的登录页地址
     * @param tokenMask 令牌掩码（失败时为 null）
     * @param kind      余额口径（extra.credit_kind，未配置为 auto）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditLoginPayload(boolean ok, String message,
                              @JsonProperty("login_url") String loginUrl,
                              @JsonProperty("token_mask") String tokenMask, String kind) {
    }

    /**
     * 供应商余额「账号密码登录」实时模式：在服务端起无头浏览器打开上游登录页，
     * 把浏览器画面推流到前端、用户操作经 CDP 派发回去——登录窗口直接内嵌在管理页
     * 的弹层里，不再弹在服务端桌面（后端部署在远端机时，用户也能在自己的浏览器里
     * 看到并操作这个登录窗口）。
     *
     * <p>返回的 {@code live_url} 是登录画面的直连地址（按本次请求的 Host 主机名 +
     * 画面服务端口拼出；经 dev 代理访问时 changeOrigin 已把 Host 改写为后端机，
     * 浏览器与后端同局域网可直达），前端放进 iframe 即可。随后用
     * {@link #providerCreditLiveLoginStatus} 轮询登录状态，截获令牌由服务端
     * <b>追加</b>为余额密钥（多账号追加式，不覆盖已有令牌）。用户关闭弹层时应调用
     * {@link #providerCreditLiveLoginCancel} 释放服务端浏览器。</p>
     *
     * @param providerId 供应商标识
     * @param request    当前请求（取 Host 主机名拼画面直连地址）
     * @return 会话创建结果（live_url 供 iframe 嵌入；失败带原因）
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/credit/login/live")
    public ApiResult<CreditLiveLoginPayload> providerCreditLiveLogin(
            @PathVariable("provider_id") String providerId, HttpServletRequest request) {
        SysAccountChannel entity = requireProvider(providerId);
        Map<String, Object> extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        ProviderCreditLoginService.LiveLoginHandle handle =
                providerCreditLoginService.startLiveLogin(entity, loginSpiFor(entity, extra),
                        request.getRemoteAddr(), clientIp(request));
        String liveUrl = null;
        if (handle.ok() && handle.livePath() != null && handle.livePort() > 0) {
            liveUrl = "http://" + requestHost(request) + ":" + handle.livePort() + handle.livePath();
        }
        return ApiResult.ok(new CreditLiveLoginPayload(handle.ok(), handle.message(),
                handle.sessionToken(), liveUrl, handle.loginUrl(), handle.mode()));
    }

    /**
     * {@code /credit/login/live} 会话创建结果。
     *
     * @param ok           是否成功打开登录画面
     * @param message      结果说明（失败时为原因）
     * @param sessionToken 会话标识（轮询状态 / 取消时回传）
     * @param liveUrl      登录画面直连地址（iframe.src；失败时或本机弹窗模式下为 null）
     * @param loginUrl     实际打开的登录页地址
     * @param mode         登录窗口形态：proxy 反向代理 / stream CDP 推流 / local 本机弹窗（失败时为 null）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditLiveLoginPayload(boolean ok, String message,
                                  @JsonProperty("session_token") String sessionToken,
                                  @JsonProperty("live_url") String liveUrl,
                                  @JsonProperty("login_url") String loginUrl,
                                  @JsonProperty("mode") String mode) {
    }

    /**
     * 轮询实时登录会话状态：pending（进行中）/ success（令牌已追加为余额密钥）/
     * failed（失败、超时或已取消）/ unknown（会话不存在或已过期回收）。
     *
     * @param providerId   供应商标识
     * @param sessionToken 会话标识
     * @return 会话状态（令牌只回掩码，不回明文）
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credit/login/live/{session_token}/status")
    public ApiResult<CreditLiveLoginStatusPayload> providerCreditLiveLoginStatus(
            @PathVariable("provider_id") String providerId,
            @PathVariable("session_token") String sessionToken) {
        ProviderCreditLoginService.LiveLoginStatus status =
                providerCreditLoginService.liveLoginStatus(providerId, sessionToken);
        return ApiResult.ok(new CreditLiveLoginStatusPayload(status.status(), status.message(), status.tokenMask()));
    }

    /**
     * 实时登录会话状态。
     *
     * @param status    pending / success / failed / unknown
     * @param message   结果说明（终态时有值）
     * @param tokenMask 令牌掩码（success 时有值）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditLiveLoginStatusPayload(String status, String message,
                                        @JsonProperty("token_mask") String tokenMask) {
    }

    /**
     * 取消实时登录会话：释放服务端登录浏览器（用户关闭弹层时调用，避免无头浏览器
     * 空转到超时）。
     *
     * @param providerId   供应商标识
     * @param sessionToken 会话标识
     * @return 是否取消了一个进行中的会话
     */
    @Permission("admin")
    @DeleteMapping("/providers/{provider_id}/credit/login/live/{session_token}")
    public ApiResult<Map<String, Object>> providerCreditLiveLoginCancel(
            @PathVariable("provider_id") String providerId,
            @PathVariable("session_token") String sessionToken) {
        boolean cancelled = providerCreditLoginService.cancelLiveLogin(providerId, sessionToken);
        return ApiResult.ok(Map.of("ok", cancelled));
    }

    /**
     * 取本次请求的 Host 主机名（去掉端口）：登录画面服务与后端同机，浏览器按访问
     * 后端 API 的同一台主机直连画面端口。
     *
     * @param request 当前请求
     * @return 主机名（IP 或域名，不含端口）
     */
    private static String requestHost(HttpServletRequest request) {
        String host = request.getHeader("Host");
        if (host == null || host.isBlank()) {
            host = request.getServerName();
        }
        if (host != null && host.contains(":")) {
            host = host.substring(0, host.indexOf(':'));
        }
        return host == null || host.isBlank() ? "127.0.0.1" : host;
    }

    /**
     * 取本次请求的客户端 IP：优先 {@code X-Forwarded-For} 首跳（经 dev 代理 /
     * 反向代理转发时还原原始客户端），否则取远端地址。须与 TCP 对端地址
     * （{@code getRemoteAddr()}）配合做「本机 / 远程」分流判定，防止转发头伪造。
     *
     * @param request 当前请求
     * @return 客户端 IP（取不到时为 null）
     */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = comma > 0 ? forwarded.substring(0, comma) : forwarded;
            String ip = first.trim();
            return ip.isBlank() ? null : ip;
        }
        return request.getRemoteAddr();
    }

    /**
     * 余额令牌续期状态（可观测端点）：调度器运行快照 + 逐供应商的令牌到期 / 续期
     * 留痕，让「谁快到期、谁续期失败」在页面上可确认，而不是只进日志。
     *
     * <p>只回令牌的到期时间与状态，不回令牌明文 / 掩码。行仅含用过账密登录或
     * 显式配置登录钩子的供应商（与续期巡检同一资格判定）；多账号下 {@code key_count}
     * 为余额密钥条数，{@code expire_at} 取最早到期的一条（JWT 才有，非 JWT 该列为 null，
     * 按保活周期巡检）。</p>
     *
     * @return 调度器快照（任务未装配时字段为 null）+ 供应商行
     */
    @Permission("admin")
    @GetMapping("/providers/credit/renew-status")
    public ApiResult<Map<String, Object>> providerCreditRenewStatus() {
        Map<String, Object> out = new LinkedHashMap<>(16);
        CreditTokenRenewScheduler scheduler = creditTokenRenewScheduler.getIfAvailable();
        if (scheduler == null) {
            out.put("enabled", false);
            out.put("running", false);
            out.put("interval_seconds", null);
            out.put("last_run_at", null);
            out.put("last_duration_ms", null);
            out.put("next_run_at", null);
            out.put("providers", null);
            out.put("due", null);
            out.put("renewed", null);
            out.put("rejected", null);
        } else {
            CreditTokenRenewScheduler.RenewStatus status = scheduler.status();
            boolean ran = status.lastRunAt() > 0;
            out.put("enabled", status.enabled());
            out.put("running", status.running());
            out.put("interval_seconds", status.intervalSeconds());
            out.put("last_run_at", ran ? status.lastRunAt() : null);
            out.put("last_duration_ms", ran ? status.lastDurationMs() : null);
            out.put("next_run_at", status.nextRunAt() > 0 ? status.nextRunAt() : null);
            out.put("providers", ran ? status.providers() : null);
            out.put("due", ran ? status.due() : null);
            out.put("renewed", ran ? status.renewed() : null);
            out.put("rejected", ran ? status.rejected() : null);
        }
        long now = System.currentTimeMillis();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysAccountChannel channel : accountChannelService.listEnabled()) {
            Map<String, Object> extra = channel.getExtra();
            // 与续期巡检同口径：用过账密登录 / 显式登录钩子即列出，不再要求 credit_kind
            if (!com.chua.starter.account.channel.support.AccountChannelCreditRenewalPolicy
                    .isRenewalCandidate(extra)) {
                continue;
            }
            List<String> keys = ProviderCreditLoginService.splitCreditKeys(str(extra, "credit_key"));
            Object renewEnabled = extra.get("credit_renew_enabled");
            Long expireAt = earliestExpireAt(keys);
            Map<String, Object> row = new LinkedHashMap<>(12);
            row.put("provider_id", channel.getProviderId());
            row.put("name", channel.getName());
            row.put("renew_enabled", renewEnabled == null || Boolean.parseBoolean(String.valueOf(renewEnabled)));
            row.put("has_token", !keys.isEmpty());
            row.put("key_count", keys.size());
            row.put("expire_at", expireAt);
            row.put("due", !keys.isEmpty() && com.chua.starter.account.channel.support.AccountChannelCreditRenewalPolicy.isDue(extra, now));
            row.put("last_renew_at", longOf(extra.get("credit_last_renew_at")));
            row.put("renew_status", str(extra, "credit_renew_status"));
            row.put("fail_count", intOf(extra.get("credit_renew_fail_count")));
            rows.add(row);
        }
        out.put("rows", rows);
        return ApiResult.ok(out);
    }

    /**
     * 供应商余额令牌「手动续期」：立即执行一次无头回访续期，回结果与令牌掩码。
     *
     * <p>验证续期链路、不等到期提前换新时使用；与调度器走同一条
     * {@link #renewProviderCreditToken(SysAccountChannel)} 执行路径。仅账密登录且
     * SPI 声明可续期的供应商可续，不满足时返回 skipped 与原因；请求会阻塞到
     * 回访结束（前端需放长超时）。</p>
     *
     * @param providerId 供应商标识
     * @return 续期结果（renewed / valid-no-rotation / rejected / skipped）
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/credit/renew")
    public ApiResult<CreditRenewReport> providerCreditRenew(@PathVariable("provider_id") String providerId) {
        SysAccountChannel entity = requireProvider(providerId);
        return ApiResult.ok(renewProviderCreditToken(entity));
    }

    /**
     * 执行一次余额令牌续期（调度器与「手动续期」接口共用）。
     *
     * <p>判定链：账密登录口径 → SPI 支持静默续期 → 有令牌；通过后无头回访门户
     * 续期，把「新令牌（若轮换）+ 续期状态留痕」合并回 extra 一次落库——只经
     * {@link com.chua.starter.account.channel.service.AccountChannelService#updateExtra}
     * 走账号模块的命令接口，不触碰渠道表其它字段。续期失败且为首次失败时推一条
     * 余额告警（复用 credit_warn_* 渠道配置），连续失败不重复推送。</p>
     *
     * @param entity 供应商（须为新鲜读取的行，extra 反映当前库值）
     * @return 续期结果报告
     */
    public CreditRenewReport renewProviderCreditToken(SysAccountChannel entity) {
        return creditRenewalService.renewProviderCreditToken(entity);
    }

    /**
     * 取一组令牌里最早的到期时间（多账号下整表关注「最快过期的那一个」）。
     *
     * @param tokens 令牌列表
     * @return 最早到期时间（epoch 毫秒）；都不是 JWT（解不出 exp）时为 null
     */
    private static Long earliestExpireAt(Iterable<String> tokens) {
        return AccountChannelCreditRenewalService.earliestExpireAt(tokens);
    }

    /**
     * 同步消费账号模块的首次失败通知，复用当前 AI 告警管线。
     *
     * @param event 续期状态回写尝试后的通知
     */
    @EventListener
    public void onCreditTokenRejected(ChannelCreditTokenRejectedEvent event) {
        notifyCreditTokenRejected(event.channel(), event.extra(), event.outcome());
    }

    /**
     * 续期失败的告警推送：复用余额告警管线（站内信 / 邮件 / Webhook，按
     * credit_warn_* 配置路由）。仅首次失败（fail_count==1）时调用，连续失败不刷屏；
     * 人工重登成功或续期恢复后 fail_count 归零，下次失败会再推。
     *
     * @param entity  供应商
     * @param extra   供应商扩展配置
     * @param outcome 续期结果（取失败原因拼文案）
     */
    private void notifyCreditTokenRejected(SysAccountChannel entity, Map<String, Object> extra,
                                           ProviderCreditLoginService.RenewOutcome outcome) {
        try {
            String title = "余额令牌自动续期失败";
            String content = "供应商「" + entity.getName() + "」的余额令牌自动续期失败：" + outcome.message()
                    + "。请在供应商编辑页点击「登录」重新完成上游门户登录，否则余额查询将失效。";
            List<Integer> receivers = creditWarnReceivers(extra.get("credit_warn_receivers"));
            List<String> channels = creditDispatchChannels(extra, null);
            boolean ok = dispatchCreditAlert(entity, SysAiProviderCreditAlertLog.TYPE_WARN, null, null,
                    receivers, channels, extra, title, content);
            log.info("[credit-renew] 供应商 {} 续期失败告警推送：{}", entity.getProviderId(),
                    ok ? "已投递" : "无可用渠道或全部投递失败");
        } catch (Exception e) {
            log.warn("[credit-renew] 供应商 {} 续期失败告警推送异常: {}", entity.getProviderId(), e.getMessage());
        }
    }

    /**
     * 读扩展配置里的 int 值（缺失 / 非法回落 0）。
     *
     * @param v 原值
     * @return int 值
     */
    private static int intOf(Object v) {
        return AccountChannelCreditRenewalService.intOf(v);
    }

    /**
     * 读扩展配置里的 long 值（缺失 / 非法回落 null）。
     *
     * @param v 原值
     * @return long 值；解析失败为 null
     */
    private static Long longOf(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return v == null ? null : Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 余额试查请求体（编辑页表单的即时快照）。
     *
     * @param url        上游地址（表单里的 apiUrl）
     * @param platform   厂商标识（表单里的 providerType）
     * @param authScheme 认证方式（决定余额令牌放 Authorization 还是自定义头）
     * @param extra      表单即将保存的 extra 片段（credit_* 与 auth_header / auth_prefix）
     * @param keys       余额密钥列表（每行一个，逐 Key 试查）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditTestRequest(String url, String platform,
                             @JsonProperty("auth_scheme") String authScheme,
                             Map<String, Object> extra, List<String> keys) {
    }

    /**
     * 找供应商的「账号登录」入口页。
     *
     * <p>优先级：页面显式配置（extra.credit_login_url）→ 候选余额实现里第一个
     * 给出登录页的（如 Agnes / DeepSeek / sub2api，其中 sub2api 按站点地址推出登录页）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 登录页地址；没有支持账号登录的实现为 null
     */
    private String findLoginUrl(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.findLoginUrl(entity, extra);
    }

    /**
     * 找供应商「账号登录」对应的余额 SPI 实现。
     *
     * <p>与 {@link #findLoginUrl} 同一套优先级：候选链里第一个给出登录页的实现；
     * 执行自动登录时用它读取截获钩子（地址特征 / 令牌 JSON 路径 / Cookie /
     * localStorage 键）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 余额 SPI 实现；候选里没有可登录实现时为 null
     */
    private CreditQueryProvider loginSpiFor(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.loginSpiFor(entity, extra);
    }

    /**
     * 逐 Key 查询余额读数（每个 Key 一次独立查询，序号即展示顺序）。
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @param keys   余额密钥列表
     * @return 读数行（与 keys 等长、按序对应）
     */
    private List<CreditReading> queryCreditRows(SysAccountChannel entity, Map<String, Object> extra,
                                                List<String> keys) {
        return creditQueryService.queryCreditRows(entity, extra, keys);
    }

    /**
     * 读取显式配置的余额实现（extra.credit_kind）。
     *
     * <p>「自动」在表单里是删除键；历史上若已存成字面量 auto，按未配置处理。</p>
     *
     * @param extra 供应商扩展配置
     * @return 实现标识；未配置或「自动」时为 null
     */
    private String explicitCreditKind(Map<String, Object> extra) {
        return creditProviderService.explicitCreditKind(extra);
    }

    /**
     * 余额实现的候选链（显式口径优先，其次按厂商与地址自动回落）。
     *
     * <p>也是页面「已尝试」链路的唯一来源：查不到余额时把它显示出来，
     * 用户就能判断该换哪条口径（或该去配 credit_url + 表达式）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 实现标识（按尝试顺序）
     */
    private List<String> candidateKinds(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.candidateKinds(entity, extra);
    }

    /**
     * 自动识别（不读显式 credit_kind）时按顺序尝试的实现标识。
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 实现标识（按尝试顺序）
     */
    private List<String> autoCandidateKinds(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.autoCandidateKinds(entity, extra);
    }

    /**
     * 自定义供应商的「自动适配」：按站点指纹认出中转网关软件，返回它的专属余额实现。
     *
     * <p>自定义供应商不登记平台名，余额口径原本只能靠通用探测（OpenAI dashboard 计费
     * 接口）碰运气。这里先认网关：sub2api 站点的公开模型广场（{@code /api/v1/model-plaza}）
     * 与 new-api / one-api 系站点的 {@code /api/status} 都是各自软件的标志性端点。认出后把
     * 专属实现排到通用探测之前——new-api 按 {@code /api/usage/token} 的站点额度口径读数
     * （500000 额度 = 1 美元）；sub2api 按订阅口径读数（要「账号登录」截获的会话 JWT，
     * API Key 查不了，面板会给出登录入口，见 {@code Sub2ApiCreditQueryProvider}）。</p>
     *
     * <p>指纹按站点缓存（{@link #relayFingerprints}），不逐请求探测。认不出（或站点无
     * 响应）返回空列表，候选链保持原有通用探测；认错了也无害——专属实现对不上的站点
     * 会自然失败，链路继续落回通用探测，不会产出错误读数。</p>
     *
     * @param entity 供应商
     * @return 认出的余额实现标识（按尝试顺序）；未认出为空列表
     */
    private List<String> relayCreditKinds(SysAccountChannel entity) {
        return creditProviderService.relayCreditKinds(entity);
    }

    /**
     * 逐个探测站点指纹，认出中转网关软件。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 认出的余额实现标识（按尝试顺序）；未认出为空列表
     */
    private List<String> probeRelayKinds(String proxy, String base) {
        return creditProviderService.probeRelayKinds(proxy, base);
    }

    /**
     * 是否是 sub2api 站点：公开的模型广场端点返回它的 {@code code} / {@code data.groups} 信封。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 命中 sub2api 指纹为 true
     */
    private boolean isSub2ApiGateway(String proxy, String base) {
        return creditProviderService.isSub2ApiGateway(proxy, base);
    }

    /**
     * 是否是 new-api / one-api 系站点：{@code /api/status} 返回成功信封与版本号。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 命中 new-api / one-api 系指纹为 true
     */
    private boolean isNewApiGateway(String proxy, String base) {
        return creditProviderService.isNewApiGateway(proxy, base);
    }

    /**
     * 发一次只读 GET 指纹探测。
     *
     * @param proxy 代理地址（可为空）
     * @param url   探测地址
     * @return 2xx 响应体；非 2xx 或网络异常为 null
     */
    private String relayProbeGet(String proxy, String url) {
        return creditProviderService.relayProbeGet(proxy, url);
    }

    /**
     * 拼站点根地址与接口路径（本地实现：探测地址的拼接是 ai 侧自己的逻辑，
     * 不跨模块依赖余额模块的内部工具类）。
     *
     * @param base 站点根地址
     * @param path 接口路径（以 / 开头）
     * @return 拼接后的地址
     */
    private static String relayJoin(String base, String path) {
        return AccountChannelCreditProviderService.relayJoin(base, path);
    }

    /**
     * 站点根地址：剥掉尾部接口前缀（长前缀优先），得到协议 + 主机 + 部署子路径。
     *
     * @param url 供应商上游地址
     * @return 站点根地址；缺失、非 http(s) 时为 null
     */
    private static String relayProbeBase(String url) {
        return AccountChannelCreditProviderService.relayProbeBase(url);
    }

    /**
     * 「检测协议」时顺带识别地址背后的中转网关软件，创建自定义供应商当场告知
     * 余额会按哪套口径自动查询。
     *
     * @param apiUrl 上游地址
     * @param proxy  代理地址（可为空）
     * @return 网关名称与说明；未认出为 null
     */
    private Map<String, Object> detectRelayGateway(String apiUrl, String proxy) {
        return creditProviderService.detectRelayGateway(apiUrl, proxy);
    }

    /**
     * 余额口径分级（只读判定，不出网）。
     *
     * <p>200+ 家供应商不可能逐家写死余额实现，页面按这几级告诉用户「这家凭什么能查 /
     * 为什么查不到」，而不是只回一句失败：</p>
     * <ul>
     *   <li>{@code official}：厂商在余额登记表里有官方预设；</li>
     *   <li>{@code openai}：上游就是 OpenAI 官方；</li>
     *   <li>{@code uncovered}：上游是厂商官方站点，但没有可用的官方余额接口；</li>
     *   <li>{@code relay}：中转 / 聚合站，按协议依次探测（OpenAI 兼容计费）；</li>
     *   <li>{@code manual}：页面上指定了唯一实现（含自定义地址 + 表达式）；</li>
     *   <li>{@code none}：没有上游地址，没有可查的东西。</li>
     * </ul>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 分级标识
     */
    private String creditLevel(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.creditLevel(entity, extra);
    }

    /**
     * 上游是否是该供应商自己的官方站点。
     *
     * <p>依据是供应商登记表里每家的 {@code hosts}（与目录 / 定价 / 能力位共用同一份数据），
     * 见 {@link ProviderRegistries#isOfficialSite(String, String)}。登记表未收录的供应商
     * 返回 {@code false}，按中转处理，维持原有回落链路。</p>
     *
     * @param entity 供应商
     * @return 官方站点为 true
     */
    private static boolean isOfficialSite(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isOfficialSite(entity);
    }

    /**
     * 上游地址是否指向本机（本地推理没有远端账户余额）。
     *
     * @param url 上游地址
     * @return 本机地址为 true
     */
    private static boolean isLocalEndpoint(String url) {
        return AccountChannelCreditProviderService.isLocalEndpoint(url);
    }

    /**
     * 供应商对应的厂商标识（用于 host 余额实现）。
     *
     * <p>优先取 {@code extra.credit_host}，其次按上游地址主机名查登记表，再次平台名，
     * 最后从上游地址的域名模糊推断；推断不出时回落平台名，非收录厂商会由实现返回
     * 「未收录」。</p>
     *
     * <p>上游地址命中登记表主机时以地址为准：同一厂商的多个站点是不同登记条目
     * （如 SiliconFlow 国内站 api.siliconflow.cn 与国际站 api.siliconflow.com），
     * 平台名只能命中其中一个，拿错站预设会被同源校验拦下，官方余额候选被误杀。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 厂商标识；都取不到时为 null
     */
    private static String creditBrand(SysAccountChannel entity, Map<String, Object> extra) {
        return AccountChannelCreditProviderService.creditBrand(entity, extra);
    }

    /**
     * 上游地址是否是 OpenAI 官方（官方余额接口只对它有意义）。
     *
     * @param url 上游地址
     * @return 官方域名时为 true
     */
    private static boolean isOfficialOpenAi(String url) {
        return AccountChannelCreditProviderService.isOfficialOpenAi(url);
    }

    /**
     * 是否是 Moss 站点：只有它才值得试 Moss 门户的非官方余额接口。
     *
     * <p>Moss 的对话 API 在 {@code api.mosi.cn}，余额接口在 {@code platform.moss.cn}，
     * 域名不同源，所以平台名与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return Moss 站点为 true
     */
    private static boolean isMossProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isMossProvider(entity);
    }

    /**
     * 是否是 Agnes 站点：只有它才值得试 Agnes 平台余额接口与「账号登录」。
     *
     * <p>Agnes 的对话与余额接口都在 {@code *.agnes-ai.com}，平台名与域名都认。</p>
     *
     * @param entity 供应商
     * @return Agnes 站点为 true
     */
    private static boolean isAgnesProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isAgnesProvider(entity);
    }

    /**
     * 是否是基元律动（TokenRhythm）站点：只有它才值得试控制台余额接口与「账号登录」。
     *
     * <p>TokenRhythm 的对话 API 在 {@code tokenrhythm.studio/v1}，余额接口在
     * {@code tokenrhythm.studio/api/usage-summary}，同域不同前缀，平台名与域名都认。</p>
     *
     * @param entity 供应商
     * @return TokenRhythm 站点为 true
     */
    private static boolean isTokenRhythmProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isTokenRhythmProvider(entity);
    }

    /**
     * 是否是 DeepSeek 站点：只有它才值得试 DeepSeek 平台门户余额接口与「账号登录」。
     *
     * <p>DeepSeek 的对话 API 在 {@code api.deepseek.com}（登记表里的 API Key 余额
     * 口径），门户与余额接口在 {@code platform.deepseek.com}（会话令牌口径），
     * 平台名与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return DeepSeek 站点为 true
     */
    private static boolean isDeepSeekProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isDeepSeekProvider(entity);
    }

    /**
     * 是否是 SenseNova（商汤）站点：只有它才值得试 SenseNova 平台余额接口与「账号登录」。
     *
     * <p>SenseNova 的对话 API 在 {@code token.sensenova.cn}，登录与余额接口在
     * {@code platform.sensenova.cn}，平台名（含别名 sensetime）与域名都认。</p>
     *
     * @param entity 供应商
     * @return SenseNova 站点为 true
     */
    private static boolean isSenseNovaProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isSenseNovaProvider(entity);
    }

    /**
     * 是否是 GitHub Copilot 站点：只有它才值得试 Copilot 配额接口与「账号登录」。
     *
     * <p>Copilot 的个人版网关在 {@code api.individual.githubcopilot.com}（企业版
     * {@code api.business.githubcopilot.com}），平台名（github-copilot / copilot）与
     * githubcopilot.com 域名都认；域名后缀天然排除 {@code copilot.tencent.com}
     * （腾讯 WorkBuddy，不是 GitHub Copilot）。</p>
     *
     * @param entity 供应商
     * @return Copilot 站点为 true
     */
    private static boolean isCopilotProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isCopilotProvider(entity);
    }

    /**
     * 是否是书生（InternAI）站点：只有它才值得试书生平台余额接口与「账号登录」。
     *
     * <p>书生的对话 API 在 {@code discovery-api.intern-ai.org.cn}，门户与墨点余额接口在
     * {@code discovery.intern-ai.org.cn}（SSO 登录在 sso.openxlab.org.cn），平台名
     * （含别名 intern-ai / internai）与域名都认。</p>
     *
     * @param entity 供应商
     * @return 书生站点为 true
     */
    private static boolean isShushengProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isShushengProvider(entity);
    }

    /**
     * 是否是阿里云百炼（DashScope / 通义千问）站点。
     *
     * <p>百炼的 sk- API Key 没有厂商余额接口，账户余额走登记表里的阿里云 BSS 预设
     * （AK/SK 签名，品牌别名挂在 aliyun-bss 上），所以平台名（含 dashscope / qwen /
     * bailian / tongyi / aliyun / alibaba 及编程、Token 套餐端点别名）与
     * aliyuncs.com 域名都认。</p>
     *
     * @param entity 供应商
     * @return 阿里云百炼站点为 true
     */
    private static boolean isAliyunBailianProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isAliyunBailianProvider(entity);
    }

    /**
     * 是否是腾讯云（混元）站点。
     *
     * <p>腾讯云的对话 API 在 {@code api.hunyuan.cloud.tencent.com}，账户余额走登记表里的
     * 腾讯云 Billing 预设（AK/SK 签名，品牌别名挂在 tencent-billing 上），所以平台名
     * （含 tencent / tencentcloud / hunyuan 等写法）与 tencent 系域名都认。</p>
     *
     * @param entity 供应商
     * @return 腾讯云站点为 true
     */
    private static boolean isTencentCloudProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isTencentCloudProvider(entity);
    }

    /**
     * 是否是华为云（MaaS）站点。
     *
     * <p>华为云 MaaS 的对话 API 在 {@code api.modelarts-maas.com}，账户余额走登记表里的
     * 华为云 BSS 预设（AK/SK 签名，品牌别名挂在 huawei-bss 上），所以平台名
     * （含 huawei / huaweicloud / huawei-maas 等写法）与相关域名都认。</p>
     *
     * @param entity 供应商
     * @return 华为云站点为 true
     */
    private static boolean isHuaweiCloudProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isHuaweiCloudProvider(entity);
    }

    /**
     * 是否是七牛云站点。
     *
     * <p>七牛云 AI 推理的对话 API 在 {@code api.qnaigc.com}，账户余额走登记表里的
     * 七牛财务预设（AK/SK 签名，品牌别名挂在 qiniu 上），所以平台名
     * （qiniu / qiniu-ai）与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return 七牛云站点为 true
     */
    private static boolean isQiniuProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isQiniuProvider(entity);
    }

    /**
     * 是否是百度千帆（百度智能云）站点。
     *
     * <p>千帆的对话 API 在 {@code qianfan.baidubce.com}，账户余额走登记表里的
     * 百度智能云财务预设（AK/SK 签名，品牌别名挂在 baidu-bce 上），所以平台名
     * （qianfan / qianfan-coding-plan）与 baidubce.com 域名都认。</p>
     *
     * @param entity 供应商
     * @return 百度千帆站点为 true
     */
    private static boolean isQianfanProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isQianfanProvider(entity);
    }

    /**
     * 是否是豆包（火山方舟 / Volcengine Ark）站点。
     *
     * <p>方舟的对话 API 在 {@code ark.cn-beijing.volces.com}（OpenAI 兼容），没有独立的
     * 厂商余额接口，账户余额走登记表里的火山 BSS 预设（AK/SK 签名，品牌别名挂在
     * volc-billing 上），所以平台名（doubao / volcengine / volcengine-coding-plan /
     * ark 等写法）与 volcengine 系域名都认。</p>
     *
     * @param entity 供应商
     * @return 豆包（火山方舟）站点为 true
     */
    private static boolean isDoubaoProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isDoubaoProvider(entity);
    }

    /**
     * 是否是「余额查询类型绑死厂商官方」的 AK/SK 签名族供应商。
     *
     * <p>阿里云百炼 / 火山（豆包）/ 百度千帆 / 七牛四族的官方余额都走登记表里的
     * AK/SK 签名预设（品牌 host 口径）。表单不出「查询类型」选择，落库时也不写
     * {@code extra.credit_kind}——例如火山运行时候选链是 volc-plan 失败回落 host，
     * 写死 host 会顶掉自动回落，所以统一剥键，让 {@code providerCredit} 自动按候选链
     * 取官方口径；百度千帆同理按 qianfan → host 自动回落。本判定只用于给表单下发
     * {@code locked} 标记（展示「厂商官方口径、类型固定」）。</p>
     *
     * @param entity 供应商
     * @return 绑定厂商官方口径为 true
     */
    private static boolean isCreditKindLockedProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isCreditKindLockedProvider(entity);
    }

    /**
     * 是否是 sub2api 站点：只有它才值得试 sub2api 订阅余额接口与「账号登录」。
     *
     * <p>sub2api 是开源自建中转，没有统一官方域名，只能按供应商行登记的平台名识别
     * （目录别名 sub2api / sub-api 都认）。</p>
     *
     * @param entity 供应商
     * @return sub2api 站点为 true
     */
    private static boolean isSub2ApiProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isSub2ApiProvider(entity);
    }

    /**
     * 是否是 MiniMax 站点：只有它才值得试 MiniMax 平台余额接口与「账号登录」。
     *
     * <p>MiniMax 的对话 API 在 {@code api.minimaxi.chat} / {@code api.minimaxi.com}，
     * 控制台与 Coding Plan 配额接口在 {@code platform.minimax.cn} / {@code www.minimaxi.com}
     * （国际站 {@code *.minimax.io}），平台名与相关域名都认。</p>
     *
     * @param entity 供应商
     * @return MiniMax 站点为 true
     */
    private static boolean isMinimaxProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isMinimaxProvider(entity);
    }

    /**
     * 是否是 z.ai（智谱 GLM）站点：只有它才值得试 z.ai 余额与 Coding Plan 配额接口。
     *
     * <p>z.ai 的对话 API 在 {@code api.z.ai}（国际站）与 {@code open.bigmodel.cn}
     * （国内站），余额与 Coding Plan 配额也在同域；平台名（z.ai / zai / zhipu / glm
     * 等别名）与两个官方域名都认。</p>
     *
     * @param entity 供应商
     * @return z.ai 站点为 true
     */
    private static boolean isZaiProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isZaiProvider(entity);
    }

    /**
     * 是否是 OpenCode 站点：只有它才值得试 OpenCode 官方用量 + 预算聚合接口。
     *
     * <p>OpenCode 的对话上游在 {@code opencode.ai}（Zen / Go），官方用量端点
     * {@code /zen/go/v1/usage} 与预算端点 {@code /console/api/policies/current-budgets}
     * 同域；平台名（opencode / opencode-go / opencode-zen 等含 opencode 的写法）
     * 与域名都认。</p>
     *
     * @param entity 供应商
     * @return OpenCode 站点为 true
     */
    private static boolean isOpencodeProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isOpencodeProvider(entity);
    }

    /**
     * 是否是 ModelScope（魔搭）站点：只有它才值得试「对话请求读限流头」的余额口径。
     *
     * <p>魔搭的对话 API 在 {@code api-inference.modelscope.cn}（OpenAI 兼容），没有
     * 独立余额端点；平台名（含别名 model-scope）与 modelscope.cn 域名都认。</p>
     *
     * @param entity 供应商
     * @return 魔搭站点为 true
     */
    private static boolean isModelScopeProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isModelScopeProvider(entity);
    }

    /**
     * 是否是 OpenRouter 站点：只有它才值得试官方余额接口（/api/v1/credits 需管理 Key，
     * 普通推理 Key 403 时回落 /api/v1/key）。平台名与 openrouter.ai 域名都认。
     *
     * @param entity 供应商
     * @return OpenRouter 站点为 true
     */
    private static boolean isOpenRouterProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isOpenRouterProvider(entity);
    }

    /**
     * 是否是 PPIO 派欧云站点：只有它才值得试 PPIO 计费域余额接口。
     *
     * <p>PPIO 的模型网关在 {@code api.ppinfra.com}，余额在计费域 {@code api.ppio.com}
     * （两个主域不同）；注意 {@code ppinfra} 里不含连续的 {@code ppio} 子串，
     * contains 判定会漏，域名按后缀判定。平台名（含 ppio / ppinfra / 派欧写法）
     * 与两个官方域名都认。</p>
     *
     * @param entity 供应商
     * @return PPIO 站点为 true
     */
    private static boolean isPpioProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isPpioProvider(entity);
    }

    /**
     * 是否是 Anthropic 官方站点：只有它才值得试控制台预付余额接口。
     *
     * <p>Anthropic 的对话 API 在 {@code api.anthropic.com}，控制台与预付余额接口在
     * {@code platform.claude.com}；平台名（含 anthropic / claude 写法）与
     * anthropic.com / claude.com 官方域名（含子域）都认。</p>
     *
     * @param entity 供应商
     * @return Anthropic 站点为 true
     */
    private static boolean isAnthropicProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isAnthropicProvider(entity);
    }

    /**
     * 是否是 xAI 官方站点：只有它才值得试 Management API 余额接口。
     *
     * <p>xAI 的对话 API 在 {@code api.x.ai}，管理 API 在 {@code management-api.x.ai}；
     * 平台名（含 xai / grok 写法）与 x.ai 域名都认——域名只按「等于 x.ai 或以
     * {@code .x.ai} 结尾」判定，不能用 {@code endsWith("x.ai")}，否则会把
     * apex.ai 之类的其它域名误配进来。</p>
     *
     * @param entity 供应商
     * @return xAI 站点为 true
     */
    private static boolean isXaiProvider(SysAccountChannel entity) {
        return AccountChannelCreditProviderService.isXaiProvider(entity);
    }

    /**
     * 取地址的域名。
     *
     * @param url 地址
     * @return 小写域名；地址非法或缺失时为 null
     */
    private static String hostOf(String url) {
        return AccountChannelCreditProviderService.hostOf(url);
    }

    /**
     * Map 取值（静态版，供静态辅助方法使用）。
     *
     * @param map 映射
     * @param key 键
     * @return 非空字符串；空串或缺失为 null
     */
    private static String strOf(Map<String, Object> map, String key) {
        return AccountChannelCreditProviderService.strOf(map, key);
    }

    /**
     * 用指定 Key 调上游 /模型，判定该 Key 是否有效（只读、不改库）。
     *
     * <p>入参字段名是 {@code apiUrl / apiKey / protocol}（可选 {@code proxy}、
     * {@code auth_scheme / auth_header / auth_prefix}）。同时兼容旧前端的
     * {@code url}：历史版本发的是 url，而后端只读 apiUrl，会被判成「地址为空」
     * 直接返回失败 —— 测试请求根本不出网，看起来却像是「测了但没报错」。</p>
     *
     * @param body 请求体，不允许为 null
     * @return Api结果 对象
     */
    @Permission("admin")
    @PostMapping("/providers/test-connection")
    public ApiResult<Map<String, Object>> testConnection(@RequestBody Map<String, Object> body) {
        String apiUrl = str(body, "apiUrl");
        if (apiUrl == null) {
            // 兼容旧字段名 url（前端迁移期两种都可能出现）
            apiUrl = str(body, "url");
        }
        if (apiUrl != null) {
            apiUrl = apiUrl.trim();
        }
        String apiKey = str(body, "apiKey");
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        String protocol = str(body, "protocol");
        if (protocol == null) {
            protocol = "openai";
        }
        String proxy = str(body, "proxy");
        Map<String, Object> out = new LinkedHashMap<>(4);
        if (apiUrl == null) {
            out.put("success", false);
            out.put("message", "API地址不能为空");
            return ApiResult.ok(out);
        }
        if (apiKey == null) {
            out.put("success", false);
            out.put("message", "API Key不能为空");
            return ApiResult.ok(out);
        }
        Map<String, Object> result = testSingleKey(protocol, apiUrl, apiKey, UpstreamAuth.ofBody(body), proxy, 0);
        out.put("success", result.get("ok"));
        out.put("message", result.getOrDefault("error", result.getOrDefault("message", "测试完成")));
        out.put("latency", result.get("latency_ms"));
        return ApiResult.ok(out);
    }

    /**
     * 检测 API 地址实际支持什么协议。
     *
     * <p>用户只填一个 baseUrl 时不知道它支持 OpenAI 兼容、Gemini 还是 Claude(CC) 形态。
     * 这里对 4 种协议各探测一次，每种协议都按「api 原生路径 + 该协议自己的前后缀路径」
     * 排一串候选地址一起试（见 {@link #modelListCandidates}）。判定口径：只有 404 才算
     * 「该地址不支持此协议形态」，其余状态（2xx/400/401/403/405/429/5xx）都视为端点存在、
     * 协议形态被支持，按状态码给出「可用 / 不支持 / 连不上」的结果行，前端按行展示。</p>
     *
     * @param body 含 apiUrl / apiKey / proxy / auth_*（协议探测是只读的，不动库）
     * @return results 数组 + foot 汇总文案
     */
    @Permission("admin")
    @PostMapping("/providers/detect-protocol")
    public ApiResult<Map<String, Object>> detectProtocol(@RequestBody Map<String, Object> body) {
        String apiUrl = str(body, "apiUrl");
        if (apiUrl != null) {
            apiUrl = apiUrl.trim();
        }
        String apiKey = str(body, "apiKey");
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        String proxy = str(body, "proxy");
        UpstreamAuth auth = UpstreamAuth.ofBody(body);
        List<Map<String, Object>> results = new ArrayList<>(4);
        probeProtocol(results, "openai", "OpenAI", "openai", apiUrl, apiKey, auth, proxy);
        probeProtocol(results, "openai-response", "OpenAI Response", "openai", apiUrl, apiKey, auth, proxy);
        probeProtocol(results, "anthropic", "Anthropic Claude", "anthropic", apiUrl, apiKey, auth, proxy);
        probeProtocol(results, "gemini", "Gemini", "gemini", apiUrl, apiKey, auth, proxy);
        boolean anyOk = false;
        for (Map<String, Object> r : results) {
            if (Boolean.TRUE.equals(r.get("ok"))) {
                anyOk = true;
                break;
            }
        }
        boolean keyBlank = apiKey == null || apiKey.isBlank();
        String foot;
        if (!anyOk) {
            boolean all404 = true;
            for (Map<String, Object> r : results) {
                if (!String.valueOf(r.getOrDefault("message", "")).contains("404")) {
                    all404 = false;
                    break;
                }
            }
            if (all404) {
                foot = "四个协议都返回 404：该地址没有可用的模型列表端点，请检查 API 地址是否正确";
            } else if (keyBlank) {
                foot = "都没有响应，且还没有填写 API 密钥。请在「API 密钥」中粘贴密钥后再测试";
            } else {
                foot = "四个协议都未探测到模型列表端点（404 或无法连接）：请检查 API 地址是否正确，或该服务商只支持其中某一种协议";
            }
        } else if (keyBlank) {
            foot = "已有协议响应，但未填 API 密钥，模型列表可能为空；粘贴密钥后再检测一次。";
        } else {
            foot = "已标「可用」的协议行即为该地址支持的协议。";
        }
        Map<String, Object> out = new LinkedHashMap<>(4);
        out.put("results", results);
        out.put("foot", foot);
        // 自动适配：顺带识别地址背后的中转网关软件（new-api / sub2api），
        // 创建自定义供应商时当场告知余额将按哪套口径自动查询
        Map<String, Object> gateway = detectRelayGateway(apiUrl, proxy);
        if (gateway != null) {
            out.put("gateway", gateway);
        }
        return ApiResult.ok(out);
    }

    /** 对单个协议发只读探测，结果写入 results。 */
    private void probeProtocol(List<Map<String, Object>> results, String protocol, String label, String icon,
                               String baseUrl, String apiKey, UpstreamAuth auth, String proxy) {
        Map<String, Object> r = new LinkedHashMap<>(6);
        r.put("protocol", protocol);
        r.put("label", label);
        r.put("icon", icon);
        long start = System.currentTimeMillis();
        if (baseUrl == null || baseUrl.isBlank()) {
            r.put("ok", false);
            r.put("message", "API 地址为空");
            r.put("latency_ms", 0);
            results.add(r);
            return;
        }
        // 同一份地址在不同服务商那儿版本前缀不一样（有的要 /v1，有的直接 /models），
        // 所以每个协议都排一串候选路径：逐个试，只有 404 才换下一个。
        List<String> candidates = modelListCandidates(protocol, baseUrl);
        String lastUrl = candidates.isEmpty() ? baseUrl : candidates.get(0);
        int lastStatus = -1;
        try {
            for (String candidate : candidates) {
                String u = candidate;
                // 原生 Gemini 把 key 放查询参数；v1beta/openai 那层是 OpenAI 兼容，走请求头
                boolean geminiQueryKey = "gemini".equals(protocol) && !candidate.contains("/openai/");
                if (geminiQueryKey && apiKey != null && !apiKey.isBlank()) {
                    u += (u.indexOf("?") >= 0 ? "&" : "?") + "key=" + apiKey;
                }
                lastUrl = u;
                HttpRequest.Builder b = HttpRequest.newBuilder(java.net.URI.create(u)).GET().timeout(UPSTREAM_TIMEOUT);
                if ("anthropic".equals(protocol)) {
                    // Anthropic 形态：x-api-key 头 + anthropic-version
                    if (apiKey != null && !apiKey.isBlank()) {
                        b.header("x-api-key", apiKey);
                    }
                    b.header("anthropic-version", "2023-06-01");
                } else if (!"gemini".equals(protocol) || !geminiQueryKey) {
                    // OpenAI 兼容形态：Authorization 头（openai-response 与 v1beta/openai 同理）
                    Map.Entry<String, String> resolved = auth == null ? null
                            : AuthHeaders.resolve(auth.scheme(), auth.header(), auth.prefix(), apiKey);
                    if (resolved != null) {
                        b.header(resolved.getKey(), resolved.getValue());
                    }
                }
                HttpResponse<String> resp = httpClient(proxy).send(b.build(), HttpResponse.BodyHandlers.ofString());
                lastStatus = resp.statusCode();
                if (lastStatus == 404) {
                    // 这层路径没有该协议的模型列表端点，换下一个候选
                    continue;
                }
                fillProbeResult(r, lastStatus, resp.body());
                break;
            }
            if (lastStatus == 404) {
                r.put("ok", false);
                r.put("message", "该地址下没有此协议的模型列表端点（404）");
            }
            // Gemini 的 key 只能放查询参数，展示时掩码，不把凭据打印到屏幕上
            r.put("url", "gemini".equals(protocol) ? maskQueryKey(lastUrl) : lastUrl);
            r.put("latency_ms", System.currentTimeMillis() - start);
        } catch (Exception e) {
            r.put("latency_ms", System.currentTimeMillis() - start);
            String reason = friendlyNetworkReason(e);
            r.put("ok", false);
            r.put("message", reason != null ? reason : "无法连接");
        }
        results.add(r);
    }

    /**
     * 给出该协议的候选探测地址：api 原生路径 + 各协议后缀路径，逐个试。
     *
     * <p>同一个 api 地址在不同服务商那儿挂法不一样，只看一种拼法必然误判。
     * 以 {@code https://api.mosi.cn} 为例：OpenAI 端点在 {@code /v1/chat/completions}
     * 与 {@code /v1/models}（403 也算存在），Claude/CC 端点在 {@code /v1/messages}，
     * 而 {@code /models}、{@code /v1beta/models}、{@code /cc/*}、{@code /gemini/*} 都是 404。
     * 旧实现 OpenAI 只拼 {@code /models} → 404 → 界面上只剩「Claude 支持」。</p>
     *
     * <p>所以每个协议都排一整串候选（api 原生 /v1 路径 + 该协议自己的前缀路径），
     * 探测循环里只有 404 才换下一个，其余状态都算端点存在。</p>
     *
     * @param protocol 协议名（openai / openai-response / anthropic / gemini）
     * @param baseUrl  用户填的地址
     * @return 依次尝试的完整地址（已去重保序）
     */
    private static List<String> modelListCandidates(String protocol, String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        List<String> out = new ArrayList<>(8);
        if ("gemini".equals(protocol)) {
            // 原生 Gemini 只有 v1beta 这条线；v1beta/openai 是 Google 官方 OpenAI 兼容层。
            // 不能用 /v1/models 兜底：那是 OpenAI 端点，会把 Gemini 行误判成支持。
            if (base.endsWith("/v1beta")) {
                out.add(base + "/models");
                out.add(base + "/openai/models");
            } else {
                out.add(base + "/v1beta/models");
                out.add(base + "/v1beta/openai/models");
            }
            out.add(base + "/gemini/v1beta/models");
            out.add(base + "/gemini/models");
        } else if ("anthropic".equals(protocol)) {
            // Claude / CC：原生 /v1/messages；模型列表在 /v1/models
            if (base.endsWith("/v1")) {
                out.add(base + "/messages");
                out.add(base + "/models");
            } else {
                out.add(base + "/v1/models");
                out.add(base + "/v1/messages");
                out.add(base + "/models");
            }
            out.add(base + "/cc/v1/messages");
            out.add(base + "/cc/models");
            out.add(base + "/cc/v1/models");
        } else {
            // OpenAI / Responses：原生 /v1/models 与 /v1/chat/completions，再试 openai 前缀形态
            if (base.endsWith("/v1") || base.endsWith("/v2") || base.endsWith("/v3")) {
                out.add(base + "/models");
                out.add(base + "/chat/completions");
            } else {
                out.add(base + "/v1/models");
                out.add(base + "/models");
                out.add(base + "/v1/chat/completions");
            }
            out.add(base + "/openai/v1/models");
            out.add(base + "/openai/models");
            out.add(base + "/openai/v1/chat/completions");
        }
        List<String> unique = new ArrayList<>(out.size());
        for (String u : out) {
            if (!unique.contains(u)) {
                unique.add(u);
            }
        }
        return unique;
    }

    /**
     * 按状态码判定探测结论：只有 404 算「没有这个端点」，其余状态都说明端点存在。
     *
     * @param r      结果行
     * @param st     HTTP 状态码
     * @param body   响应体
     */
    private static void fillProbeResult(Map<String, Object> r, int st, String body) {
        if (st >= 200 && st < 300) {
            int count = countModelIds(body);
            r.put("ok", true);
            r.put("message", count > 0 ? "可用（" + count + " 个模型）" : "连接成功但没有可用试用的模型");
        } else if (st == 401) {
            r.put("ok", true);
            r.put("message", "端点存在，API Key 无效或已过期（401）");
        } else if (st == 400) {
            // 探测用 GET 打对话/消息端点时，不少网关先回 400「参数不对」——端点本身是通的
            r.put("ok", true);
            r.put("message", "端点存在，探测请求缺少必要参数（400）");
        } else if (st == 403) {
            r.put("ok", true);
            r.put("message", "端点存在，但无权限访问（403）");
        } else if (st == 405) {
            r.put("ok", true);
            r.put("message", "端点存在，但不接受该探测方法（405）");
        } else if (st == 429) {
            r.put("ok", true);
            r.put("message", "端点存在，但请求过于频繁（429）");
        } else {
            r.put("ok", true);
            r.put("message", "端点存在，供应商接口返回 " + st);
        }
    }

    /**
     * 把地址里 {@code key=...} 这类凭据参数掩码掉，只留前 3 位。
     *
     * <p>检测结果会把整条探测地址渲染到界面上，Gemini 形态的 key 只能放在
     * 查询参数里 —— 不掩码就等于把凭据打印在屏幕上。</p>
     *
     * @param url 原始探测地址
     * @return 掩码后的地址
     */
    private static String maskQueryKey(String url) {
        if (url == null) {
            return null;
        }
        return url.replaceAll("([?&](?:key|api_key|apikey|token)=)([^&]{3})[^&]*", "$1$2***");
    }

    /** 粗略统计模型列表 JSON 里的条目数（探测语义，不做完整解析）。 */
    private static int countModelIds(String body) {
        if (body == null || body.isBlank()) {
            return 0;
        }
        int n = 0;
        String key = "\"id\"";
        int from = 0;
        while ((from = body.indexOf(key, from)) >= 0) {
            n++;
            from += key.length();
        }
        return n;
    }

    /**
     * 测试指定提供者模型的连通性延迟。
     *
     * <p>模型管理卡片的模型来自 {@code /api/providers} 的
     * {@code provider_id + model} 复合主键，不是旧 {@code sys_ai_model}
     * 的数字主键，因此不能复用 {@code /v2/models/{id}/test-latency}。
     * 这里用第一个可用 Key 请求上游模型目录并测量耗时，供云端模型卡片展示。
     * 成功结果写入该模型 metrics 的 {@code probe_latency_ms} 和 {@code latency_ms}，
     * 列表接口会优先回读模型自身指标，刷新后仍能显示最近一次实测延迟。</p>
     *
     * @param providerId 提供者标识
     * @param modelName 模型名
     * @return 延迟测试结果
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/models/{model_name}/test-latency")
    public ApiResult<Map<String, Object>> testProviderModelLatency(
            @PathVariable("provider_id") String providerId,
            @PathVariable("model_name") String modelName) {
        SysAccountChannel provider = requireProvider(providerId);
        SysAccountChannelModel model = accountChannelModelService.find(providerId, modelName);
        if (model == null) {
            throw new ApiException(ApiErrorCode.NOT_FOUND, "模型不存在: " + modelName);
        }
        List<String> keys = extractAllKeys(provider.getCredentials());
        if (keys.isEmpty()) {
            Map<String, Object> noKey = new LinkedHashMap<>(3);
            noKey.put("success", false);
            noKey.put("message", "提供者未配置 API Key");
            noKey.put("latency", null);
            return ApiResult.ok(noKey);
        }
        Map<String, Object> result = testSingleKey(provider.getPlatform(), provider.getBaseUrl(),
                keys.get(0), UpstreamAuth.of(provider.getAuthScheme(), provider.getExtra()),
                provider.getProxy(), 0);
        Object latency = result.get("latency_ms");
        if (Boolean.TRUE.equals(result.get("ok"))) {
            Map<String, Object> metrics = model.getMetrics() != null
                    ? new LinkedHashMap<>(model.getMetrics())
                    : new LinkedHashMap<>(4);
            metrics.put("probe_latency_ms", latency);
            metrics.put("latency_ms", latency);
            model.setMetrics(metrics);
            model.setUpdatedAt(System.currentTimeMillis());
            accountChannelModelService.updateByKey(model);
        }
        Map<String, Object> out = new LinkedHashMap<>(5);
        out.put("provider_id", providerId);
        out.put("model", modelName);
        out.put("success", result.get("ok"));
        out.put("message", result.getOrDefault("error", result.getOrDefault("message", "测试完成")));
        out.put("latency", latency);
        return ApiResult.ok(out);
    }

    /**
     * 用指定 Key 调上游 /模型，判定该 Key 是否有效（只读、不改库）。
    */
    private Map<String, Object> testSingleKey(String platform, String baseUrl, String apiKey,
                                              UpstreamAuth auth, String proxy, int index) {
        Map<String, Object> r = new LinkedHashMap<>(6);
        r.put("index", index);
        r.put("key_mask", maskKey(apiKey));
        long latencyStart = System.currentTimeMillis();
        try {
            if (baseUrl == null || baseUrl.isBlank()) {
                r.put("ok", false);
                r.put("error", "base_url 未配置");
                r.put("latency_ms", System.currentTimeMillis() - latencyStart);
                return r;
            }
            Map<String, Object> fakeCreds = new LinkedHashMap<>(2);
            fakeCreds.put("api_key", apiKey);
            // 协议判定必须与 fetchModelsFromUpstream 完全一致：平台为 google 时走
            // ?key= 查询参数，此前只认 "gemini"，导致 Google 的有效 Key 被按
            // Authorization: Bearer 发出去，上游回 401，界面误报「API Key 无效」。
            String platformLower = platform == null ? "" : platform.toLowerCase();
            boolean googleProtocol = platformLower.contains("gemini") || platformLower.contains("google");
            List<Map<String, Object>> models = requestUpstreamModels(baseUrl, apiKey, googleProtocol, proxy, auth, platform);
            r.put("latency_ms", System.currentTimeMillis() - latencyStart);
            if (models == null) {
                // 404 / 网络失败：只说明「读不到模型列表」，不能断言 Key 无效
                r.put("ok", false);
                r.put("error", "无法从上游读取模型列表（地址或网络异常），未能校验 Key");
            } else {
                // 200 即使返回空列表也说明鉴权已通过，Key 有效；
                // 原实现把空列表判失败，导致有效 Key 被误报。
                r.put("ok", true);
                r.put("model_count", models.size());
                if (models.isEmpty()) {
                    r.put("message", "Key 校验通过，但上游未返回模型列表");
                }
            }
        } catch (Exception e) {
            r.put("latency_ms", System.currentTimeMillis() - latencyStart);
            r.put("ok", false);
            r.put("error", e.getMessage() != null ? e.getMessage() : e.toString());
        }
        return r;
    }

    /**
     * 脱敏 Key：仅保留前 6 位 + 后 4 位，避免明文回显。
     *
     * @param key Key
     * @return maskKey的结果
     */
    private static String maskKey(String key) {
        return com.chua.starter.account.channel.view.AccountChannelView.maskKey(key);
    }

    /**
     * 提取凭证中全部 Key（api_Key 数组 + api_Key 标量，去重保序）。
     *
     * @param credentials 凭证
     * @return extract全部Key的结果
     */
    private List<String> extractAllKeys(Map<String, Object> credentials) {
        return creditCredentialService.extractAllKeys(credentials);
    }

    // ==================== 路由组 ====================

    /**
     * 路由组成员候选：已加入模型库、且用户能在模型页看到的模型。
     *
     * <p>候选集必须与 {@link #listProviders()} 的可见口径一致，否则会出现
     * 「模型页只有 3 个模型，挑选成员却冒出几十个」：渠道管理给每个 OAuth 渠道
     * 镀的那行 provider 在模型页是隐藏的，但它下面的模型行仍然 enabled，
     * 直接按 enabled 查就会把它们当候选。</p>
     *
     * @param keyword 模型名关键字
     * @return 候选列表
     */
    @GetMapping("/router-groups/candidates")
    public ApiResult<List<Map<String, Object>>> listRouterGroupCandidates(
            @RequestParam(value = "keyword", required = false) String keyword) {
        boolean onnxVisible = com.chua.starter.ai.support.util.AiUserContext.isAdmin();
        List<Map<String, Object>> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SysAccountChannelModel row : routerGroupService.searchMemberCandidates(keyword)) {
            SysAccountChannel owner = accountChannelService.find(row.getProviderId());
            if (owner == null || ProviderRouteTargets.isRouterGroup(owner.getPlatform())) {
                continue;
            }
            // 供应商本身停用 → 它的模型在会话里也选不到，不能进候选
            if (Boolean.FALSE.equals(owner.getEnabled())) {
                continue;
            }
            // 与模型页同一口径：渠道 OAuth 镀铬行（非免登录渠道）在模型页不展示；
            // chat-<渠道> 免登录行与免费渠道行一样保留
            if (com.chua.starter.account.channel.support.AccountChannelPlatforms.isOAuthChannelRow(owner)
                    && !com.chua.starter.account.channel.support.AccountChannelPlatforms.isFreeChannelRow(owner)) {
                continue;
            }
            if (isOnnxRow(owner) && !onnxVisible) {
                continue;
            }
            String key = row.getProviderId() + ":" + row.getModel();
            if (!seen.add(key)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("provider_id", row.getProviderId());
            item.put("provider_name", owner.getName());
            item.put("platform", owner.getPlatform());
            item.put("model", row.getModel());
            item.put("alias", row.getAlias());
            item.put("enabled", row.getEnabled());
            // 挑选成员时要能判断「这个模型能干什么、吃多少、多少钱」
            item.put("description", row.getDescription());
            item.put("family", row.getFamily());
            item.put("context_window", row.getContextWindow());
            item.put("max_tokens", row.getMaxTokens());
            item.put("metrics", row.getMetrics());
            item.put("capabilities", row.getCapabilities());
            item.put("effort", routerGroupService.readEffort(row));
            items.add(item);
        }
        return ApiResult.ok(items);
    }

    /**
     * 读取路由组实时决策快照（供管理页的实时连线视图使用）。
     *
     * <p>只读内存快照：进程重启后为空，视图显示「等待请求」即可。不落库、不改配置。</p>
     *
     * @param providerId 路由组供应商 ID
     * @return 最近决策（最新在前）
     */
    @GetMapping("/providers/{provider_id}/router-group/live")
    public ApiResult<Map<String, Object>> getRouterGroupLive(@PathVariable("provider_id") String providerId) {
        SysAccountChannel provider = requireProvider(providerId);
        if (!routerGroupService.isRouterGroup(provider)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "该供应商不是路由组: " + providerId);
        }
        List<Map<String, Object>> items = new ArrayList<>(8);
        for (com.chua.common.support.ai.chat.aggregate.RouterGroupActivity.Decision d
                : com.chua.common.support.ai.chat.aggregate.RouterGroupActivity.recent(providerId)) {
            Map<String, Object> item = new LinkedHashMap<>(8);
            item.put("member_label", d.memberLabel());
            item.put("member_model", d.memberModel());
            item.put("at", d.at());
            item.put("success", d.success());
            item.put("cost_ms", d.costMs());
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>(4);
        result.put("decisions", items);
        result.put("server_time", System.currentTimeMillis());
        return ApiResult.ok(result);
    }

    /**
     * 读取路由组配置（成员顺序 / 策略 / 每模型 effort）。
     *
     * @param providerId 路由组供应商 ID
     * @return 配置
     */
    @GetMapping("/providers/{provider_id}/router-group")
    public ApiResult<Map<String, Object>> getRouterGroup(@PathVariable("provider_id") String providerId) {
        SysAccountChannel provider = requireProvider(providerId);
        if (!routerGroupService.isRouterGroup(provider)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "该供应商不是路由组: " + providerId);
        }
        com.chua.common.support.ai.chat.aggregate.RouterGroupSetting setting =
                routerGroupService.readSetting(provider);
        Map<String, Object> result = new LinkedHashMap<>(4);
        result.put("setting", routerGroupService.toResponse(setting));
        result.put("members", routerGroupService.describeMembers(setting));
        return ApiResult.ok(result);
    }

    /**
     * 路由拓扑快照：一次请求拿齐「入站 AppKey → 网关（路由组）→ 上游成员」三层，
     * 供独立的路由页画连线与命中高亮。
     *
     * <p>为什么做聚合端点：拓扑页每 2 秒刷新一次，如果让前端分别打
     * {@code router-group}、{@code router-group/live}、流量聚合三个接口，
     * 三层数据来自不同时刻，连线会「对不上人」。这里在同一个请求里完成读取，
     * 各层的时序一致。</p>
     *
     * <p>数据来源都是现成的：配置与成员来自 {@link RouterGroupService}，
     * 实时命中来自内存 {@code RouterGroupActivity}（进程内最近 20 条），
     * 入站流量来自 {@code sys_ai_service_access_log} 的按 AppKey 聚合。</p>
     *
     * @param providerId  路由组供应商 ID
     * @param windowHours 入站流量回看窗口（小时，1~720，默认 1）
     * @param keyLimit    入站 AppKey 最多返回条数（1~50，默认 8）
     * @return 拓扑快照
     */
    @GetMapping("/providers/{provider_id}/router-group/topology")
    public ApiResult<Map<String, Object>> getRouterGroupTopology(
            @PathVariable("provider_id") String providerId,
            @RequestParam(value = "window_hours", required = false, defaultValue = "1") int windowHours,
            @RequestParam(value = "key_limit", required = false, defaultValue = "8") int keyLimit) {
        SysAccountChannel provider = requireProvider(providerId);
        if (!routerGroupService.isRouterGroup(provider)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "该供应商不是路由组: " + providerId);
        }
        int hours = Math.min(Math.max(windowHours, 1), 720);
        int limit = Math.min(Math.max(keyLimit, 1), 50);
        long nowMs = System.currentTimeMillis();

        com.chua.common.support.ai.chat.aggregate.RouterGroupSetting setting =
                routerGroupService.readSetting(provider);
        List<Map<String, Object>> members = routerGroupService.describeMembers(setting);

        // 内存决策：进程重启后为空，视图显示「等待请求」即可
        List<com.chua.common.support.ai.chat.aggregate.RouterGroupActivity.Decision> decisions =
                com.chua.common.support.ai.chat.aggregate.RouterGroupActivity.recent(providerId);
        List<Map<String, Object>> decisionItems = new ArrayList<>(decisions.size());
        Map<String, long[]> hitsByLabel = new HashMap<>(8);
        for (com.chua.common.support.ai.chat.aggregate.RouterGroupActivity.Decision d : decisions) {
            Map<String, Object> item = new LinkedHashMap<>(8);
            item.put("member_label", d.memberLabel());
            item.put("member_model", d.memberModel());
            item.put("at", d.at());
            item.put("success", d.success());
            item.put("cost_ms", d.costMs());
            decisionItems.add(item);
            long[] stat = hitsByLabel.computeIfAbsent(d.memberLabel(), k -> new long[3]);
            stat[0] = stat[0] + 1;
            if (d.success()) {
                stat[1] = stat[1] + 1;
                // 平均耗时只统计成功样本：把超时/失败的长尾算进去，「这条通道 8s」实际是
                // 「一半请求直接失败」，会误导排障时误判为上游慢
                stat[2] = stat[2] + Math.max(d.costMs(), 0);
            }
        }

        List<Map<String, Object>> upstreams = new ArrayList<>(members.size());
        for (Map<String, Object> member : members) {
            Map<String, Object> item = new LinkedHashMap<>(member);
            String label = member.get("label") == null ? null : String.valueOf(member.get("label"));
            long[] stat = label == null ? null : hitsByLabel.get(label);
            long hits = stat == null ? 0 : stat[0];
            long ok = stat == null ? 0 : stat[1];
            long totalCost = stat == null ? 0 : stat[2];
            item.put("hits", hits);
            item.put("success_hits", ok);
            item.put("avg_cost_ms", ok == 0 ? null : Math.round((double) totalCost / ok));
            item.put("hit_rate", decisions.size() == 0 ? null
                    : Math.round(hits * 1000.0 / decisions.size()) / 10.0);
            upstreams.add(item);
        }

        Map<String, Object> group = new LinkedHashMap<>(8);
        group.put("provider_id", provider.getProviderId());
        group.put("name", provider.getName());
        group.put("platform", provider.getPlatform());
        group.put("member_count", members.size());
        Map<String, Object> settingView = routerGroupService.toResponse(setting);
        settingView.forEach(group::putIfAbsent);

        Map<String, Object> gateway = new LinkedHashMap<>(8);
        gateway.put("provider_id", provider.getProviderId());
        gateway.put("name", provider.getName());
        gateway.put("platform", provider.getPlatform());

        Map<String, Object> inbound = buildInboundTraffic(nowMs, hours, limit, providerId);

        Map<String, Object> result = new LinkedHashMap<>(8);
        result.put("group", group);
        result.put("gateway", gateway);
        result.put("inbound", inbound);
        result.put("upstreams", upstreams);
        result.put("decisions", decisionItems);
        result.put("window_hours", hours);
        result.put("server_time", nowMs);
        return ApiResult.ok(result);
    }

    /**
     * 入站流量：按 AppKey 聚合近 {@code hours} 小时的请求，并回填 AppKey 的身份与配额。
     *
     * <p>归属口径：只有管理员能看到全部 Key 的流量；普通用户与无身份的机器调用都按
     * 「自己的 Key / 无主 Key」收敛（判定写在 mapper 的 {@code trafficScope} 里，
     * 因为过滤依赖 AppKey 台账而不是日志的 {@code user_id}）。此前这里没有任何归属过滤，
     * 任何登录用户都能从拓扑页看到别人 Key 的调用次数、token 与余额。</p>
     *
     * @param nowMs       当前时间（毫秒）
     * @param hours       回看窗口（小时）
     * @param limit       最多返回的 AppKey 数
     * @param routerGroup 路由组供应商 ID（拓扑页当前选中的组）
     * @return 入站节点数据
     */
    private Map<String, Object> buildInboundTraffic(long nowMs, int hours, int limit, String routerGroup) {
        LocalDateTime since = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(nowMs - hours * 3600_000L), ZoneId.systemDefault());
        boolean restrictOwner = !com.chua.starter.ai.support.util.AiUserContext.isAdmin();
        String ownerUserId = com.chua.starter.ai.support.util.AiUserContext.currentUserId();
        Map<String, Object> inbound = new LinkedHashMap<>(8);
        inbound.put("window_hours", hours);
        List<Map<String, Object>> keys = new ArrayList<>(limit);
        try {
            List<com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper.AppKeyTrafficRow> rows =
                    accessLogMapper.selectAppKeyTraffic(since, routerGroup, restrictOwner, ownerUserId, limit);
            // 身份一次性批量取：8 个 Key = 8 条 selectByAppKey 会把这个 2 秒轮询的页面
            // 变成 8 倍数据库压力，且各 Key 的身份来自不同时刻
            Map<String, com.chua.starter.ai.support.entity.SysAiAppKey> identities = loadAppKeyIdentities(rows);
            for (com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper.AppKeyTrafficRow row : rows) {
                Map<String, Object> item = new LinkedHashMap<>(12);
                item.put("app_key", maskAppKey(row.appKey()));
                item.put("calls", row.calls() == null ? 0 : row.calls());
                item.put("success_calls", row.successCalls() == null ? 0 : row.successCalls());
                item.put("tokens", row.tokens() == null ? 0 : row.tokens());
                item.put("avg_latency_ms", row.avgLatencyMs() == null ? null : Math.round(row.avgLatencyMs()));
                item.put("last_at", toMillis(row.lastAt()));
                applyAppKeyIdentity(item, identities.get(row.appKey()));
                keys.add(item);
            }
            com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper.TrafficTotalRow total =
                    accessLogMapper.selectTrafficTotal(since, routerGroup, restrictOwner, ownerUserId);
            Map<String, Object> totalView = new LinkedHashMap<>(8);
            totalView.put("calls", total == null || total.calls() == null ? 0 : total.calls());
            totalView.put("success_calls", total == null || total.successCalls() == null ? 0 : total.successCalls());
            totalView.put("tokens", total == null || total.tokens() == null ? 0 : total.tokens());
            totalView.put("avg_latency_ms", total == null || total.avgLatencyMs() == null
                    ? null : Math.round(total.avgLatencyMs()));
            totalView.put("last_at", total == null ? null : toMillis(total.lastAt()));
            inbound.put("total", totalView);
        } catch (Exception e) {
            // 拓扑页只是观测视图：日志表结构异常不能把整个页面打挂
            log.warn("读取入站流量聚合失败: {}", e.getMessage());
            Map<String, Object> totalView = new LinkedHashMap<>(4);
            totalView.put("calls", 0);
            totalView.put("success_calls", 0);
            totalView.put("tokens", 0);
            totalView.put("avg_latency_ms", null);
            totalView.put("last_at", null);
            inbound.put("total", totalView);
        }
        inbound.put("keys", keys);
        return inbound;
    }

    /**
     * 批量读取 AppKey 台账身份。
     *
     * @param rows 聚合行
     * @return appKey 值 → 台账行；查不到的不在 Map 里
     */
    private Map<String, com.chua.starter.ai.support.entity.SysAiAppKey> loadAppKeyIdentities(
            List<com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper.AppKeyTrafficRow> rows) {
        if (CollectionUtils.isEmpty(rows)) {
            return java.util.Collections.emptyMap();
        }
        List<String> appKeys = new ArrayList<>(rows.size());
        for (com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper.AppKeyTrafficRow row : rows) {
            if (row.appKey() != null && !row.appKey().isBlank()) {
                appKeys.add(row.appKey());
            }
        }
        if (appKeys.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        List<com.chua.starter.ai.support.entity.SysAiAppKey> found = appKeyMapper.selectList(
                new LambdaQueryWrapper<com.chua.starter.ai.support.entity.SysAiAppKey>()
                        .in(com.chua.starter.ai.support.entity.SysAiAppKey::getAppKey, appKeys));
        Map<String, com.chua.starter.ai.support.entity.SysAiAppKey> result =
                new HashMap<>(Math.max(found.size(), 4));
        for (com.chua.starter.ai.support.entity.SysAiAppKey key : found) {
            result.put(key.getAppKey(), key);
        }
        return result;
    }

    /**
     * AppKey 打码：只保留前 6 位与后 4 位。
     *
     * <p>拓扑页只需要「认得是哪把钥匙」，不需要完整凭据。此前把完整 app_key 塞进
     * 响应体和 DOM 的 {@code title} 属性，任何能打开这个页面的账号都能顺手抄走凭据。</p>
     *
     * @param appKey 原始 AppKey，可为 null
     * @return 打码后的展示串
     */
    private static String maskAppKey(String appKey) {
        if (appKey == null || appKey.isBlank()) {
            return appKey;
        }
        int len = appKey.length();
        if (len <= 10) {
            return appKey.substring(0, Math.min(3, len)) + "****";
        }
        return appKey.substring(0, 6) + "****" + appKey.substring(len - 4);
    }

    /**
     * 把 AppKey 台账行的名称、余额、配额回填进入站节点。
     *
     * @param item 入站节点
     * @param key  AppKey 台账行，可为 null（日志里的 Key 已被删除）
     */
    private void applyAppKeyIdentity(Map<String, Object> item,
                                     com.chua.starter.ai.support.entity.SysAiAppKey key) {
        if (key == null) {
            item.put("name", null);
            item.put("orphan", true);
            return;
        }
        item.put("name", key.getName());
        item.put("status", key.getStatus());
        item.put("group_id", key.getGroupId());
        item.put("balance", key.getBalance());
        item.put("total_cost", key.getTotalCost());
        item.put("total_tokens", key.getTotalTokens());
        item.put("max_tokens", key.getMaxTokens());
        item.put("use_count", key.getUseCount());
        item.put("max_use", key.getMaxUse());
        item.put("expire_datetime", key.getExpireDatetime() == null ? null : toMillis(key.getExpireDatetime()));
        item.put("overdraft_enabled", key.getOverdraftEnabled());
    }

    /**
     * 本地时间 → 毫秒时间戳（前端统一按毫秒比较新旧）。
     *
     * @param time 本地时间，可为 null
     * @return 毫秒时间戳；{@code null} 原样返回
     */
    private static Long toMillis(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /**
     * 保存路由组配置：成员（新增 / 移除 / 顺序）、策略与每模型 effort。
     *
     * <p>成员一律来自「已添加的模型库」：{@code members} 里出现的每一行都必须能在
     * {@code sys_account_channel_model} 里查到，否则整批拒绝 —— 避免配置上引用一个不存在的模型，
     * 直到真正调用时才失败。写入后让该路由组的客户端缓存立即失效。</p>
     *
     * @param providerId 路由组供应商 ID
     * @param body       配置（members / strategy / on_rate_limit / on_slow / on_busy / on_context …）
     * @return 保存后的配置
     */
    @Permission("admin")
    @PutMapping("/providers/{provider_id}/router-group")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> saveRouterGroup(@PathVariable("provider_id") String providerId,
                                                          @RequestBody Map<String, Object> body) {
        SysAccountChannel provider = requireProvider(providerId);
        if (!routerGroupService.isRouterGroup(provider)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "该供应商不是路由组: " + providerId);
        }
        List<com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member> members =
                parseRouterGroupMembers(providerId, body);
        com.chua.common.support.ai.chat.aggregate.RouterGroupSetting setting =
                routerGroupService.applyRequest(provider, body, members);
        // extra 列由账号模块统一写入（带 JacksonTypeHandler，不会退化成 BLOB 字节）
        accountChannelService.updateExtra(providerId, routerGroupService.writeSetting(provider, setting));
        modelClientResolver.invalidateRouterGroup(providerId);
        Map<String, Object> result = new LinkedHashMap<>(4);
        result.put("setting", routerGroupService.toResponse(setting));
        result.put("members", routerGroupService.describeMembers(setting));
        log.info("保存路由组配置 provider={} 成员={} 策略={}", providerId,
                members.size(), setting.getStrategy());
        return ApiResult.ok(result);
    }

    /**
     * 调整路由组成员顺序（前端拖拽后调用）。
     *
     * @param providerId 路由组供应商 ID
     * @param body       含 {@code labels} 数组（{@code providerId:model}，新顺序）
     * @return 保存后的配置
     */
    @Permission("admin")
    @PutMapping("/providers/{provider_id}/router-group/order")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> reorderRouterGroup(@PathVariable("provider_id") String providerId,
                                                             @RequestBody Map<String, Object> body) {
        SysAccountChannel provider = requireProvider(providerId);
        if (!routerGroupService.isRouterGroup(provider)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "该供应商不是路由组: " + providerId);
        }
        @SuppressWarnings("unchecked")
        List<String> labels = body == null ? null : (List<String>) body.get("labels");
        if (CollectionUtils.isEmpty(labels)) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "labels 不能为空");
        }
        com.chua.common.support.ai.chat.aggregate.RouterGroupSetting setting =
                routerGroupService.readSetting(provider);
        Map<String, com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member> byLabel =
                new LinkedHashMap<>();
        for (com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member m : setting.getMembers()) {
            byLabel.put(m.label(), m);
        }
        List<com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member> ordered = new ArrayList<>();
        for (String label : labels) {
            com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member m = byLabel.remove(label);
            if (m != null) {
                ordered.add(m);
            }
        }
        // 未出现在新顺序里的成员按原相对顺序补齐，不允许因排序丢成员
        ordered.addAll(byLabel.values());
        setting.setMembers(ordered);
        // extra 列由账号模块统一写入（带 JacksonTypeHandler）
        accountChannelService.updateExtra(providerId, routerGroupService.writeSetting(provider, setting));
        modelClientResolver.invalidateRouterGroup(providerId);
        Map<String, Object> result = new LinkedHashMap<>(4);
        result.put("setting", routerGroupService.toResponse(setting));
        result.put("members", routerGroupService.describeMembers(setting));
        return ApiResult.ok(result);
    }

    /**
     * 解析请求体里的成员数组，逐个校验「确实已加入模型库」。
     *
     * @param groupId 路由组 ID（用于拒绝自引用）
     * @param body    请求体
     * @return 成员列表（保持请求顺序）
     */
    private List<com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member> parseRouterGroupMembers(
            String groupId, Map<String, Object> body) {
        Object raw = body == null ? null : body.get("members");
        List<com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member> members = new ArrayList<>();
        if (!(raw instanceof List<?> list)) {
            return members;
        }
        Set<String> seen = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            String memberProviderId = m.get("provider_id") == null ? null : m.get("provider_id").toString().trim();
            String model = m.get("model") == null ? null : m.get("model").toString().trim();
            if (StringUtils.isEmpty(memberProviderId) || model == null || model.isEmpty()) {
                throw new ApiException(ApiErrorCode.INVALID_PARAM, "成员必须同时给出 provider_id 与 model");
            }
            if (groupId.equals(memberProviderId)) {
                throw new ApiException(ApiErrorCode.INVALID_PARAM, "路由组不能把自己加入成员: " + model);
            }
            SysAccountChannel owner = accountChannelService.find(memberProviderId);
            if (owner == null || ProviderRouteTargets.isRouterGroup(owner.getPlatform())) {
                throw new ApiException(ApiErrorCode.INVALID_PARAM,
                        "成员必须是已添加的模型: " + memberProviderId + ":" + model);
            }
            if (!routerGroupService.memberExists(memberProviderId, model)) {
                throw new ApiException(ApiErrorCode.NOT_FOUND,
                        "成员模型不在模型库中或已停用: " + memberProviderId + ":" + model);
            }
            String label = memberProviderId + ":" + model;
            if (!seen.add(label)) {
                continue;
            }
            String effort = m.get("effort") == null ? null : m.get("effort").toString().trim();
            int weight = parseRouterWeight(m.get("weight"));
            Boolean free = m.get("free") == null ? null : Boolean.valueOf(m.get("free").toString());
            Long expireAt = parseRouterLong(m.get("expire_at"));
            members.add(new com.chua.common.support.ai.chat.aggregate.RouterGroupSetting.Member(
                    memberProviderId, model, true, weight,
                    StringUtils.isEmpty(effort) ? null : effort, free, expireAt));
        }
        return members;
    }

    /**
     * 解析成员权重，非法值回落到 1。
     *
     * @param value 原始值
     * @return 权重（至少 1）
     */
    private int parseRouterWeight(Object value) {
        if (value == null) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(value.toString().trim()));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /**
     * 解析可空长整数，非法值按无值处理。
     *
     * @param value 原始值
     * @return 长整数或 null
     */
    private Long parseRouterLong(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ==================== 模型 协议 ====================

    /**
     * 模型协议能力清单（服务端运营默认）。
     *
     * @param preset  平台预设
     * @param task    请求任务
     * @param baseUrl 已存在 提供者 URL 提示
     * @return ModelProtocolManifestResponse
     */
    @GetMapping("/model-protocols")
    public ApiResult<Map<String, Object>> modelProtocols(@RequestParam String preset,
                                                         @RequestParam String task,
                                                         @RequestParam(required = false) String base_url) {
        return ApiResult.ok(buildManifest(preset, task, base_url));
    }

    /**
     * 构造 提供者响应（含模型行与连接档案）。
     */
    private Map<String, Object> toProviderResponse(SysAccountChannel provider,
                                                   List<SysAccountChannelModel> models,
                                                   List<SysAccountChannelConnection> connections) {
        return accountChannelView.toResponse(provider, models, connections);
    }

    /**
     * 构造 提供者模型响应（含任务能力数组），并从缓存快照合并价格/延迟/速度等指标。
     * @param provider 提供者
     * @param model 模型
     * @return 转为提供者模型响应的结果
     */
    private Map<String, Object> toProviderModelResponse(SysAccountChannel provider, SysAccountChannelModel model) {
        return accountChannelModelView.toResponse(provider, model);
    }


    // ==================== 实体构建 ====================

    /**
     * 由模型输入构造模型实体（新建）。
     * @param providerId 提供者标识
     * @param input 输入
     * @param now now
     * @return 转为模型实体的结果
     */
    @SuppressWarnings("unchecked")
    private SysAccountChannelModel toModelEntity(String providerId, Map<String, Object> input, long now) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.toModelEntity(providerId, input, now, requireStr(input, "model"));
    }

    /**
     * 用采集到的模型指标补全模型参数。
     *
     * <p>在模型<strong>新增、批量导入或改名后</strong>调用，两级补齐：</p>
     * <ol>
     *   <li>AA 指标（上下文长度、输出上限、价格、各类评分）→ 实体列与 metrics JSON；</li>
     *   <li>服务商指标端点（Models.dev 等 {@link ChatClientIndicator}）→ 按模型名匹配，
     *       回填 family / knowledge / release_date / last_updated / modalities / 能力开关
     *       实体列与 metrics JSON。</li>
     * </ol>
     *
     * <p><b>只在未配置时回填</b>：{@code contextWindow} / {@code maxTokens} 及新增的
     * 指标实体列为 {@code null}（用户未填）才写入；用户已显式配置的值一律保留，不被采集数据覆盖。
     * 指标本身以 {@code putIfNotNull} 写入，采集侧无值时不会产生空字段。</p>
     *
     * @param provider 服务商行（用于解析指标端点）
     * @param model    模型实体（就地修改）
     * @return 是否有字段被回填
     */
    private boolean enrichFromMetrics(SysAccountChannel provider, SysAccountChannelModel model) {
        return modelMetadataService.enrichFromMetrics(provider, model);
    }

    /**
     * 按模型名从服务商指标端点查指标快照（新增/编辑模型页「自动获取」用）。
     *
     * <p>精确匹配 → 归一化键匹配 → 归一化前缀包含匹配三级；未收录返回 null。</p>
     *
     * @param provider  服务商行
     * @param modelName 模型名
     * @return 指标快照（Models.dev 等 indicator 的标准键），未找到返回 null
     */
    private Map<String, Object> findIndicatorMetrics(SysAccountChannel provider, String modelName) {
        return modelMetadataService.findIndicatorMetrics(provider, modelName);
    }


    /**
     * 把模型输入应用到已有实体（更新，替换完整能力集）。
     * @param e e
     * @param input 输入
     */
    @SuppressWarnings("unchecked")
    private void applyModelInput(SysAccountChannelModel e, Map<String, Object> input) {
        com.chua.starter.account.channel.support.AccountChannelModelInput.applyModelInput(e, input);
    }


    // ==================== 模型协议清单 ====================

    /**
     * 构建manifest。
     * @param preset preset
     * @param task 任务
     * @param baseUrl baseurl
     * @return 构建manifest的结果
     */
    private Map<String, Object> buildManifest(String preset, String task, String baseUrl) {
        // 前端 preset 可能传大写形式（如 Zhipu），统一转小写后匹配
        String presetKey = preset == null ? null : preset.toLowerCase();
        ProtocolPreset pp = PROTOCOL_PRESETS.getOrDefault(presetKey,
                new ProtocolPreset(presetKey != null ? presetKey : "custom", "https://api.openai.com/v1"));
        // 本地模型（Ollama/ONNX）无需鉴权
        boolean localModel = presetKey != null && (presetKey.contains("ollama") || presetKey.contains("onnx"));
        String defaultAuthScheme = localModel ? "none" : "api_key";
        Map<String, Object> manifest = new LinkedHashMap<>(8);
        manifest.put("tasks", ALL_TASKS);
        manifest.put("preset", preset);
        manifest.put("platform", pp.platform);
        manifest.put("requested_task", task);
        manifest.put("platform_default_base_url", baseUrl != null ? baseUrl : pp.defaultBaseUrl);
        manifest.put("requires_user_input", false);
        manifest.put("default_auth_scheme", defaultAuthScheme);
        manifest.put("auth_schemes", authSchemes());

        Map<String, Object> recommendation = new LinkedHashMap<>(6);
        recommendation.put("protocol_id", pp.platform + "-openai-compat");
        recommendation.put("connection_role", "default");
        recommendation.put("default_base_url", pp.defaultBaseUrl);
        recommendation.put("default_auth_scheme", defaultAuthScheme);
        recommendation.put("base_url_override_required", false);
        manifest.put("recommendation", recommendation);

        manifest.put("protocols", List.of(buildProtocol(pp, task, defaultAuthScheme)));
        return manifest;
    }

    /**
     * 构建协议。
     * @param pp pp
     * @param task 任务
     * @param defaultAuthScheme 默认认证scheme
     * @return 构建协议的结果
     */
    private Map<String, Object> buildProtocol(ProtocolPreset pp, String task, String defaultAuthScheme) {
        Map<String, Object> protocol = new LinkedHashMap<>(8);
        protocol.put("protocol_id", pp.platform + "-openai-compat");
        protocol.put("supported_tasks", ALL_TASKS);
        protocol.put("executor", "model_invoke");
        protocol.put("transport", "http");
        protocol.put("allowed_auth_schemes", List.of("api_key", "bearer", "oauth", "none"));
        protocol.put("scopes", List.of("official_compat", "custom"));
        protocol.put("platforms", List.of(pp.platform));

        Map<String, Object> dc = new LinkedHashMap<>(8);
        dc.put("preset", pp.platform);
        dc.put("platform", pp.platform);
        dc.put("connection_role", "default");
        dc.put("connection_label", null);
        dc.put("base_url", pp.defaultBaseUrl);
        dc.put("auth_scheme", defaultAuthScheme);
        // 本地模型（Ollama/ONNX）无需凭证
        dc.put("requires_credentials", !"none".equals(defaultAuthScheme));
        protocol.put("default_connections", List.of(dc));
        protocol.put("endpoints", List.of());
        return protocol;
    }

    /**
     * 认证schemes。
     * @return 认证schemes的结果
     */
    private List<Map<String, Object>> authSchemes() {
        return List.of(
                /**
                 * 认证scheme。
                 * @param "api_key" "api_键"
                 * @param true true
                 */
                authScheme("api_key", true),
                /**
                 * 认证scheme。
                 * @param "bearer" "bearer"
                 * @param true true
                 */
                authScheme("bearer", true),
                /**
                 * 认证scheme。
                 * @param "oauth" "OAuth"
                 * @param true true
                 */
                authScheme("oauth", true),
                /**
                 * 认证scheme。
                 * @param "none" "无"
                 * @param false false
                 */
                authScheme("none", false)
        );
    }

    /**
     * 认证scheme。
     * @param scheme scheme
     * @param parameterized parameterized
     * @return 认证scheme的结果
     */
    private Map<String, Object> authScheme(String scheme, boolean parameterized) {
        Map<String, Object> m = new LinkedHashMap<>(4);
        m.put("parameterized", parameterized);
        return m;
    }

    /**
     * 协议preset。
     * @param platform platform
     * @param defaultBaseUrl 默认baseurl
     * @return 协议preset的结果
     */
    private record ProtocolPreset(String platform, String defaultBaseUrl) {
    }

    private static final List<String> ALL_TASKS = List.of(
            "chat", "realtime_conversation", "image_generation", "image_edit",
            "video_generation", "speech_synthesis", "speech_recognition",
            "embedding", "rerank"
    );

    private static final Map<String, ProtocolPreset> PROTOCOL_PRESETS; // 协议presets

    static {
        Map<String, ProtocolPreset> m = new LinkedHashMap<>(48);
        m.put("openai", new ProtocolPreset("openai", "https://api.openai.com/v1"));
        m.put("anthropic", new ProtocolPreset("anthropic", "https://api.anthropic.com/v1"));
        m.put("google", new ProtocolPreset("google", "https://generativelanguage.googleapis.com/v1beta"));
        m.put("gemini", new ProtocolPreset("gemini", "https://generativelanguage.googleapis.com/v1beta"));
        m.put("gemini-vertex-ai", new ProtocolPreset("gemini-vertex-ai", "https://aiplatform.googleapis.com/v1"));
        m.put("azure", new ProtocolPreset("azure", "https://api.openai.azure.com"));
        m.put("bedrock", new ProtocolPreset("bedrock", "https://bedrock-runtime.us-east-1.amazonaws.com"));
        m.put("siliconflow", new ProtocolPreset("siliconflow", "https://api.siliconflow.cn/v1"));
        m.put("deepseek", new ProtocolPreset("deepseek", "https://api.deepseek.com/v1"));
        m.put("qwen", new ProtocolPreset("qwen", "https://dashscope.aliyuncs.com/compatible-mode/v1"));
        m.put("dashscope", new ProtocolPreset("dashscope", "https://dashscope.aliyuncs.com/compatible-mode/v1"));
        m.put("dashscope-coding", new ProtocolPreset("dashscope-coding", "https://dashscope.aliyuncs.com/compatible-mode/v1"));
        // 阿里云百炼国际站与编程 / Token 套餐端点（前端模板 id，OpenAI 兼容）；
        // 余额走登记表 aliyun-bss 预设（AK/SK 签名），品牌别名已覆盖这些 platform id
        m.put("alibaba", new ProtocolPreset("alibaba", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1"));
        m.put("alibaba-coding-plan-cn", new ProtocolPreset("alibaba-coding-plan-cn", "https://coding.dashscope.aliyuncs.com/v1"));
        m.put("alibaba-coding-plan", new ProtocolPreset("alibaba-coding-plan", "https://coding-intl.dashscope.aliyuncs.com/v1"));
        m.put("alibaba-token-plan-cn", new ProtocolPreset("alibaba-token-plan-cn", "https://token-plan.cn-beijing.maas.aliyuncs.com/compatible-mode/v1"));
        m.put("alibaba-token-plan", new ProtocolPreset("alibaba-token-plan", "https://token-plan.ap-southeast-1.maas.aliyuncs.com/compatible-mode/v1"));
        m.put("moonshot", new ProtocolPreset("moonshot", "https://api.moonshot.cn/v1"));
        m.put("moonshot-cn", new ProtocolPreset("moonshot-cn", "https://api.moonshot.cn/v1"));
        m.put("moonshot-global", new ProtocolPreset("moonshot-global", "https://api.moonshot.ai/v1"));
        m.put("grok", new ProtocolPreset("grok", "https://api.x.ai/v1"));
        m.put("xai", new ProtocolPreset("xai", "https://api.x.ai/v1"));
        m.put("ollama", new ProtocolPreset("ollama", "http://localhost:11434/v1"));
        m.put("nomifun-free-model", new ProtocolPreset("nomifun-free-model", "https://free.nomifun.com/v1"));
        // 中国平台的官方兼容接口地址
        m.put("zhipu", new ProtocolPreset("zhipu", "https://open.bigmodel.cn/api/paas/v4"));
        m.put("glm-coding-plan", new ProtocolPreset("glm-coding-plan", "https://open.bigmodel.cn/api/coding/paas/v4"));
        m.put("ark", new ProtocolPreset("ark", "https://ark.cn-beijing.volces.com/api/v3"));
        m.put("ark-coding-plan", new ProtocolPreset("ark-coding-plan", "https://ark.cn-beijing.volces.com/api/v3"));
        m.put("ark-agent-plan", new ProtocolPreset("ark-agent-plan", "https://ark.cn-beijing.volces.com/api/v3"));
        m.put("qianfan", new ProtocolPreset("qianfan", "https://qianfan.baidubce.com/v2"));
        m.put("qianfan-coding-plan", new ProtocolPreset("qianfan-coding-plan", "https://qianfan.baidubce.com/v2"));
        m.put("hunyuan", new ProtocolPreset("hunyuan", "https://api.hunyuan.cloud.tencent.com/v1"));
        m.put("hunyuan-global", new ProtocolPreset("hunyuan-global", "https://api.hunyuan.cloud.tencent.com/v1"));
        // 腾讯云混元平台名与编程 / Token 套餐、TokenHub 端点（前端模板 id，OpenAI 兼容）；
        // 余额走登记表 tencent-billing 预设（AK/SK 签名），品牌别名已覆盖这些 platform id
        m.put("tencent", new ProtocolPreset("tencent", "https://api.hunyuan.cloud.tencent.com/v1"));
        m.put("tencent-coding-plan", new ProtocolPreset("tencent-coding-plan", "https://api.lkeap.cloud.tencent.com/coding/v3"));
        m.put("tencent-token-plan", new ProtocolPreset("tencent-token-plan", "https://api.lkeap.cloud.tencent.com/plan/v3"));
        m.put("tencent-tokenhub", new ProtocolPreset("tencent-tokenhub", "https://tokenhub.tencentmaas.com/v1"));
        m.put("lingyi", new ProtocolPreset("lingyi", "https://api.lingyiwanwu.com/v1"));
        m.put("stepfun", new ProtocolPreset("stepfun", "https://api.stepfun.com/v1"));
        m.put("stepfun-plan", new ProtocolPreset("stepfun-plan", "https://api.stepfun.com/v1"));
        // 阶跃星辰国际站（前端模板 id stepfun-ai / stepfun-ai-step-plan，OpenAI 兼容），
        // 与国内站同形状，仅域名不同；余额走登记表 stepfun-ai 预设（美元计费）
        m.put("stepfun-ai", new ProtocolPreset("stepfun-ai", "https://api.stepfun.ai/v1"));
        m.put("stepfun-ai-step-plan", new ProtocolPreset("stepfun-ai-step-plan", "https://api.stepfun.ai/v1"));
        // 七牛云 AI 大模型推理（前端模板 id qiniu-ai，OpenAI 兼容）；余额走登记表 qiniu 预设（AK/SK 签名）
        m.put("qiniu-ai", new ProtocolPreset("qiniu-ai", "https://api.qnaigc.com/v1"));
        m.put("qiniu", new ProtocolPreset("qiniu", "https://api.qnaigc.com/v1"));
        m.put("minimax", new ProtocolPreset("minimax", "https://api.minimaxi.com/v1"));
        m.put("minimax-code", new ProtocolPreset("minimax-code", "https://api.minimaxi.com/v1"));
        m.put("minimax-coding-plan", new ProtocolPreset("minimax-coding-plan", "https://api.minimaxi.com/v1"));
        // 小米 MiMo：官方 OpenAI 兼容端点是 api.xiaomimimo.com（旧预设里的 api.mimo.xiaomi.com 不可达，一并修正）；
        // 前端模板 id 是 xiaomi / xiaomi-token-plan-{cn,sgp,ams}，Token Plan 各区域子域名实测存活
        m.put("mimo", new ProtocolPreset("mimo", "https://api.xiaomimimo.com/v1"));
        m.put("mimo-token-plan-cn", new ProtocolPreset("mimo-token-plan-cn", "https://api.xiaomimimo.com/v1"));
        m.put("mimo-token-plan-sgp", new ProtocolPreset("mimo-token-plan-sgp", "https://api.xiaomimimo.com/v1"));
        m.put("mimo-token-plan-ams", new ProtocolPreset("mimo-token-plan-ams", "https://api.xiaomimimo.com/v1"));
        m.put("xiaomi", new ProtocolPreset("xiaomi", "https://api.xiaomimimo.com/v1"));
        m.put("xiaomi-token-plan-cn", new ProtocolPreset("xiaomi-token-plan-cn", "https://token-plan-cn.xiaomimimo.com/v1"));
        m.put("xiaomi-token-plan-sgp", new ProtocolPreset("xiaomi-token-plan-sgp", "https://token-plan-sgp.xiaomimimo.com/v1"));
        m.put("xiaomi-token-plan-ams", new ProtocolPreset("xiaomi-token-plan-ams", "https://token-plan-ams.xiaomimimo.com/v1"));
        // Moss 开放平台：自有一组端点（/audio/speech、/audio/transcriptions、/responses、/images/generations）
        m.put("moss", new ProtocolPreset("moss", "https://api.mosi.cn/v1"));
        m.put("mosi", new ProtocolPreset("mosi", "https://api.mosi.cn/v1"));
        m.put("deepgram", new ProtocolPreset("deepgram", "https://api.deepgram.com/v1"));
        m.put("novita", new ProtocolPreset("novita", "https://api.novita.ai/openai/v1"));
        // Groq：官方 OpenAI 兼容端点（/openai/v1），LPU 推理；前端模板 id groq
        m.put("groq", new ProtocolPreset("groq", "https://api.groq.com/openai/v1"));
        m.put("openrouter", new ProtocolPreset("openrouter", "https://openrouter.ai/api/v1"));
        // TokenRouter：OpenAI 兼容聚合网关（/v1/models 实测 160 个模型）；前端模板 id tokenrouter
        m.put("tokenrouter", new ProtocolPreset("tokenrouter", "https://api.tokenrouter.com/v1"));
        m.put("poe", new ProtocolPreset("poe", "https://api.poe.com/v1"));
        m.put("ppio", new ProtocolPreset("ppio", "https://api.ppinfra.com/v3/openai"));
        m.put("modelscope", new ProtocolPreset("modelscope", "https://api-inference.modelscope.cn/v1"));
        m.put("infiniai", new ProtocolPreset("infiniai", "https://cloud.infini-ai.com/maas/v1"));
        m.put("ctyun", new ProtocolPreset("ctyun", "https://modelverse.cn/v1"));
        m.put("new-api", new ProtocolPreset("new-api", "http://localhost:3000/v1"));
        // 在线神经网络推理模型的基础地址保存模型文件路径，没有远程端点
        m.put("onnx", new ProtocolPreset("onnx", ""));
        m.put("custom", new ProtocolPreset("custom", "https://api.openai.com/v1"));
        PROTOCOL_PRESETS = Map.copyOf(m);
    }

    // ==================== 模型拉取 ====================

    /**
     * 上游鉴权参数。
     *
     * <p>把「认证方案 + 头名称 + 值前缀」三件套打包传递，避免在多层调用里逐个加参数。
     * 头名称与前缀来自供应商 {@code extra.auth_header} / {@code extra.auth_prefix}，
     * 用于 Dots Studio 这类只认 {@code api-key} 头、不认 {@code Authorization: Bearer} 的服务商。</p>
     *
     * @param scheme 认证方案（api_key / bearer / oauth / none）
     * @param header 认证头名称覆盖，可为 null
     * @param prefix 认证值前缀覆盖，可为 null
     */
    private record UpstreamAuth(String scheme, String header, String prefix) {

        /**
         * 从供应商实体构建。
         *
         * @param authScheme 认证方案
         * @param extra      扩展配置（读取 auth_header / auth_prefix）
         * @return 鉴权参数
         */
        static UpstreamAuth of(String authScheme, Map<String, Object> extra) {
            return new UpstreamAuth(authScheme, extraStr(extra, "auth_header"), extraStr(extra, "auth_prefix"));
        }

        /**
         * 从请求体构建（匿名预拉取 / 测试连接场景）。
         *
         * @param body 请求体
         * @return 鉴权参数
         */
        static UpstreamAuth ofBody(Map<String, Object> body) {
            if (body == null) {
                return new UpstreamAuth(null, null, null);
            }
            return new UpstreamAuth(extraStr(body, "auth_scheme"),
                    extraStr(body, "auth_header"), extraStr(body, "auth_prefix"));
        }

        /**
         * 读取扩展配置中的字符串值。
         *
         * <p>空白串按「未配置」处理（返回 null）：前端测试连接会把空串原样发上来，
         * 落库时空串键又会被删除；若把空串直接交给 {@code AuthHeaders}，会被当成
         * 「显式不要前缀」，标准 {@code Authorization} 头不再补 {@code Bearer }，
         * 有效 Key 会被上游判成 401（表现为「测试连接报 Key 无效，实际调用却正常」）。</p>
         *
         * @param extra 扩展配置
         * @param key   键名
         * @return 字符串值；缺失或空白返回 null
         */
        private static String extraStr(Map<String, Object> extra, String key) {
            if (extra == null) {
                return null;
            }
            Object value = extra.get(key);
            if (value == null) {
                return null;
            }
            String text = value.toString();
            return text.isBlank() ? null : text;
        }
    }

    /** AI 探测和同步只消费账号模块的目录查询，不实现渠道目录业务。 */
    private Map<String, Object> fetchModelsFromUpstream(String platform, String baseUrl,
            Map<String, Object> credentials, UpstreamAuth auth, String proxy, boolean tryFix,
            Map<String, Object> extra, String providerId) {
        try {
            return channelModelDirectory.fetch(new com.chua.starter.account.channel.support.ChannelModelDirectoryRequest(
                    platform, baseUrl, credentials, directoryAuth(auth), proxy, tryFix, extra, providerId));
        } catch (com.chua.starter.account.channel.support.ChannelManagementException ex) {
            throw new ApiException(ApiErrorCode.valueOf(ex.getErrorCode().name()), ex.getMessage());
        }
    }


    /** Key 校验复用账号模块的上游目录请求，沿用 AI 探测的错误类型。 */
    private List<Map<String, Object>> requestUpstreamModels(String baseUrl, String apiKey, boolean googleProtocol,
            String proxy, UpstreamAuth auth, String platform) {
        try {
            return channelModelDirectory.requestUpstreamModels(baseUrl, apiKey, googleProtocol,
                    proxy, directoryAuth(auth), platform);
        } catch (com.chua.starter.account.channel.support.ChannelManagementException ex) {
            throw new ApiException(ApiErrorCode.valueOf(ex.getErrorCode().name()), ex.getMessage());
        }
    }

    /** 保留已有探测请求的鉴权头及前缀。 */
    private static com.chua.starter.account.channel.support.ChannelDirectoryAuth directoryAuth(UpstreamAuth auth) {
        return auth == null ? null : new com.chua.starter.account.channel.support.ChannelDirectoryAuth(
                auth.scheme(), auth.header(), auth.prefix());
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
     * 从凭证 映射 中提取 API Key，兼容 api_Key（字符串）与 api_Key（数组）两种形态。
     *
     * @param credentials 凭证 映射（可能为 空）
     * @return API Key 或 空
     */
    private String extractApiKey(Map<String, Object> credentials) {
        return modelMetadataService.extractApiKey(credentials);
    }

    // ==================== 工具方法 ====================

    /**
     * 获取 提供者 实体，不存在则抛 NOT_FOUND。
     * @param providerId 提供者标识
     * @return require提供者的结果
     */
    private SysAccountChannel requireProvider(String providerId) {
        return accountChannelService.require(providerId);
    }


    /**
     * str。
     * @param map 映射
     * @param key Key
     * @return str的结果
     */
    private String str(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.str(map, key);
    }

    /**
     * requirestr。
     * @param map 映射
     * @param key Key
     * @return requireStr的结果
     */
    private String requireStr(Map<String, Object> map, String key) {
        String s = str(map, key);
        if (s == null) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, "字段 " + key + " 不能为空");
        }
        return s;
    }

    /**
     * bool。
     * @param map 映射
     * @param key Key
     * @param def def
     * @return bool的结果
     */
    private boolean bool(Map<String, Object> map, String key, boolean def) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.bool(map, key, def);
    }

    /**
     * boolOrNull：可空的布尔（前端未传时保持 null，不覆盖指标回填值）。
     * @param map 映射
     * @param key Key
     * @return Boolean 或 null
     */
    private Boolean boolOrNull(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.boolOrNull(map, key);
    }


    /**
     * intv。
     * @param map 映射
     * @param key Key
     * @param def def
     * @return intv的结果
     */
    private int intv(Map<String, Object> map, String key, int def) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.intv(map, key, def);
    }

    /**
     * 取可空整数值（缺省 / 空串 / 非数字一律返回 null）。
     *
     * <p>用于「未指定即回退指标表」的窗口类字段：null 与 0 语义不同，
     * 不能用 {@link #intv(Map, String, int)} 的默认值表达。</p>
     *
     * @param map 映射
     * @param key Key
     * @return 解析结果，无法解析时为 null
     */
    private Integer intOrNull(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.intOrNull(map, key);
    }

    /**
     * 取可空小数值（缺省 / 空串 / 非数字一律返回 null）。
     *
     * @param map 映射
     * @param key Key
     * @return 解析结果，无法解析时为 null
     */
    private Double dblOrNull(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.dblOrNull(map, key);
    }

    @SuppressWarnings("unchecked")
    /**
     * 列表的str。
     * @param map 映射
     * @param key Key
     * @return 列表的str的结果
     */
    private List<String> listOfStr(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(4); // 元素数量不可预估
        for (Object o : list) {
            if (o != null) {
                out.add(String.valueOf(o));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    /**
     * 列表的映射。
     * @param map 映射
     * @param key Key
     * @return 列表的映射的结果
     */
    private List<Map<String, Object>> listOfMap(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(4); // 元素数量不可预估
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    /**
     * uncheckedcast。
     * @param obj obj
     * @return uncheckedCast的结果
     */
    private <T> T uncheckedCast(Object obj) {
        return (T) obj;
    }

    /**
     * 按代理地址获取（缓存）的 HTTP 客户端。
     *
     * <p>未配置代理时返回账号模块维护的共享客户端；配置了代理（如
     * {@code http://127.0.0.1:7890}、{@code socks5://127.0.0.1:1080}）时按代理地址
     * 复用缓存的带 {@link ProxySelector} 客户端，避免每个请求重复创建。</p>
     *
     * @param proxy HTTP 代理地址，可为空
     * @return HttpClient
     */
    private HttpClient httpClient(String proxy) {
        return creditProviderService.httpClient(proxy);
    }

    /**
     * 解析代理地址的主机名（支持 {@code http://host:port} 与 {@code socks5://host:port}）。
     * @param proxy 代理
     * @return 代理主机的结果
     */
    private static String proxyHost(String proxy) {
        return AccountChannelCreditProviderService.proxyHost(proxy);
    }

    /**
     * 解析代理地址的端口（默认 8080）。
     * @param proxy 代理
     * @return 代理端口的结果
     */
    private static int proxyPort(String proxy) {
        return AccountChannelCreditProviderService.proxyPort(proxy);
    }

    /**
     * id Contains
     * @param id 字符串
     * @param tokens 参数
     * @return 返回值
    */
    private static boolean idContains(String id, String... tokens) {
        for (String t : tokens) {
            if (id.contains(t)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断模型标识是否形态上是一个绝对文件系统路径。
     *
     * <p>正常的模型标识是「模板模型名」（如 {@code bge-large-zh-embedding}），
     * 不应以路径出现；注册表里的外部目录条目则以绝对路径为 key，需要据此识别并过滤。</p>
     *
     * @param id 模型标识候选值
     * @return true 表示形如 {@code /xxx}（Unix）或 {@code X:/xxx} / {@code X:\xxx}（Windows）
     */


    /**
     * 判断是否为本地推理供应商（ONNX / GGUF）。
     *
     * <p>ONNX 与其它供应商同构，供应商行就落在 {@code sys_account_channel} 表里；
     * 但「从提供商获取」这一步不同：其它供应商是向远端地址发 HTTP 拉取模型目录，
     * ONNX 没有远端目录，只能由本地模型门面（{@code ModelRegistry}）列出已注册的模型。
     * 因此模型拉取分支要绕开上游 HTTP，直接走门面 —— 返回的仍然是模型 id，与其它供应商一致。</p>
     *
     * @param providerId 提供商标识
     * @return true=本地推理供应商
     */
    private static boolean isVirtualLocalProvider(String providerId) {
        return isOnnxProvider(providerId) || isGgufProvider(providerId);
    }


    /**
     * onnx Traits For Task
     * @param task 字符串
     * @return 返回值
    */
    private static List<String> onnxTraitsForTask(String task) {
        switch (task) {
            case "embedding": return List.of("input:text", "output:vector");
            case "speech_recognition": return List.of("input:audio", "output:text");
            case "speech_synthesis": return List.of("input:text", "output:audio");
            case "image_generation": return List.of("input:text", "output:image");
            case "video_generation": return List.of("input:text", "output:video");
            case "face_recognition":
            case "ocr":
            case "layout":
            case "image_cv":
            default: return List.of("input:image", "output:text");
        }
    }


    // ==================== ONNX 外部服务器目录 ====================

    /**
     * 应用就绪后恢复已持久化的 ONNX 外部目录（重启后自动重新注册）。
     *
     * <p>排序必须最晚：ONNX 供应商物化与模型参数回填在启动阶段也会调用
     * {@code ModelRegistry#discoverAll}，而该调用会把模型根重置为库默认值。
     * 早于它们执行会让刚恢复的模型根被覆盖，目录选择器随即指向不存在的默认目录。</p>
     */
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void restoreOnnxExternalDirectories() {
        onnxExternalDirectoryService.restoreAll();
    }

    /**
     * 浏览服务器目录，供 ONNX 模型目录选择器使用。
     *
     * <p>本接口与后台文件系统接口 {@code GET /api/fs/browse} 同契约、同解析规则，
     * 前端 ReFileSystem 目录选择器直接消费：选择器里能打开的目录，才可能被
     * {@code POST /onnx/external} 登记进来。</p>
     *
     * @param path      目录绝对路径，空值时以当前用户主目录为起点
     * @param showFiles 是否返回文件
     * @return 目录条目与定位信息
     */
    @Permission("admin")
    @GetMapping("/onnx/external/browse")
    public ApiResult<Map<String, Object>> browseOnnxExternal(
            @RequestParam(defaultValue = "") String path,
            @RequestParam(defaultValue = "false") boolean showFiles) {
        try {
            return ApiResult.ok(onnxExternalDirectoryService.browse(path, showFiles));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ApiErrorCode.NOT_FOUND, ex.getMessage());
        } catch (IOException ex) {
            throw new ApiException(ApiErrorCode.INTERNAL_ERROR, "浏览目录失败: " + ex.getMessage());
        }
    }

    /**
     * 添加 ONNX 外部服务器目录模型。
     *
     * @param body {dir: 服务器模型目录绝对路径, template: 模板模型标识（可空）}
     * @return 新增模型信息
     */
    @Permission("admin")
    @PostMapping("/onnx/external")
    public ApiResult<Map<String, Object>> addOnnxExternal(@RequestBody Map<String, Object> body) {
        String dir = body == null ? null : String.valueOf(body.getOrDefault("dir", "")).trim();
        String template = body == null ? null : String.valueOf(body.getOrDefault("template", "")).trim();
        try {
            Map<String, Object> added = onnxExternalDirectoryService.add(dir, template);
            // 绑定目录后立即镜像进模型表，页面才能当场看到新模型；
            // 用户还没添加 ONNX 供应商时 syncModels 自己跳过（不凭空写模型行）。
            onnxProviderMaterializer.syncModels();
            return ApiResult.ok(added);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ApiErrorCode.INVALID_PARAM, ex.getMessage());
        }
    }

    /**
     * 删除 ONNX 外部服务器目录模型。
     *
     * @param dirParam 服务器模型目录绝对路径（query 参数，DELETE 推荐）
     * @param body     兼容 body 形式 {dir: 服务器模型目录绝对路径}
     * @return 是否移除
     */
    @Permission("admin")
    @DeleteMapping("/onnx/external")
    public ApiResult<Map<String, Object>> removeOnnxExternal(
            @RequestParam(value = "dir", required = false) String dirParam,
            @RequestBody(required = false) Map<String, Object> body) {
        String dir = (dirParam != null && !dirParam.isBlank()) ? dirParam.trim()
                : (body == null ? null : String.valueOf(body.getOrDefault("dir", "")).trim());
        Map<String, Object> result = new LinkedHashMap<>(2);
        result.put("removed", onnxExternalDirectoryService.remove(dir));
        return ApiResult.ok(result);
    }

    /**
     * 余额刷新：逐 Key 真查一次上游余额并按 Key 落库（sys_ai_provider_credit，先删后增）。
     *
     * <p>三个调用方共用本方法：「同步」的余额分节、面板的 {@code refresh=true} 强制回源
     * （经 {@code /credit}）、时间轮定时刷新（{@code CreditRefreshScheduler}）。候选实现与
     * 鉴权口径与面板查询完全一致，但不带面板的 5 分钟读缓存——每次调用都强制回源，
     * 并把读数写成新的按 Key 快照供重启后回放。</p>
     *
     * @param entity 提供商行
     * @return 余额报告（keys / ok / success / failed / synced_at）；无 Key 或无余额口径时返回 null
     */
    public CreditSyncReport refreshProviderCredit(SysAccountChannel entity) {
        return creditReadService.refreshProviderCredit(entity);
    }

    /**
     * 失效免费渠道路由缓存（提交后执行）。
     *
     * <p>供应商 / 渠道模型的写入会改变「可路由的模型集合」，而
     * {@code ModelClientResolver} 的 {@code routeCache} 默认缓存 5 分钟；
     * 不主动失效时，页面刚保存完开关、免费渠道里却仍是旧清单。</p>
     *
     * <p>调用点都在 {@code @Transactional} 写方法内，这里挂到事务提交之后：
     * 提交前清缓存会被并发请求用旧数据重新填充，等于把陈旧窗口再延长一个 TTL。</p>
     *
     * @param reason 变更原因（日志用）
     */
    private void invalidateRouteCache(String reason) {
        modelRouteCacheInvalidator.invalidateRouteCache(reason);
    }


}
