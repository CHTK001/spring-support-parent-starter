package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.support.ChannelDirectoryAuth;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.channel.support.ChannelModelDirectoryRequest;
import com.chua.starter.account.common.ApiErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelModelInput.str;
import static com.chua.starter.account.channel.support.AccountChannelPlatforms.isWebPlatform;

/** 渠道模型目录的输入校验、渠道定位及管理端响应投影。 */
@Service
@RequiredArgsConstructor
public class AccountChannelModelCatalogService {

    /** 渠道资产定位。 */
    private final AccountChannelService channels;
    /** 目录读取及宿主只读扩展。 */
    private final AccountChannelModelDirectoryService directory;

    /** 读取已保存渠道的目录，缺失渠道先于地址等校验报错。 */
    public Map<String, Object> fetch(String providerId, Map<String, Object> body) {
        SysAccountChannel channel = channels.require(providerId);
        return fetch(channel, body != null && Boolean.TRUE.equals(body.get("try_fix")));
    }

    /** 创建前预览保留既有地址校验和请求字段来源。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> preview(Map<String, Object> body) {
        String platform = str(body, "platform");
        if (platform == null || platform.isBlank()) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "字段 platform 不能为空");
        }
        String baseUrl = str(body, "base_url");
        if ((baseUrl == null || baseUrl.isBlank()) && !platform.toLowerCase().contains("onnx")) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "base_url 不能为空");
        }
        Map<String, Object> credentials = body.get("credentials") instanceof Map
                ? (Map<String, Object>) body.get("credentials") : null;
        Map<String, Object> extra = body.get("extra") instanceof Map
                ? (Map<String, Object>) body.get("extra") : null;
        return directory.fetch(new ChannelModelDirectoryRequest(platform, baseUrl, credentials,
                ChannelDirectoryAuth.ofBody(body), str(body, "proxy"), false, extra, null));
    }

    /** GET 目录以实际模型键补 modelName；虚拟本地目录允许没有渠道行。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> remote(String providerId) {
        Map<String, Object> local = directory.fetchVirtual(providerId);
        if (local != null) {
            List<Map<String, Object>> models = (List<Map<String, Object>>) local.get("models");
            List<Map<String, Object>> items = new ArrayList<>();
            if (models != null) {
                for (Map<String, Object> model : models) {
                    Map<String, Object> item = new LinkedHashMap<>(model);
                    item.put("modelName", model.get("name") != null ? model.get("name") : model.get("id"));
                    items.add(item);
                }
            }
            local.put("items", items);
            return local;
        }
        SysAccountChannel channel = channels.require(providerId);
        Map<String, Object> result = fetch(channel, false);
        boolean webCatalog = isWebPlatform(channel.getPlatform());
        List<Map<String, Object>> models = (List<Map<String, Object>>) result.get("models");
        List<Map<String, Object>> items = new ArrayList<>();
        if (models != null) {
            for (Map<String, Object> model : models) {
                Map<String, Object> item = new LinkedHashMap<>(model);
                Object id = model.get("id");
                Object name = model.get("name");
                item.put("modelName", webCatalog
                        ? (id != null && !String.valueOf(id).isBlank() ? id : name)
                        : (name != null ? name : id));
                directory.applyUpstreamMetrics(item, (Map<String, Object>) model.get("metrics"));
                items.add(item);
            }
        }
        result.put("items", items);
        return result;
    }

    private Map<String, Object> fetch(SysAccountChannel channel, boolean tryFix) {
        return directory.fetch(new ChannelModelDirectoryRequest(channel.getPlatform(), channel.getBaseUrl(),
                channel.getCredentials(), ChannelDirectoryAuth.of(channel.getAuthScheme(), channel.getExtra()),
                channel.getProxy(), tryFix, channel.getExtra(), channel.getProviderId()));
    }
}
