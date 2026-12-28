package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.CaGenRequest;
import com.gregperlinli.certvault.domain.entities.GenResponse;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.cert.X509CertificateHolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Apple configuration profiles are well-formed property lists with the payloads iOS expects
 *
 * @author gregPerlinLi
 */
public class MobileConfigTest {

    /** Top-level dict of a plist as key to element */
    public static Map<String, Element> dict(Element dict) {
        Map<String, Element> m = new LinkedHashMap<>();
        NodeList children = dict.getChildNodes();
        String key = null;
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if ( !(n instanceof Element e) ) {
                continue;
            }
            if ( "key".equals(e.getTagName()) ) {
                key = e.getTextContent();
            } else {
                m.put(key, e);
            }
        }
        return m;
    }

    public static Map<String, Element> parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        // The DOCTYPE points at apple.com: never fetch it
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        Element top = (Element) doc.getDocumentElement().getElementsByTagName("dict").item(0);
        return dict(top);
    }

    public static List<Map<String, Element>> payloads(Map<String, Element> top) {
        List<Map<String, Element>> list = new ArrayList<>();
        NodeList items = top.get("PayloadContent").getChildNodes();
        for (int i = 0; i < items.getLength(); i++) {
            if ( items.item(i) instanceof Element e && "dict".equals(e.getTagName()) ) {
                list.add(dict(e));
            }
        }
        return list;
    }

    private static GenResponse root() {
        return CaGenerator.generateCaCertificate(new CaGenRequest().setAlgorithm("EC").setKeySize(256)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("A & B <Lab>")
                .setOrganizationalUnit("QA").setCommonName("Profile Root").setExpiry(3650).setComment("t"));
    }

    @Test
    void rootProfileIsAValidPlist() throws Exception {
        GenResponse ca = root();
        X509CertificateHolder cert = CertUtils.parseCertificate(ca.getCert());
        byte[] xml = MobileConfig.build("com.example.cv.ca.x", "Profile Root", "desc \"quoted\"", "A & B <Lab>",
                List.of(MobileConfig.Payload.certificate(cert)));

        Map<String, Element> top = parse(xml);
        assertEquals("Configuration", top.get("PayloadType").getTextContent());
        assertEquals("com.example.cv.ca.x", top.get("PayloadIdentifier").getTextContent());
        assertEquals("A & B <Lab>", top.get("PayloadOrganization").getTextContent(), "XML escaping round-trips");
        assertEquals("1", top.get("PayloadVersion").getTextContent());
        assertEquals("false", top.get("PayloadRemovalDisallowed").getTagName());
        List<Map<String, Element>> p = payloads(top);
        assertEquals(1, p.size());
        assertEquals("com.apple.security.root", p.getFirst().get("PayloadType").getTextContent());
        byte[] der = Base64.getMimeDecoder().decode(p.getFirst().get("PayloadContent").getTextContent());
        assertArrayEquals(cert.getEncoded(), der);
        // Same input, same profile: a reinstall replaces it
        assertArrayEquals(xml, MobileConfig.build("com.example.cv.ca.x", "Profile Root", "desc \"quoted\"",
                "A & B <Lab>", List.of(MobileConfig.Payload.certificate(cert))));
        assertNotEquals(top.get("PayloadUUID").getTextContent(), p.getFirst().get("PayloadUUID").getTextContent());
    }

    @Test
    void intermediateAndIdentityPayloadTypes() throws Exception {
        GenResponse root = root();
        GenResponse intermediate = CaGenerator.generateCaCertificate(new CaGenRequest().setAlgorithm("EC").setKeySize(256)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("Profile Issuing").setExpiry(1800).setComment("t")
                .setParentCa(root.getCert()).setParentCaPrivkey(root.getPrivkey()));
        byte[] p12 = Base64.getDecoder().decode(CertConverter.convertFromPemToPfx(intermediate.getCert(),
                intermediate.getPrivkey(), "secret"));
        Map<String, Element> top = parse(MobileConfig.build("com.example.cv.ssl.y", "n", "d", "o", List.of(
                MobileConfig.Payload.certificate(CertUtils.parseCertificate(root.getCert())),
                MobileConfig.Payload.certificate(CertUtils.parseCertificate(intermediate.getCert())),
                MobileConfig.Payload.identity(p12, "Profile Issuing"))));
        List<String> types = payloads(top).stream().map(m -> m.get("PayloadType").getTextContent()).toList();
        assertEquals(List.of("com.apple.security.root", "com.apple.security.pkcs1", "com.apple.security.pkcs12"), types);
        assertNull(payloads(top).get(2).get("Password"), "the PKCS#12 password is never written into the profile");
        assertEquals(3, payloads(top).stream().map(m -> m.get("PayloadUUID").getTextContent()).distinct().count());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "              | https://cv.example.com/       | com.example.cv",
            "              | http://CertVault.GDUT.edu.cn  | cn.edu.gdut.certvault",
            "              | http://127.0.0.1:1888         | com.certvault",
            "              | http://localhost:1888         | com.certvault",
            "              |                               | com.certvault",
            "cn.edu.gdut.nic.certvault | https://x.example.com | cn.edu.gdut.nic.certvault",
            "' Org.Example..CV_1 '     | https://x.example.com | org.example.cv-1",
    })
    void prefix(String configured, String baseUrl, String expected) {
        assertEquals(expected, MobileConfig.prefix(configured, baseUrl));
    }

    @Test
    void fileNames() {
        assertEquals("a_b_c", MobileConfig.fileName("a/b:c"));
        assertEquals("certificate", MobileConfig.fileName("///"));
    }
}
