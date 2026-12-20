package com.lumenpoc.sim;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Standalone downstream SOAP + health simulator on port 8090 for Docker Compose.
 * Compatible with legacy SoapSimServer operations (validateAddress, checkCredit) plus status.
 */
public class DownstreamSimMain {

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("SIM_PORT", "8090"));
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/health", new HttpHandler() {
            @Override
            public void handle(HttpExchange ex) throws IOException {
                byte[] b = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.sendResponseHeaders(200, b.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(b);
                }
            }
        });
        server.createContext("/oms/services", new HttpHandler() {
            @Override
            public void handle(HttpExchange ex) throws IOException {
                serveSoap(ex);
            }
        });
        server.start();
        System.out.println("downstream-sim listening on 0.0.0.0:" + port);
        Thread.sleep(Long.MAX_VALUE);
    }

    private static void serveSoap(HttpExchange ex) throws IOException {
        int status = 200;
        String xml;
        try {
            Map<String, String> p = new HashMap<String, String>();
            String op = parse(ex.getRequestBody(), p);
            String scenario = p.getOrDefault("scenario", "HAPPY");
            if ("validateAddress".equals(op)) {
                if ("DOWNSTREAM_FAIL".equals(scenario)) {
                    throw new IllegalStateException("Simulated downstream failure");
                }
                if ("TIMEOUT".equals(scenario)) {
                    sleep(1500);
                }
                boolean valid = !"REJECT".equals(scenario);
                String street = p.getOrDefault("street", "");
                String city = p.getOrDefault("city", "");
                String postcode = p.getOrDefault("postcode", "");
                String norm = street.toUpperCase() + ", " + city.toUpperCase() + " " + postcode;
                xml = response(op, "<result><status>" + (valid ? "VALID" : "INVALID")
                        + "</status><normalized>" + esc(norm) + "</normalized></result>");
            } else if ("checkCredit".equals(op)) {
                int attempt = Integer.parseInt(p.getOrDefault("attempt", "1"));
                if ("DOWNSTREAM_FAIL".equals(scenario) || ("RETRY".equals(scenario) && attempt == 1)) {
                    throw new IllegalStateException("Simulated downstream failure");
                }
                boolean declined = "REJECT".equals(scenario) || "CREDIT_DECLINED".equals(scenario);
                xml = response(op, "<result><decision>" + (declined ? "DECLINED" : "APPROVED")
                        + "</decision><score>" + (declined ? 410 : 720) + "</score></result>");
            } else if ("reportStatus".equals(op) || "status".equals(op)) {
                xml = response(op, "<result><accepted>true</accepted></result>");
            } else {
                throw new IllegalArgumentException("unknown operation " + op);
            }
        } catch (Exception e) {
            status = 500;
            xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\"><soapenv:Body>"
                    + "<soapenv:Fault><faultcode>soapenv:Server</faultcode><faultstring>"
                    + esc(String.valueOf(e.getMessage())) + "</faultstring></soapenv:Fault>"
                    + "</soapenv:Body></soapenv:Envelope>";
        }
        try {
            byte[] b = xml.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/xml; charset=utf-8");
            ex.sendResponseHeaders(status, b.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(b);
            }
        } catch (IOException ignored) {
            // client timed out
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String parse(InputStream in, Map<String, String> params) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        Document d = f.newDocumentBuilder().parse(new ByteArrayInputStream(bos.toByteArray()));
        Element body = null;
        for (Node c = d.getDocumentElement().getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element && "Body".equals(c.getLocalName())) {
                body = (Element) c;
            }
        }
        if (body == null) {
            throw new IllegalArgumentException("Missing SOAP Body");
        }
        Element op = null;
        for (Node c = body.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element) {
                op = (Element) c;
                break;
            }
        }
        if (op == null) {
            throw new IllegalArgumentException("Missing SOAP operation");
        }
        for (Node c = op.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element) {
                params.put(c.getLocalName(), c.getTextContent());
            }
        }
        return op.getLocalName();
    }

    private static String response(String op, String payload) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\" "
                + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><soapenv:Body>"
                + "<ns1:" + op + "Response xmlns:ns1=\"urn:lumenpoc:oms\">"
                + "<" + op + "Return xsi:type=\"xsd:string\">" + esc(payload) + "</" + op + "Return>"
                + "</ns1:" + op + "Response></soapenv:Body></soapenv:Envelope>";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
