package com.chua.starter.common.support.http.soap;

import com.chua.starter.common.support.http.ChannelHttp;
import com.chua.starter.common.support.http.ChannelHttpException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;

/**
 * SOAP 报文的最小 XML 工具：转义、解析、按本地名查找、Fault 提取。
 *
 * <p>只做 SOAP 客户端需要的那几件事，不追求通用 XML 能力——通用能力走
 * {@code com.chua.starter.common.support.xml.Xml}，本类不外露。</p>
 *
 * <p><b>安全口径</b>：解析器一律关闭 DTD 与外部实体（{@code disallow-doctype-decl}、
 * 外部通用/参数实体、外部 DTD 加载），避免上游响应被构造成 XXE 载荷时读取本机文件。
 * 工作区内没有现成的加固工厂可复用（各处 {@code DocumentBuilderFactory} 都是就地 new），
 * 因此这里自带一份，不依赖调用方记得设置。</p>
 *
 * @author CH
 * @since 4.0.0.56
 */
final class SoapXml {

    /** SOAP 信封的 {@code Body} 本地名。 */
    private static final String BODY = "Body";

    /** SOAP 信封的 {@code Fault} 本地名。 */
    private static final String FAULT = "Fault";

    /** SOAP 1.1 Fault 的 {@code faultcode} 元素名。 */
    private static final String FAULT_CODE_11 = "faultcode";

    /** SOAP 1.1 Fault 的 {@code faultstring} 元素名。 */
    private static final String FAULT_STRING_11 = "faultstring";

    /** SOAP 1.1 Fault 的 {@code detail} 元素名。 */
    private static final String DETAIL_11 = "detail";

    /** SOAP 1.2 Fault 的 {@code Code} 元素名。 */
    private static final String CODE_12 = "Code";

    /** SOAP 1.2 Fault 的 {@code Value} 元素名。 */
    private static final String VALUE_12 = "Value";

    /** SOAP 1.2 Fault 的 {@code Reason} 元素名。 */
    private static final String REASON_12 = "Reason";

    /** SOAP 1.2 Fault 的 {@code Text} 元素名。 */
    private static final String TEXT_12 = "Text";

    /** SOAP 1.2 Fault 的 {@code Detail} 元素名。 */
    private static final String DETAIL_12 = "Detail";

    private SoapXml() {
    }

    /**
     * 转义 XML 文本内容（{@code & < >} 三个必需字符，顺带转义引号便于复用）。
     *
     * @param text 原始文本，可为 null
     * @return 转义后的文本；入参为 null 时返回空串
     */
    static String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&apos;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 解析 XML 文本。
     *
     * <p>解析失败按「上游返回了不可解析的报文」处理：抛
     * {@link ChannelHttp.CODE_UPSTREAM_ERROR}，由调用方决定是否降级成「读原文」。</p>
     *
     * @param xml XML 文本
     * @return DOM 文档
     * @throws ChannelHttpException 报文不是合法 XML
     */
    static Document parse(String xml) {
        try {
            DocumentBuilder builder = newFactory().newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            // 默认 ErrorHandler 会把解析诊断直接打到 stderr（如 "[Fatal Error] :1:1: ..."）。
            // SOAP 上游返回 HTML 错误页、网关页时属常见情况，不该污染宿主日志；
            // 真正的失败信息已经由下方 ChannelHttpException 携带。
            builder.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(SAXParseException e) {
                    // 忽略：解析警告不改变报文可用性。
                }

                @Override
                public void error(SAXParseException e) {
                    // 忽略：错误统一由 parse 抛出的异常表达。
                }

                @Override
                public void fatalError(SAXParseException e) throws SAXException {
                    // 致命错误必须继续抛出，否则 DOM 可能只解析出半棵树。
                    throw e;
                }
            });
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new ChannelHttpException(ChannelHttp.CODE_UPSTREAM_ERROR, 0,
                    "SOAP 响应不是合法 XML: " + e.getMessage(), e);
        }
    }

    /**
     * 构造关闭 DTD 与外部实体的 {@link DocumentBuilderFactory}。
     *
     * <p>各 {@code setFeature} 单独 try/catch：不同解析器实现支持的特性集合不同，
     * 缺一个特性不应该让整个解析不可用（安全特性在 JDK 自带 Xerces 上全部支持）。</p>
     *
     * @return 加固后的工厂
     * @throws ParserConfigurationException 无法创建工厂
     */
    private static DocumentBuilderFactory newFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setExpandEntityReferences(false);
        factory.setXIncludeAware(false);
        feature(factory, XMLConstants.FEATURE_SECURE_PROCESSING, true);
        feature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
        feature(factory, "http://xml.org/sax/features/external-general-entities", false);
        feature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        feature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory;
    }

    /**
     * 设置一个解析特性，不支持时忽略。
     *
     * @param factory 工厂
     * @param name    特性名
     * @param value   特性值
     */
    private static void feature(DocumentBuilderFactory factory, String name, boolean value) {
        try {
            factory.setFeature(name, value);
        } catch (ParserConfigurationException ignored) {
            // 解析器实现不支持该特性：保留其余加固项即可。
        }
    }

    /**
     * 取第一个本地名匹配的直接子元素（忽略命名空间前缀）。
     *
     * @param parent    父元素
     * @param localName 目标本地名
     * @return 匹配的子元素，没有则 null
     */
    static Element firstChild(Element parent, String localName) {
        if (parent == null) {
            return null;
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && localName.equals(localNameOf(node))) {
                return (Element) node;
            }
        }
        return null;
    }

    /**
     * 取节点的本地名：命名空间感知解析时用 {@code getLocalName()}，
     * 非命名空间文档回落为去掉前缀的 {@code nodeName}。
     *
     * @param node 节点
     * @return 本地名
     */
    static String localNameOf(Node node) {
        String local = node.getLocalName();
        if (local != null) {
            return local;
        }
        String name = node.getNodeName();
        int colon = name.indexOf(':');
        return colon < 0 ? name : name.substring(colon + 1);
    }

    /**
     * 定位信封里的 {@code Body} 元素。
     *
     * @param document 响应文档
     * @return Body 元素，没有则 null
     */
    static Element findBody(Document document) {
        if (document == null) {
            return null;
        }
        Element root = document.getDocumentElement();
        if (root == null) {
            return null;
        }
        return BODY.equals(localNameOf(root)) ? root : firstChild(root, BODY);
    }

    /**
     * 定位信封里的 {@code Fault} 元素。
     *
     * @param document 响应文档
     * @return Fault 元素，没有则 null
     */
    static Element findFault(Document document) {
        return firstChild(findBody(document), FAULT);
    }

    /**
     * 把 Fault 元素翻译成异常，兼容 SOAP 1.1 与 1.2 两种结构。
     *
     * @param fault    Fault 元素
     * @param status   HTTP 状态码
     * @param rawBody  原始响应体，便于排查
     * @return SOAP Fault 异常
     */
    static SoapFaultException toFaultException(Element fault, int status, String rawBody) {
        String code = textOf(firstChild(fault, FAULT_CODE_11));
        if (code == null) {
            code = textOf(firstChild(firstChild(fault, CODE_12), VALUE_12));
        }
        String message = textOf(firstChild(fault, FAULT_STRING_11));
        if (message == null) {
            message = textOf(firstChild(firstChild(fault, REASON_12), TEXT_12));
        }
        Element detail = firstChild(fault, DETAIL_11);
        if (detail == null) {
            detail = firstChild(fault, DETAIL_12);
        }
        return new SoapFaultException(code, message, detail == null ? null : innerXml(detail), status, rawBody);
    }

    /**
     * 取元素文本内容并去空白。
     *
     * @param element 元素，可为 null
     * @return 文本；null 或全空白时返回 null
     */
    static String textOf(Element element) {
        if (element == null) {
            return null;
        }
        String text = element.getTextContent();
        if (text == null) {
            return null;
        }
        text = text.trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 序列化元素的子节点（不含元素自身）。
     *
     * @param element 元素
     * @return 内部 XML；序列化失败时返回 null
     */
    static String innerXml(Element element) {
        if (element == null) {
            return null;
        }
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            try {
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            } catch (IllegalArgumentException ignored) {
                // 实现不支持该属性：源已是内存 DOM，无外部访问风险。
            }
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            StringWriter writer = new StringWriter();
            NodeList children = element.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                transformer.transform(new DOMSource(children.item(i)), new StreamResult(writer));
            }
            return writer.toString();
        } catch (TransformerException e) {
            return null;
        }
    }
}
