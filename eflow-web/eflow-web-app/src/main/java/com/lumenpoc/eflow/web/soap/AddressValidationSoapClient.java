package com.lumenpoc.eflow.web.soap;

import java.io.StringReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.jws.WebMethod;
import javax.jws.WebParam;
import javax.jws.WebResult;
import javax.jws.WebService;
import javax.jws.soap.SOAPBinding;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.jaxws.JaxWsProxyFactoryBean;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Apache CXF 3.5.x client replacing legacy Axis 1.4 AddressValidationClient.
 */
public class AddressValidationSoapClient {

    @WebService(targetNamespace = "urn:lumenpoc:oms")
    @SOAPBinding(style = SOAPBinding.Style.RPC)
    public interface AddressServicePort {
        @WebMethod(operationName = "validateAddress")
        @WebResult(name = "validateAddressReturn")
        String validateAddress(
                @WebParam(name = "scenario") String scenario,
                @WebParam(name = "street") String street,
                @WebParam(name = "city") String city,
                @WebParam(name = "postcode") String postcode);
    }

    public static final class ValidationResponse {
        private final String status;
        private final String normalized;

        public ValidationResponse(String status, String normalized) {
            this.status = status;
            this.normalized = normalized;
        }

        public String getStatus() { return status; }
        public String getNormalized() { return normalized; }
    }

    private final AddressServicePort port;

    public AddressValidationSoapClient(String endpointUrl, int timeoutMs, String username, String password) {
        JaxWsProxyFactoryBean factory = new JaxWsProxyFactoryBean();
        factory.setServiceClass(AddressServicePort.class);
        factory.setAddress(endpointUrl);
        if (username != null && !username.isEmpty()) {
            factory.setUsername(username);
            factory.setPassword(password);
        }
        this.port = (AddressServicePort) factory.create();
        Client client = ClientProxy.getClient(this.port);
        HTTPConduit conduit = (HTTPConduit) client.getConduit();
        HTTPClientPolicy policy = new HTTPClientPolicy();
        policy.setConnectionTimeout(timeoutMs);
        policy.setReceiveTimeout(timeoutMs);
        policy.setAllowChunking(false);
        conduit.setClient(policy);
    }

    public ValidationResponse validateAddress(String scenario, String street, String city, String postcode) {
        String raw = port.validateAddress(
                scenario == null ? "HAPPY" : scenario,
                street == null ? "" : street,
                city == null ? "" : city,
                postcode == null ? "" : postcode);
        Map<String, String> parsed = parseResultXml(raw);
        return new ValidationResponse(parsed.get("status"), parsed.get("normalized"));
    }

    static Map<String, String> parseResultXml(String xml) {
        if (xml == null || xml.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document d = f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            Map<String, String> out = new HashMap<String, String>();
            out.put("status", text(d, "status"));
            out.put("normalized", text(d, "normalized"));
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse SOAP address validation XML: " + xml, e);
        }
    }

    private static String text(Document d, String tag) {
        NodeList nl = d.getElementsByTagName(tag);
        return nl.getLength() > 0 ? nl.item(0).getTextContent() : "";
    }
}
