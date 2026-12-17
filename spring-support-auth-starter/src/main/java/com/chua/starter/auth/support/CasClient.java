package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CAS 2.0 / 3.0 客户端：登录跳转、ticket 校验、登出。
 *
 * <p>浏览器流程：调用方跳 {@link #loginUrl(String)}，CAS 回跳带 {@code ticket}，
 * 再用 {@link #validate(String, String)} 校验并取用户身份。校验走 {@code /p3/serviceValidate}
 * （3.0，返回 XML，含属性），失败自动回退 {@code /serviceValidate}（2.0）。</p>
 *
 * <p>安全：解析 XML 时禁用 DTD 与外部实体（防 XXE）。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class CasClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private final String serverUrl;

    /**
     * 构造。
     *
     * @param serverUrl CAS 服务根地址（如 {@code https://cas.example.com/cas}）
     */
    public CasClient(String serverUrl) {
        if (serverUrl == null || serverUrl.isBlank()) {
            throw new IllegalArgumentException("serverUrl 不能为空");
        }
        String base = serverUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        this.serverUrl = base;
    }

    /**
     * 登录跳转地址。
     *
     * @param service 回调地址
     * @return CAS 登录地址
     */
    public String loginUrl(String service) {
        String url = serverUrl + "/login";
        return service == null || service.isBlank() ? url : url + "?service=" + enc(service);
    }

    /**
     * 登出地址（带 service 时 CAS 会回跳）。
     *
     * @param service 登出后回跳（可空）
     * @return CAS 登出地址
     */
    public String logoutUrl(String service) {
        String url = serverUrl + "/logout";
        return service == null || service.isBlank() ? url : url + "?service=" + enc(service);
    }

    /**
     * 校验 service ticket。
     *
     * @param ticket  CAS 回跳的 ticket
     * @param service 与登录请求完全一致的 service
     * @return 校验结果
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public CasTicket validate(String ticket, String service) throws IOException, InterruptedException {
        if (ticket == null || ticket.isBlank()) {
            throw new AuthException("TICKET_MISSING", "CAS ticket 为空");
        }
        if (service == null || service.isBlank()) {
            throw new AuthException("SERVICE_MISSING", "CAS service 不能为空");
        }
        String body = post("p3/serviceValidate", ticket, service);
        if (body != null && body.trim().startsWith("<")) {
            CasTicket parsed = parseXml(body);
            if (parsed != null) {
                return parsed;
            }
        }
        for (String path : new String[]{"p3/serviceValidate", "serviceValidate"}) {
            String fallback = post(path, ticket, service);
            CasTicket parsed = parseAny(fallback);
            if (parsed != null) {
                return parsed;
            }
        }
        throw new AuthException("TICKET_INVALID", "CAS 票据校验未通过: " + safe(body));
    }

    /**
     * 取校验端点地址（排障用）。
     *
     * @param path 端点相对路径
     * @return 完整地址
     */
    public String endpoint(String path) {
        return serverUrl + "/" + path;
    }

    private String post(String path, String ticket, String service) throws IOException, InterruptedException {
        ClientResponse response = HttpClientFactory.of(endpoint(path))
                .method(HttpMethod.POST)
                .form()
                .body("ticket=" + enc(ticket) + "&service=" + enc(service))
                .connectTimeout(TIMEOUT.toMillis())
                .readTimeout(TIMEOUT.toMillis())
                .execute();
        return response.getBodyString();
    }

    /**
     * 解析校验响应：按内容自适应 XML / JSON。
     *
     * @param body 响应体
     * @return 校验结果；失败返回 null
     */
    static CasTicket parseAny(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String trimmed = body.trim();
        if (trimmed.startsWith("<")) {
            return parseXml(trimmed);
        }
        if (trimmed.startsWith("{")) {
            return parseJson(trimmed);
        }
        return null;
    }

    /**
     * 解析 CAS 3.0 XML（{@code /p3/serviceValidate}）。
     *
     * <p>成功节点 {@code cas:authenticationSuccess} 内 {@code cas:user} 与 {@code cas:attributes}；
     * 失败节点 {@code cas:authenticationFailure} 携带 code 与说明。</p>
     *
     * @param xml 响应体
     * @return 校验结果；失败返回 null
     */
    static CasTicket parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            Element success = firstByLocalName(document, "authenticationSuccess");
            if (success == null) {
                Element failure = firstByLocalName(document, "authenticationFailure");
                String code = failure == null ? null : failure.getAttribute("code");
                String message = failure == null ? null : failure.getTextContent().trim();
                throw new AuthException("TICKET_INVALID",
                        "CAS 校验失败" + (code == null ? "" : "[" + code + "]")
                                + (message == null ? "" : ": " + message));
            }
            String user = textOf(firstByLocalName(success, "user"));
            Map<String, Object> attributes = new LinkedHashMap<>();
            Element attributeContainer = firstByLocalName(success, "attributes");
            if (attributeContainer != null) {
                NodeList children = attributeContainer.getChildNodes();
                for (int i = 0; i < children.getLength(); i++) {
                    Node node = children.item(i);
                    if (node instanceof Element element) {
                        attributes.put(localName(element), element.getTextContent().trim());
                    }
                }
            }
            String pgt = textOf(firstByLocalName(success, "proxyGrantingTicket"));
            return new CasTicket(user, attributes, pgt);
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            throw new AuthException("TICKET_INVALID", "CAS 响应解析失败: " + e.getMessage(), e);
        }
    }

    private static CasTicket parseJson(String json) {
        Map<String, Object> root = Json.fromJson(json);
        if (root == null) {
            return null;
        }
        Object serviceResponse = root.get("serviceResponse");
        Object success = serviceResponse instanceof Map<?, ?> map
                ? map.get("authenticationSuccess") : root.get("authenticationSuccess");
        if (!(success instanceof Map<?, ?> successMap)) {
            return null;
        }
        String user = successMap.get("user") == null ? null : String.valueOf(successMap.get("user"));
        Object attributesRaw = successMap.get("attributes");
        Map<String, Object> attributes = new LinkedHashMap<>();
        if (attributesRaw instanceof Map<?, ?> attributesMap) {
            attributesMap.forEach((k, v) -> attributes.put(String.valueOf(k), v));
        }
        String pgt = successMap.get("proxyGrantingTicket") == null ? null
                : String.valueOf(successMap.get("proxyGrantingTicket"));
        return new CasTicket(user, attributes, pgt);
    }

    private static Element firstByLocalName(Document document, String name) {
        return firstByLocalName(document.getDocumentElement(), name, true);
    }

    private static Element firstByLocalName(Element parent, String name) {
        return parent == null ? null : firstByLocalName(parent, name, false);
    }

    private static Element firstByLocalName(Element parent, String name, boolean includeSelf) {
        if (parent == null) {
            return null;
        }
        if (includeSelf && name.equals(localName(parent))) {
            return parent;
        }
        NodeList all = parent.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Node node = all.item(i);
            if (node instanceof Element element && name.equals(localName(element))) {
                return element;
            }
        }
        return null;
    }

    private static String localName(Element element) {
        String local = element.getLocalName();
        if (local != null) {
            return local;
        }
        String name = element.getNodeName();
        int colon = name.indexOf(':');
        return colon < 0 ? name : name.substring(colon + 1);
    }

    private static String textOf(Element element) {
        return element == null ? null : element.getTextContent().trim();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String safe(String text) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ");
        return flat.length() > 200 ? flat.substring(0, 200) : flat;
    }

    /**
     * CAS 票据校验结果。
     *
     * @param user   登录用户名（{@code cas:user}）
     * @param attributes 属性集合（CAS 3.0 才有）
     * @param proxyGrantingTicket PGT（未启用代理时为 null）
     */
    public record CasTicket(String user, Map<String, Object> attributes, String proxyGrantingTicket) {

        /**
         * 紧凑构造器：属性做防御性拷贝。
         */
        public CasTicket {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }
}
