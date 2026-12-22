package com.chua.starter.email.support.mail.temp;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.email.support.mail.MailboxException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * tempfastmail.com 临时邮箱客户端（公开 API，无需 API Key）。
 *
 * <p>四个端点：建号（POST /api/email-box）、取列表（GET /api/email-box/{uuid}/emails）、
 * 读详情（GET /api/email-box/{uuid}/email/{emailUuid}）、校验（POST /api/email-box/validate）。</p>
 *
 * <p>只做 HTTP 协议本身：领号、取信、删号由编排层负责；token 即 uuid，
 * 任何持有 uuid 的人都能读信，按密码对待。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
public class TempFastMailClient {

    /** 服务地址 */
    public static final String BASE_URL = "https://tempfastmail.com";

    /** 浏览器 UA */
    private static final String USER_AGENT = "Mozilla/5.0";

    /** JSON 解析 */
    private final ObjectMapper mapper = new ObjectMapper();

    /** HTTP 客户端（连接 10s，读懂 20s） */
    private final HttpClient http = HttpClient.newBuilder()
            // [P3C A20 豁免]
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** 新邮箱：地址 + uuid */
    public record NewEmail(String email, String uuid) { }

    /**
     * 领一个临时邮箱。
     *
     * @return 地址 + uuid
     */
    public NewEmail newEmail() {
        JsonNode root = request("POST", "/api/email-box", null);
        String email = root.path("email").asText(null);
        String uuid = root.path("uuid").asText(null);
        if (StringUtils.isBlank(email) || StringUtils.isBlank(uuid)) {
            throw new MailboxException("UPSTREAM_ERROR", "tempfastmail 建号未返回地址或 uuid");
        }
        return new NewEmail(email, uuid);
    }

    /**
     * 取邮箱全部邮件（新的在前，列表不含正文）。
     *
     * @param uuid 邮箱 uuid
     * @return 邮件节点列表
     */
    public List<JsonNode> messages(String uuid) {
        JsonNode root = request("GET", "/api/email-box/" + encode(uuid) + "/emails", null);
        List<JsonNode> items = new ArrayList<>();
        if (root != null && root.isArray()) {
            root.forEach(items::add);
        }
        return items;
    }

    /**
     * 读单封邮件详情（含 html 正文）。
     *
     * @param uuid      邮箱 uuid
     * @param emailUuid 邮件 uuid
     * @return 详情节点
     */
    public JsonNode message(String uuid, String emailUuid) {
        return request("GET", "/api/email-box/" + encode(uuid) + "/email/" + encode(emailUuid), null);
    }

    /**
     * 校验邮箱是否仍有效。
     *
     * @param email 邮箱地址
     * @param uuid  邮箱 uuid
     * @return 是否有效
     */
    public boolean valid(String email, String uuid) {
        String body = "{\"email\":\"" + escape(email) + "\",\"uuid\":\"" + escape(uuid) + "\"}";
        JsonNode root = request("POST", "/api/email-box/validate", body);
        return root != null && root.path("is_valid").asBoolean(false);
    }

    /**
     * 执行请求并解析 JSON。
     */
    private JsonNode request(String method, String path, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + path))
                    // [P3C A20 豁免]
                    .timeout(Duration.ofSeconds(20))
                    .header("accept", "application/json")
                    .header("user-agent", USER_AGENT)
                    .method(method, body == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            if (body != null) {
                builder.header("content-type", "application/json");
            }
            HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 429) {
                throw new MailboxException("UPSTREAM_ERROR", "tempfastmail 上游限流，请稍后重试");
            }
            if (resp.statusCode() == 404) {
                throw new MailboxException("NOT_FOUND", "tempfastmail 邮箱或邮件不存在（可能已过期清理）");
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new MailboxException("UPSTREAM_ERROR", "tempfastmail " + method + " " + path + " 返回 " + resp.statusCode());
            }
            if (StringUtils.isBlank(resp.body())) {
                return mapper.createObjectNode();
            }
            return mapper.readTree(resp.body());
        } catch (MailboxException e) {
            throw e;
        } catch (Exception e) {
            throw new MailboxException("UPSTREAM_ERROR", "tempfastmail 请求失败: " + e.getMessage());
        }
    }

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String escape(String s) {
        return StringUtils.defaultString(s, "").replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
