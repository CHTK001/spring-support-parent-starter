package com.chua.starter.auth.support;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * SAML 2.0 SP 客户端：生成 AuthnRequest（POST / Redirect 绑定）、消费 IdP 的 Response / Assertion、
 * 生成 LogoutRequest，并按配置的签名证书校验 XML 签名。
 *
 * <p>本实现只依赖 JDK（{@code javax.xml.crypto}），不引入 OpenSAML。覆盖 SP 发起的 Web SSO 主链路；
 * 加密断言（EncryptedAssertion）、SLO 的完整往返、Artifact 绑定未实现，遇到会显式报错，不静默放行。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class SamlClient {

    private static final String NS_PROTOCOL = "urn:oasis:names:tc:SAML:2.0:protocol";
    private static final String NS_ASSERTION = "urn:oasis:names:tc:SAML:2.0:assertion";
    private static final String STATUS_SUCCESS = "urn:oasis:names:tc:SAML:2.0:status:Success";

    private final String spEntityId;
    private final String acsUrl;
    private final List<PublicKey> idpKeys;
    private final long skewSeconds;

    /**
     * 构造（不校验签名，仅解析与时间/受众校验）。
     *
     * @param spEntityId SP 实体标识（通常为元数据 URL 或应用标识）
     * @param acsUrl     断言消费地址
     */
    public SamlClient(String spEntityId, String acsUrl) {
        this(spEntityId, acsUrl, List.of(), 120);
    }

    private SamlClient(String spEntityId, String acsUrl, List<PublicKey> idpKeys, long skewSeconds) {
        if (spEntityId == null || spEntityId.isBlank()) {
            throw new IllegalArgumentException("spEntityId 不能为空");
        }
        if (acsUrl == null || acsUrl.isBlank()) {
            throw new IllegalArgumentException("acsUrl 不能为空");
        }
        this.spEntityId = spEntityId;
        this.acsUrl = acsUrl;
        this.idpKeys = List.copyOf(idpKeys);
        this.skewSeconds = Math.max(0, skewSeconds);
    }

    /**
     * 建构建器（可配 IdP 签名证书与时钟偏移）。
     *
     * @param spEntityId SP 实体标识
     * @param acsUrl     断言消费地址
     * @return 构建器
     */
    public static Builder builder(String spEntityId, String acsUrl) {
        return new Builder(spEntityId, acsUrl);
    }

    /**
     * 生成 AuthnRequest（POST 绑定用 XML，Redirect 绑定用 {@link #redirectUrl}）。
     *
     * @param idpSsoUrl IdP 单点登录地址（可空；为空时 Destination 省略）
     * @return 请求体（含 id 与 xml）
     */
    public SamlAuthnRequest createAuthnRequest(String idpSsoUrl) {
        String id = "_" + JwtSigner.newNonce().replace("-", "").replace("_", "");
        String issueInstant = Instant.now().toString();
        StringBuilder xml = new StringBuilder(512);
        xml.append("<samlp:AuthnRequest xmlns:samlp=\"").append(NS_PROTOCOL)
                .append("\" xmlns:saml=\"").append(NS_ASSERTION)
                .append("\" ID=\"").append(id)
                .append("\" Version=\"2.0\"")
                .append(" IssueInstant=\"").append(issueInstant).append('"');
        if (idpSsoUrl != null && !idpSsoUrl.isBlank()) {
            xml.append(" Destination=\"").append(escape(idpSsoUrl)).append('"');
        }
        xml.append(" AssertionConsumerServiceURL=\"").append(escape(acsUrl)).append('"')
                .append(" ProtocolBinding=\"urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST\">")
                .append("<saml:Issuer>").append(escape(spEntityId)).append("</saml:Issuer>")
                .append("<samlp:NameIDPolicy AllowCreate=\"true\"")
                .append(" Format=\"urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified\"/>")
                .append("</samlp:AuthnRequest>");
        String requestXml = xml.toString();
        return new SamlAuthnRequest(id, requestXml, redirectUrl(idpSsoUrl, requestXml, null));
    }

    /**
     * 生成 Redirect 绑定地址（DEFLATE + Base64 + URL 编码）。
     *
     * @param idpSsoUrl IdP 单点登录地址
     * @param requestXml AuthnRequest / LogoutRequest 的 XML
     * @param relayState RelayState（可空）
     * @return 跳转地址
     */
    public String redirectUrl(String idpSsoUrl, String requestXml, String relayState) {
        if (idpSsoUrl == null || idpSsoUrl.isBlank()) {
            throw new IllegalArgumentException("idpSsoUrl 不能为空");
        }
        String encoded = base64(deflate(requestXml.getBytes(StandardCharsets.UTF_8)));
        StringBuilder url = new StringBuilder(idpSsoUrl);
        url.append(idpSsoUrl.contains("?") ? '&' : '?')
                .append("SAMLRequest=").append(urlEncode(encoded));
        if (relayState != null && !relayState.isBlank()) {
            url.append("&RelayState=").append(urlEncode(relayState));
        }
        return url.toString();
    }

    /**
     * 消费 IdP 的 SAMLResponse（POST 绑定的 Base64 XML）。
     *
     * @param samlResponseBase64 Base64 响应
     * @return 断言
     */
    public SamlAssertion parseResponse(String samlResponseBase64) {
        if (samlResponseBase64 == null || samlResponseBase64.isBlank()) {
            throw new AuthException("SAML_RESPONSE_MISSING", "SAMLResponse 为空");
        }
        String xml = new String(Base64.getMimeDecoder().decode(samlResponseBase64.trim()), StandardCharsets.UTF_8);
        Document document = parseXml(xml);
        if (document.getDocumentElement() != null) {
            registerIds(document.getDocumentElement());
        }
        Element response = document.getDocumentElement();
        if (!"Response".equals(localName(response))) {
            throw new AuthException("SAML_RESPONSE_INVALID", "根节点不是 samlp:Response");
        }
        verifyStatus(response);
        Element assertion = firstByLocalName(document, "Assertion");
        if (assertion == null) {
            if (firstByLocalName(document, "EncryptedAssertion") != null) {
                throw new AuthException("SAML_ENCRYPTED_UNSUPPORTED",
                        "暂不支持 EncryptedAssertion，请在 IdP 关闭断言加密或提供解密密钥");
            }
            throw new AuthException("SAML_ASSERTION_MISSING", "响应中没有 Assertion");
        }
        verifySignatureIfConfigured(assertion, response);
        return readAssertion(assertion);
    }

    /**
     * 生成 LogoutRequest XML（Redirect 绑定用 {@link #redirectUrl}）。
     *
     * @param nameId       NameID
     * @param sessionIndex AuthnStatement 的 SessionIndex（可空）
     * @param idpSloUrl    IdP 单点登出地址（可空）
     * @return LogoutRequest
     */
    public SamlLogoutRequest createLogoutRequest(String nameId, String sessionIndex, String idpSloUrl) {
        if (nameId == null || nameId.isBlank()) {
            throw new IllegalArgumentException("nameId 不能为空");
        }
        String id = "_" + JwtSigner.newNonce().replace("-", "").replace("_", "");
        StringBuilder xml = new StringBuilder(384);
        xml.append("<samlp:LogoutRequest xmlns:samlp=\"").append(NS_PROTOCOL)
                .append("\" xmlns:saml=\"").append(NS_ASSERTION)
                .append("\" ID=\"").append(id)
                .append("\" Version=\"2.0\"")
                .append(" IssueInstant=\"").append(Instant.now()).append('"');
        if (idpSloUrl != null && !idpSloUrl.isBlank()) {
            xml.append(" Destination=\"").append(escape(idpSloUrl)).append('"');
        }
        xml.append('>')
                .append("<saml:Issuer>").append(escape(spEntityId)).append("</saml:Issuer>")
                .append("<saml:NameID>").append(escape(nameId)).append("</saml:NameID>");
        if (sessionIndex != null && !sessionIndex.isBlank()) {
            xml.append("<samlp:SessionIndex>").append(escape(sessionIndex)).append("</samlp:SessionIndex>");
        }
        xml.append("</samlp:LogoutRequest>");
        String requestXml = xml.toString();
        return new SamlLogoutRequest(id, requestXml,
                idpSloUrl == null || idpSloUrl.isBlank() ? null : redirectUrl(idpSloUrl, requestXml, null));
    }

    /**
     * 校验 XML 数字签名（信封式，Reference 指向同文档元素）。
     *
     * @param signatureElement {@code ds:Signature} 元素
     * @param publicKey        IdP 签名公钥
     * @return 校验通过返回 true
     */
    public static boolean verifyXmlSignature(Element signatureElement, PublicKey publicKey) {
        try {
            Document document = signatureElement.getOwnerDocument();
            if (document != null && document.getDocumentElement() != null) {
                registerIds(document.getDocumentElement());
            }
            XMLSignatureFactory factory = XMLSignatureFactory.getInstance("DOM");
            DOMValidateContext context = new DOMValidateContext(publicKey, signatureElement);
            XMLSignature signature = factory.unmarshalXMLSignature(context);
            return signature.validate(context);
        } catch (Exception e) {
            throw new AuthException("SAML_SIGNATURE_ERROR", "SAML 签名校验异常: " + e.getMessage(), e);
        }
    }

    /**
     * 把 XML 里的 ID 属性声明为 XML ID：JDK 的同文档引用（{@code Reference URI="#id"}）
     * 只认 DTD 或 {@code setIdAttribute} 声明的 ID，不做这一步会报「Cannot resolve element with ID」。
     *
     * @param element 根元素
     */
    static void registerIds(Element element) {
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element childElement) {
                declareId(childElement);
                registerIds(childElement);
            }
        }
    }

    private static void declareId(Element element) {
        for (String name : new String[]{"ID", "Id", "id"}) {
            if (element.hasAttribute(name) && !element.getAttribute(name).isBlank()) {
                try {
                    element.setIdAttribute(name, true);
                } catch (Exception ignored) {
                    // 同名属性已在别处声明或不可声明时跳过
                }
                return;
            }
        }
    }

    private void verifySignatureIfConfigured(Element assertion, Element response) {
        if (idpKeys.isEmpty()) {
            return;
        }
        Element signature = firstDescendantByLocalName(assertion, "Signature");
        if (signature == null) {
            signature = firstDescendantByLocalName(response, "Signature");
        }
        if (signature == null) {
            throw new AuthException("SAML_SIGNATURE_MISSING", "已配置 IdP 证书但响应中没有签名");
        }
        for (PublicKey key : idpKeys) {
            try {
                if (verifyXmlSignature(signature, key)) {
                    return;
                }
            } catch (AuthException ignored) {
                // 换下一把证书；全部失败后再抛
            }
        }
        throw new AuthException("SAML_SIGNATURE_INVALID", "SAML 签名校验失败");
    }

    private void verifyStatus(Element response) {
        Element status = firstDescendantByLocalName(response, "Status");
        if (status == null) {
            return;
        }
        Element statusCode = firstDescendantByLocalName(status, "StatusCode");
        String value = statusCode == null ? null : statusCode.getAttribute("Value");
        if (value != null && !value.endsWith("Success")) {
            Element message = firstDescendantByLocalName(status, "StatusMessage");
            throw new AuthException("SAML_STATUS_FAILED",
                    "IdP 返回失败状态: " + value + (message == null ? "" : " (" + message.getTextContent().trim() + ")"));
        }
    }

    private SamlAssertion readAssertion(Element assertion) {
        Element subject = firstDescendantByLocalName(assertion, "Subject");
        Element nameIdElement = subject == null ? null : firstDescendantByLocalName(subject, "NameID");
        String nameId = textOf(nameIdElement);
        if (nameId == null || nameId.isBlank()) {
            throw new AuthException("SAML_NAMEID_MISSING", "Assertion 缺少 NameID");
        }
        String nameIdFormat = nameIdElement.getAttribute("Format");
        String issuer = textOf(firstDescendantByLocalName(assertion, "Issuer"));
        String sessionIndex = null;
        Element authnStatement = firstDescendantByLocalName(assertion, "AuthnStatement");
        if (authnStatement != null) {
            sessionIndex = authnStatement.getAttribute("SessionIndex");
        }
        Element conditions = firstDescendantByLocalName(assertion, "Conditions");
        String notBefore = null;
        String notOnOrAfter = null;
        String audience = null;
        if (conditions != null) {
            notBefore = emptyToNull(conditions.getAttribute("NotBefore"));
            notOnOrAfter = emptyToNull(conditions.getAttribute("NotOnOrAfter"));
            Element audienceElement = firstDescendantByLocalName(conditions, "Audience");
            audience = textOf(audienceElement);
        }
        verifyTimeWindow(notBefore, notOnOrAfter);
        if (audience != null && !audience.isBlank() && !audience.equals(spEntityId)) {
            throw new AuthException("SAML_AUDIENCE_MISMATCH", "受众不匹配: " + audience + "（期望 " + spEntityId + "）");
        }
        Map<String, Object> attributes = new LinkedHashMap<>();
        NodeList statements = assertion.getElementsByTagNameNS("*", "AttributeStatement");
        for (int i = 0; i < statements.getLength(); i++) {
            Element statement = (Element) statements.item(i);
            NodeList attributeNodes = statement.getElementsByTagNameNS("*", "Attribute");
            for (int j = 0; j < attributeNodes.getLength(); j++) {
                Element attribute = (Element) attributeNodes.item(j);
                String name = attribute.getAttribute("Name");
                List<String> values = new ArrayList<>();
                NodeList valueNodes = attribute.getElementsByTagNameNS("*", "AttributeValue");
                for (int k = 0; k < valueNodes.getLength(); k++) {
                    String text = valueNodes.item(k).getTextContent();
                    values.add(text == null ? "" : text.trim());
                }
                if (name != null && !name.isBlank()) {
                    attributes.put(name, values.size() == 1 ? values.get(0) : values);
                }
            }
        }
        return new SamlAssertion(nameId, nameIdFormat, sessionIndex, issuer, audience,
                notBefore, notOnOrAfter, attributes, assertion.getAttribute("ID"));
    }

    private void verifyTimeWindow(String notBefore, String notOnOrAfter) {
        Instant now = Instant.now();
        if (notBefore != null) {
            Instant from = Instant.parse(notBefore);
            if (now.plusSeconds(skewSeconds).isBefore(from)) {
                throw new AuthException("SAML_NOT_YET_VALID", "断言尚未生效: " + notBefore);
            }
        }
        if (notOnOrAfter != null) {
            Instant to = Instant.parse(notOnOrAfter);
            if (now.minusSeconds(skewSeconds).isAfter(to)) {
                throw new AuthException("SAML_EXPIRED", "断言已过期: " + notOnOrAfter);
            }
        }
    }

    private static Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw new AuthException("SAML_XML_INVALID", "SAML XML 解析失败: " + e.getMessage(), e);
        }
    }

    private static Element firstByLocalName(Document document, String name) {
        NodeList all = document.getElementsByTagNameNS("*", name);
        return all.getLength() == 0 ? null : (Element) all.item(0);
    }

    private static Element firstDescendantByLocalName(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        NodeList all = parent.getElementsByTagNameNS("*", name);
        return all.getLength() == 0 ? null : (Element) all.item(0);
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

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        ByteArrayOutputStream output = new ByteArrayOutputStream(data.length);
        try (DeflaterOutputStream stream = new DeflaterOutputStream(output, deflater)) {
            stream.write(data);
        } catch (Exception e) {
            throw new IllegalStateException("SAML 请求压缩失败", e);
        } finally {
            deflater.end();
        }
        return output.toByteArray();
    }

    private static String base64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * AuthnRequest。
     *
     * @param id          请求 ID（用于校验 InResponseTo）
     * @param xml         XML 正文（POST 绑定直接 Base64 提交）
     * @param redirectUrl Redirect 绑定跳转地址
     */
    public record SamlAuthnRequest(String id, String xml, String redirectUrl) {
    }

    /**
     * LogoutRequest。
     *
     * @param id          请求 ID
     * @param xml         XML 正文
     * @param redirectUrl Redirect 绑定跳转地址（未给 IdP 地址时为 null）
     */
    public record SamlLogoutRequest(String id, String xml, String redirectUrl) {
    }

    /**
     * 断言。
     *
     * @param nameId       NameID
     * @param nameIdFormat NameID 格式
     * @param sessionIndex AuthnStatement 的 SessionIndex（可空）
     * @param issuer       IdP 实体标识
     * @param audience     受众（应当等于 SP 实体标识）
     * @param notBefore    生效时间（ISO-8601，可空）
     * @param notOnOrAfter 失效时间（ISO-8601，可空）
     * @param attributes   属性
     * @param assertionId  Assertion 的 ID
     */
    public record SamlAssertion(String nameId, String nameIdFormat, String sessionIndex, String issuer,
                                String audience, String notBefore, String notOnOrAfter,
                                Map<String, Object> attributes, String assertionId) {

        /**
         * 紧凑构造器：属性做防御性拷贝。
         */
        public SamlAssertion {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }

    /**
     * 构建器。
     */
    public static final class Builder {
        private final String spEntityId;
        private final String acsUrl;
        private final List<PublicKey> idpKeys = new ArrayList<>();
        private long skewSeconds = 120;

        private Builder(String spEntityId, String acsUrl) {
            this.spEntityId = spEntityId;
            this.acsUrl = acsUrl;
        }

        /**
         * 添加 IdP 签名公钥（可多把，轮换期同时接受）。
         *
         * @param publicKey 公钥
         * @return 本构建器
         */
        public Builder idpPublicKey(PublicKey publicKey) {
            if (publicKey != null) {
                idpKeys.add(publicKey);
            }
            return this;
        }

        /**
         * 时钟偏移（秒，默认 120）。
         *
         * @param seconds 偏移
         * @return 本构建器
         */
        public Builder skewSeconds(long seconds) {
            this.skewSeconds = seconds;
            return this;
        }

        /**
         * 构建。
         *
         * @return 客户端
         */
        public SamlClient build() {
            return new SamlClient(spEntityId, acsUrl, idpKeys, skewSeconds);
        }
    }
}
