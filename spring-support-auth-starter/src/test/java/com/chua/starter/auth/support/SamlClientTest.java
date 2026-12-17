package com.chua.starter.auth.support;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SAML 门户测试：入口 = {@link SamlClient}。
 *
 * <p>覆盖 AuthnRequest/Redirect 生成、响应解析（受众/时间/属性）、签名校验（真实 RSA 自签信封）与失败分支。</p>
 */
class SamlClientTest {

    private static final String AUDIENCE = "https://sp.example.com/metadata";

    private static String responseXml(String audience, String notOnOrAfter) {
        return """
                <samlp:Response xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol"
                                xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion"
                                ID="_r1" Version="2.0">
                  <saml:Issuer>https://idp.example.com</saml:Issuer>
                  <samlp:Status>
                    <samlp:StatusCode Value="urn:oasis:names:tc:SAML:2.0:status:Success"/>
                  </samlp:Status>
                  <saml:Assertion ID="_a1" Version="2.0">
                    <saml:Issuer>https://idp.example.com</saml:Issuer>
                    <saml:Subject>
                      <saml:NameID Format="urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified">alice</saml:NameID>
                    </saml:Subject>
                    <saml:Conditions NotBefore="2020-01-01T00:00:00Z" NotOnOrAfter="%s">
                      <saml:AudienceRestriction>
                        <saml:Audience>%s</saml:Audience>
                      </saml:AudienceRestriction>
                    </saml:Conditions>
                    <saml:AuthnStatement SessionIndex="_session-1" AuthnInstant="2026-12-17T00:00:00Z"/>
                    <saml:AttributeStatement>
                      <saml:Attribute Name="role">
                        <saml:AttributeValue>admin</saml:AttributeValue>
                      </saml:Attribute>
                      <saml:Attribute Name="groups">
                        <saml:AttributeValue>ops</saml:AttributeValue>
                        <saml:AttributeValue>dev</saml:AttributeValue>
                      </saml:Attribute>
                    </saml:AttributeStatement>
                  </saml:Assertion>
                </samlp:Response>
                """.formatted(notOnOrAfter, audience);
    }

    private static String toBase64(String xml) {
        return Base64.getEncoder().encodeToString(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * AuthnRequest：ID/Issuer/ACS 必须齐全，Redirect 地址带 SAMLRequest。
     */
    @Test
    void createsAuthnRequestAndRedirectUrl() {
        SamlClient client = new SamlClient(AUDIENCE, "https://sp.example.com/acs");
        SamlClient.SamlAuthnRequest request = client.createAuthnRequest("https://idp.example.com/sso");
        assertTrue(request.id().startsWith("_"));
        assertTrue(request.xml().contains("<saml:Issuer>" + AUDIENCE + "</saml:Issuer>"));
        assertTrue(request.xml().contains("AssertionConsumerServiceURL=\"https://sp.example.com/acs\""));
        assertTrue(request.redirectUrl().startsWith("https://idp.example.com/sso?SAMLRequest="));
    }

    /**
     * 解析成功响应：NameID、SessionIndex、受众、属性（多值转 List）。
     */
    @Test
    void parsesAssertion() {
        SamlClient client = new SamlClient(AUDIENCE, "https://sp.example.com/acs");
        SamlClient.SamlAssertion assertion = client.parseResponse(
                toBase64(responseXml(AUDIENCE, "2035-01-01T00:00:00Z")));
        assertEquals("alice", assertion.nameId());
        assertEquals("_session-1", assertion.sessionIndex());
        assertEquals(AUDIENCE, assertion.audience());
        assertEquals("admin", assertion.attributes().get("role"));
        assertEquals(List.of("ops", "dev"), assertion.attributes().get("groups"));
    }

    /**
     * 受众不匹配与断言过期必须拒绝。
     */
    @Test
    void rejectsWrongAudienceAndExpiredAssertion() {
        SamlClient client = new SamlClient(AUDIENCE, "https://sp.example.com/acs");
        assertEquals("SAML_AUDIENCE_MISMATCH", assertThrows(AuthException.class,
                () -> client.parseResponse(toBase64(responseXml("https://other-sp", "2035-01-01T00:00:00Z")))).getCode());
        assertEquals("SAML_EXPIRED", assertThrows(AuthException.class,
                () -> client.parseResponse(toBase64(responseXml(AUDIENCE, "2021-01-01T00:00:00Z")))).getCode());
    }

    /**
     * 已配置 IdP 公钥但响应没有签名 → 必须拒绝，不能放行。
     */
    @Test
    void rejectsUnsignedResponseWhenKeyConfigured() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        SamlClient client = SamlClient.builder(AUDIENCE, "https://sp.example.com/acs")
                .idpPublicKey(keyPair.getPublic()).build();
        assertEquals("SAML_SIGNATURE_MISSING", assertThrows(AuthException.class,
                () -> client.parseResponse(toBase64(responseXml(AUDIENCE, "2035-01-01T00:00:00Z")))).getCode());
    }

    /**
     * 真实 RSA 信封签名：自签后能通过校验，篡改后必须失败。
     */
    @Test
    void verifiesEnvelopedSignature() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        Document document = parse("""
                <saml:Assertion xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion" ID="_a1" Version="2.0">
                  <saml:Issuer>https://idp.example.com</saml:Issuer>
                  <saml:Subject><saml:NameID>alice</saml:NameID></saml:Subject>
                </saml:Assertion>
                """);
        Element assertion = document.getDocumentElement();
        assertion.setIdAttribute("ID", true);

        XMLSignatureFactory factory = XMLSignatureFactory.getInstance("DOM");
        Reference reference = factory.newReference("#_a1",
                factory.newDigestMethod(DigestMethod.SHA256, null),
                List.of(factory.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null),
                        factory.newTransform(CanonicalizationMethod.EXCLUSIVE, (TransformParameterSpec) null)),
                null, null);
        SignedInfo signedInfo = factory.newSignedInfo(
                factory.newCanonicalizationMethod(CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                factory.newSignatureMethod(SignatureMethod.RSA_SHA256, null),
                List.of(reference));
        KeyInfoFactory keyInfoFactory = factory.getKeyInfoFactory();
        KeyInfo keyInfo = keyInfoFactory.newKeyInfo(List.of(keyInfoFactory.newKeyValue(keyPair.getPublic())));

        DOMSignContext signContext = new DOMSignContext(keyPair.getPrivate(), assertion);
        factory.newXMLSignature(signedInfo, keyInfo).sign(signContext);

        NodeList signatures = assertion.getElementsByTagNameNS("*", "Signature");
        assertEquals(1, signatures.getLength());
        Element signature = (Element) signatures.item(0);
        assertTrue(SamlClient.verifyXmlSignature(signature, keyPair.getPublic()));

        // 篡改断言内容后签名必须失效（JDK 可能抛 URIReference 异常，也可能返回 false）
        Element issuer = (Element) assertion.getElementsByTagNameNS("*", "Issuer").item(0);
        issuer.setTextContent("https://evil.example.com");
        boolean accepted;
        try {
            accepted = SamlClient.verifyXmlSignature(signature, keyPair.getPublic());
        } catch (AuthException error) {
            accepted = false;
        }
        assertTrue(!accepted);
    }

    /**
     * LogoutRequest：NameID 与 SessionIndex 都要带出。
     */
    @Test
    void createsLogoutRequest() {
        SamlClient client = new SamlClient(AUDIENCE, "https://sp.example.com/acs");
        SamlClient.SamlLogoutRequest request = client.createLogoutRequest("alice", "_session-1",
                "https://idp.example.com/slo");
        assertTrue(request.xml().contains("<saml:NameID>alice</saml:NameID>"));
        assertTrue(request.xml().contains("<samlp:SessionIndex>_session-1</samlp:SessionIndex>"));
        assertTrue(request.redirectUrl().contains("SAMLRequest="));
    }
}
