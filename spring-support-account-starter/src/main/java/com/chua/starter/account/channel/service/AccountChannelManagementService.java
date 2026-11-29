package com.chua.starter.account.channel.service;

import com.chua.common.support.utils.ObjectUtils;
import com.chua.starter.account.channel.event.ChannelSavedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.AccountChannelCreditPolicy;
import com.chua.starter.account.channel.support.AccountChannelModelInput;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.channel.support.ProviderRouteTargets;
import com.chua.starter.account.channel.view.AccountChannelView;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.datasearch.provider.support.ProviderRegistries;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelModelInput.bool;
import static com.chua.starter.account.channel.support.AccountChannelModelInput.intv;
import static com.chua.starter.account.channel.support.AccountChannelModelInput.str;

/**
 * 渠道管理的输入校验、字段合并与事务编排。
 *
 * <p>资产写入复用渠道生命周期业务，宿主运行时副作用通过同步事件执行。
 * 响应仍使用写入时的实体，保留扩展执行后再查询模型及连接的顺序。</p>
 *
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class AccountChannelManagementService {

    /** 渠道资产的唯一写入口。 */
    private final AccountChannelService accountChannelService;
    /** 渠道及模型的管理响应。 */
    private final AccountChannelView accountChannelView;
    /** 原事务内执行的宿主通知。 */
    private final ApplicationEventPublisher events;

    /**
     * 创建渠道，原子保存初始模型及连接。
     * @param body 创建输入
     * @return 完整渠道响应
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Map<String, Object> body) {
        String platform = requireStr(body, "platform");
        String name = requireStr(body, "name");
        String providerId = str(body, "provider_id");
        if (AccountChannelPlatforms.isOnnxPlatform(platform)) {
            providerId = AccountChannelPlatformAccess.PLATFORM_ONNX;
        }
        if (AccountChannelPlatforms.isWebPlatform(platform)) {
            providerId = AccountChannelPlatformAccess.PLATFORM_WEB;
        }
        if (providerId == null || providerId.isBlank()) {
            providerId = String.valueOf(System.currentTimeMillis() + (int)(Math.random() * 1000));
        }
        if (accountChannelService.exists(providerId)) {
            throw new ChannelManagementException(ApiErrorCode.CONFLICT, "provider_id 已存在: " + providerId);
        }
        boolean allowDuplicateName = ProviderRouteTargets.isRouterGroup(platform);
        if (!allowDuplicateName) {
            requireNotDuplicateProvider(platform, name, null);
        }
        long now = System.currentTimeMillis();
        SysAccountChannel entity = new SysAccountChannel();
        entity.setProviderId(providerId);
        entity.setPlatform(platform);
        entity.setName(name);
        if (ProviderRouteTargets.isRouterGroup(platform)) {
            String routerBaseUrl = str(body, "base_url");
            entity.setBaseUrl(routerBaseUrl == null ? "" : routerBaseUrl);
            entity.setAuthScheme(str(body, "auth_scheme") != null && !str(body, "auth_scheme").isBlank()
                ? str(body, "auth_scheme") : "none");
        } else if (AccountChannelPlatforms.isOnnxPlatform(platform)) {
            String onnxBaseUrl = str(body, "base_url");
            entity.setBaseUrl(onnxBaseUrl == null ? "" : onnxBaseUrl);
            String onnxAuth = str(body, "auth_scheme");
            entity.setAuthScheme(onnxAuth == null || onnxAuth.isBlank() ? "api_key" : onnxAuth);
        } else if (AccountChannelPlatforms.isWebPlatform(platform)) {
            entity.setBaseUrl("");
            entity.setAuthScheme("none");
        } else {
            String authScheme = str(body, "auth_scheme");
            if (ProviderRouteTargets.isFreeChannel(platform)) {
                entity.setBaseUrl(ProviderRegistries.resolveBaseUrl(str(body, "base_url")));
                entity.setAuthScheme(authScheme == null || authScheme.isBlank() ? "none" : authScheme);
            } else if (authScheme != null && "none".equalsIgnoreCase(authScheme.trim())) {
                entity.setBaseUrl(ProviderRegistries.resolveBaseUrl(str(body, "base_url")));
                entity.setAuthScheme("none");
            } else {
                entity.setBaseUrl(ProviderRegistries.resolveBaseUrl(requireStr(body, "base_url")));
                entity.setAuthScheme(requireStr(body, "auth_scheme"));
            }
        }
        entity.setCredentials(uncheckedCast(body.get("credentials")));
        entity.setEnabled(bool(body, "enabled", true));
        entity.setBedrockConfig(uncheckedCast(body.get("bedrock_config")));
        entity.setProxy(str(body, "proxy"));
        entity.setExtra(uncheckedCast(body.get("extra")));
        AccountChannelCreditPolicy.stripLockedCreditKind(entity);
        entity.setSortOrder(intv(body, "sort_order", accountChannelService.nextSortOrder()));

        Map<String, Object> initialModel = uncheckedCast(body.get("initial_model"));
        SysAccountChannelModel initialModelEntity = initialModel == null ? null
                : AccountChannelModelInput.toModelEntity(providerId, initialModel, now, requireStr(initialModel, "model"));
        List<SysAccountChannelConnection> connEntities = new ArrayList<>(4);
        for (Map<String, Object> conn : listOfMap(body, "connections")) {
            connEntities.add(toConnectionEntity(providerId, conn, now));
        }
        accountChannelService.create(entity, initialModelEntity, connEntities, allowDuplicateName);
        events.publishEvent(new ChannelSavedEvent(providerId, entity.getPlatform(), ChannelSavedEvent.Operation.CREATED));
        return response(entity);
    }

    /**
     * 更新已出现的字段；凭证缺省保留，显式空值沿用清空语义。
     * @param providerId 渠道标识
     * @param body 更新输入
     * @return 完整渠道响应
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(String providerId, Map<String, Object> body) {
        SysAccountChannel entity = accountChannelService.require(providerId);
        if (body.containsKey("name")) entity.setName(str(body, "name"));
        if (body.containsKey("base_url")) entity.setBaseUrl(ProviderRegistries.resolveBaseUrl(str(body, "base_url")));
        if (body.containsKey("auth_scheme")) entity.setAuthScheme(str(body, "auth_scheme"));
        if (body.containsKey("credentials")) {
            Map<String, Object> credentials = uncheckedCast(body.get("credentials"));
            if (credentials != null) {
                Object apiKey = credentials.get("api_key");
                if (apiKey != null && apiKey.toString().trim().isEmpty()) credentials.remove("api_key");
            }
            // MyBatis 的默认更新策略跳过 null，必须写入空映射才能删除旧凭证。
            entity.setCredentials(credentials == null ? new LinkedHashMap<>() : credentials);
        }
        if (body.containsKey("enabled")) entity.setEnabled(bool(body, "enabled", true));
        if (body.containsKey("bedrock_config")) entity.setBedrockConfig(uncheckedCast(body.get("bedrock_config")));
        if (body.containsKey("proxy")) {
            String proxy = str(body, "proxy");
            entity.setProxy(proxy == null ? "" : proxy);
        }
        if (body.containsKey("extra")) entity.setExtra(uncheckedCast(body.get("extra")));
        if (body.containsKey("platform")) entity.setPlatform(str(body, "platform"));
        String protocol = body.containsKey("protocol") ? str(body, "protocol") : null;
        if (body.containsKey("sort_order")) entity.setSortOrder(intv(body, "sort_order", entity.getSortOrder()));
        AccountChannelCreditPolicy.stripLockedCreditKind(entity);
        boolean checkDuplicate = body.containsKey("name") || body.containsKey("platform");
        accountChannelService.save(entity, checkDuplicate, protocol);
        events.publishEvent(new ChannelSavedEvent(providerId, entity.getPlatform(), ChannelSavedEvent.Operation.UPDATED));
        return response(entity);
    }

    /**
     * 克隆渠道及当前账号可见的模型、连接，保留既有复制范围。
     * @param providerId 源渠道标识
     * @param body 可选名称
     * @return 副本响应
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clone(String providerId, Map<String, Object> body) {
        SysAccountChannel source = accountChannelService.require(providerId);
        String cloneName = body != null && body.get("name") != null
                ? str(body, "name") : source.getName() + " 副本";
        requireNotDuplicateProvider(source.getPlatform(), cloneName, source.getProviderId());
        return response(accountChannelService.clone(providerId, cloneName));
    }

    /**
     * 在同步扩展完成后查询响应所需的资产。
     * @param entity 本次写入实体
     * @return 渠道响应
     */
    private Map<String, Object> response(SysAccountChannel entity) {
        List<SysAccountChannelModel> models = accountChannelService.modelsOf(entity.getProviderId());
        List<SysAccountChannelConnection> connections = accountChannelService.connectionsOf(entity.getProviderId());
        return accountChannelView.toResponse(entity, models, connections);
    }

    /**
     * 新增及克隆的保留名称、平台单行和重名约束，顺序保持原管理入口语义。
     * @param platform 平台标识
     * @param name 渠道名称
     * @param excludeProviderId 排除的源渠道
     */
    private void requireNotDuplicateProvider(String platform, String name, String excludeProviderId) {
        String platformKey = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        boolean wantsOnnx = platformKey.contains("onnx");
        if (!wantsOnnx && AccountChannelPlatforms.isOnnxProvider(name)) {
            throw new ChannelManagementException(ApiErrorCode.CONFLICT,
                    "「onnx」是本地推理供应商专用名称，云 API 供应商请改用其它名称");
        }
        if (wantsOnnx) {
            for (SysAccountChannel candidate : accountChannelService.listAll()) {
                boolean onnxRow = AccountChannelPlatformAccess.PLATFORM_ONNX.equals(candidate.getProviderId())
                        || (candidate.getPlatform() != null
                        && candidate.getPlatform().contains(AccountChannelPlatformAccess.PLATFORM_ONNX));
                if (!onnxRow || ObjectUtils.nullSafeEquals(excludeProviderId, candidate.getProviderId())) continue;
                throw new ChannelManagementException(ApiErrorCode.CONFLICT,
                        "已有 ONNX 供应商，只允许一行；如需调整请直接编辑该供应商");
            }
        }
        if (platformKey.equals(AccountChannelPlatformAccess.PLATFORM_WEB)) {
            for (SysAccountChannel candidate : accountChannelService.listAll()) {
                if (!AccountChannelPlatforms.isWebRow(candidate)) continue;
                if (ObjectUtils.nullSafeEquals(excludeProviderId, candidate.getProviderId())) continue;
                throw new ChannelManagementException(ApiErrorCode.CONFLICT,
                        "已有浏览器推理供应商，只允许一行；如需调整请直接编辑该供应商");
            }
        }
        accountChannelService.requireNotDuplicate(platform, name, excludeProviderId);
    }

    /**
     * 管理端初始连接属于系统池，不绑定当前用户。
     * @param providerId 渠道标识
     * @param input 连接输入
     * @param now 创建时间
     * @return 连接实体
     */
    private SysAccountChannelConnection toConnectionEntity(String providerId, Map<String, Object> input, long now) {
        SysAccountChannelConnection e = new SysAccountChannelConnection();
        e.setConnectionId(String.valueOf(System.currentTimeMillis() + (int)(Math.random() * 1000)));
        e.setProviderId(providerId);
        e.setRole(requireStr(input, "role"));
        e.setLabel(str(input, "label"));
        e.setBaseUrl(requireStr(input, "base_url"));
        e.setAuthScheme(requireStr(input, "auth_scheme"));
        e.setCredentials(uncheckedCast(input.get("credentials")));
        e.setExtra(uncheckedCast(input.get("extra")));
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        return e;
    }

    /** 仅接受数组中的映射元素，沿用管理入口的容错行为。 */
    private static List<Map<String, Object>> listOfMap(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof List<?> list)) return List.of();
        List<Map<String, Object>> result = new ArrayList<>(4);
        for (Object item : list) if (item instanceof Map<?, ?>) result.add(uncheckedCast(item));
        return result;
    }

    /** 保留必填字段错误的来源及消息，底层资产异常仍直接传播。 */
    private static String requireStr(Map<String, Object> map, String key) {
        String value = str(map, key);
        if (value == null || value.isBlank()) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "字段 " + key + " 不能为空");
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static <T> T uncheckedCast(Object value) {
        return (T) value;
    }
}
