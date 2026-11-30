package com.chua.starter.common.support.http.soap;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SOAP 调用结果：原始报文 + 已解析的 DOM + 少量取值便捷方法。
 *
 * <p>调用方通常只需要 {@link #text(String)} 取一个字段；需要处理复杂结构时
 * 用 {@link #document()} 或 {@link #bodyElement()} 自己走 DOM。</p>
 *
 * <p><b>为什么同时保留原文与 DOM</b>：原文用于排查（上游报文格式一变，
 * 光看取不到值无法定位），DOM 用于取值。两者都从同一份响应体来，不会不一致。</p>
 *
 * <p>本类不可变；{@link #document()} 返回的 DOM 由本类持有，调用方只读不改。</p>
 *
 * @param status   HTTP 状态码
 * @param rawBody  原始响应体（非 null，空响应为 {@code ""}）
 * @param headers  响应头，键名大小写不敏感
 * @param document 已解析的 DOM；响应体为空时为 null
 * @author CH
 * @since 4.0.0.56
 */
public record SoapResponse(int status, String rawBody, Map<String, List<String>> headers, Document document) {

    /**
     * 规整入参：响应体 null 归一为空串，响应头做防御性拷贝。
     *
     * @param status   HTTP 状态码
     * @param rawBody  原始响应体
     * @param headers  响应头
     * @param document 已解析的 DOM
     */
    public SoapResponse {
        rawBody = rawBody == null ? "" : rawBody;
        headers = headers == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    /**
     * 取第一个同名响应头的值（大小写不敏感）。
     *
     * @param name 头名
     * @return 头值；不存在时为 null
     */
    public String header(String name) {
        if (name == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                List<String> values = entry.getValue();
                return values == null || values.isEmpty() ? null : values.get(0);
            }
        }
        return null;
    }

    /**
     * 取信封 {@code Body} 下的第一个元素（即业务响应根元素）。
     *
     * @return 业务响应元素；Body 为空或响应体为空时为 null
     */
    public Element bodyElement() {
        Element body = SoapXml.findBody(document);
        if (body == null) {
            return null;
        }
        NodeList children = body.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                return (Element) node;
            }
        }
        return null;
    }

    /**
     * 按本地名深度优先查找 {@code Body} 下的第一个元素（忽略命名空间与前缀）。
     *
     * <p>深度优先是刻意的：SOAP 响应常见 {@code <Result><Status>OK</Status></Result>}
     * 这种包裹结构，按层找会让调用方写一长串路径。</p>
     *
     * @param localName 元素本地名
     * @return 匹配的元素；找不到时为 null
     */
    public Element element(String localName) {
        if (localName == null) {
            return null;
        }
        return search(SoapXml.findBody(document), localName);
    }

    /**
     * 取指定本地名元素的文本内容（去首尾空白）。
     *
     * @param localName 元素本地名
     * @return 文本；元素不存在或内容为空白时为 null
     */
    public String text(String localName) {
        return SoapXml.textOf(element(localName));
    }

    /**
     * 取信封 {@code Body} 的内部 XML（业务报文本身）。
     *
     * @return 内部 XML；Body 不存在时为 null
     */
    public String payload() {
        return SoapXml.innerXml(SoapXml.findBody(document));
    }

    /**
     * 深度优先查找元素。
     *
     * @param parent    起始元素
     * @param localName 目标本地名
     * @return 匹配的元素；找不到时为 null
     */
    private static Element search(Element parent, String localName) {
        if (parent == null) {
            return null;
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            if (localName.equals(SoapXml.localNameOf(node))) {
                return (Element) node;
            }
            Element found = search((Element) node, localName);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
