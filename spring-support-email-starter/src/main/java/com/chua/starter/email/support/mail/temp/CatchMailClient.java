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
import java.util.UUID;

/**
 * Catchmail 临时邮箱客户端（公开 API，无需鉴权）。
 *
 * <p>与 tempfastmail 不同：Catchmail 没有「建号」端点，地址由调用方自取
 * （任意 {@code xxx@catchmail.io}），取信即自动建箱。匿名请求间隔 20 秒。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
public class CatchMailClient {

    /** 默认域名 */
    public static final String DOMAIN = "catchmail.io";

    /** 官方 API 前缀 */
    public static final String API = "https://api.catchmail.io/api/v1";

    private static final String USER_AGENT = "Mozilla/5.0";

    private final ObjectMapper mapper = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            // [P3C A20 豁免]
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** 新邮箱：随机地址 */
    public record NewEmail(String email) { }

    /**
     * 生成一个随机地址（Catchmail 不需要服务端建号，取信即建箱）。
     *
     * @return 地址
     */
    public NewEmail newEmail() {
        String local = "tmp-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return new NewEmail(local + "@" + DOMAIN);
    }

    /**
     * 取邮箱列表。
     *
     * @param address 邮箱地址
     * @return 邮件节点列表
     */
    public List<JsonNode> messages(String address) {
        JsonNode root = request("GET", "/mailbox?address=" + encode(address), null);
        List<JsonNode> items = new ArrayList<>();
        if (root != null && root.path("messages").isArray()) {
            root.path("messages").forEach(items::add);
        }
        return items;
    }

    /**
     * 读单封详情。
     *
     * @param address    邮箱地址
     * @param messageId  邮件 id
     * @return 详情节点
     */
    public JsonNode message(String address, String messageId) {
        return request("GET", "/message/" + encode(messageId) + "?mailbox=" + encode(address), null);
    }

    /**
     * 删单封邮件（尽力而为）。
     *
     * @param address   邮箱地址
     * @param messageId 邮件 id
     */
    public void delete(String address, String messageId) {
        request("DELETE", "/message/" + encode(messageId) + "?mailbox=" + encode(address), null);
    }

    private JsonNode request(String method, String path, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(API + path))
                    // [P3C A20 豁免]
                    .timeout(Duration.ofSeconds(20))
                    .header("accept", "application/json")
                    .header("user-agent", USER_AGENT)
                    .method(method, body == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 429) {
                throw new MailboxException("UPSTREAM_ERROR", "catchmail 上游限流（匿名接口约 20 秒才能请求一次），请稍后重试");
            }
            if (resp.statusCode() == 404) {
                throw new MailboxException("NOT_FOUND", "catchmail 邮件不存在或已过期");
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new MailboxException("UPSTREAM_ERROR", "catchmail " + method + " 返回 " + resp.statusCode());
            }
            if (StringUtils.isBlank(resp.body())) {
                return mapper.createObjectNode();
            }
            return mapper.readTree(resp.body());
        } catch (MailboxException e) {
            throw e;
        } catch (Exception e) {
            throw new MailboxException("UPSTREAM_ERROR", "catchmail 请求失败: " + e.getMessage());
        }
    }

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
