package com.lumenpoc.eflow.web.model;

import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBException;
import javax.xml.bind.Marshaller;
import javax.xml.bind.Unmarshaller;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Thread-safe JAXB codec producing XML compatible with legacy Castor OrderCodec and parsing both <order> and <webOrder>.
 */
public final class OrderXmlCodec {
    private static final JAXBContext CTX;

    static {
        try {
            CTX = JAXBContext.newInstance(OrderDocument.class, NotificationDocument.class, AddressDto.class, LineItemDto.class);
        } catch (JAXBException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private OrderXmlCodec() { }

    public static String toXml(Object jaxbObj) {
        try {
            StringWriter w = new StringWriter();
            Marshaller m = CTX.createMarshaller();
            m.setProperty(Marshaller.JAXB_FRAGMENT, Boolean.TRUE);
            m.marshal(jaxbObj, w);
            return w.toString();
        } catch (JAXBException e) {
            throw new IllegalStateException("Failed to marshal XML", e);
        }
    }

    public static OrderDocument orderFromXml(String xml) {
        try {
            Unmarshaller u = CTX.createUnmarshaller();
            return (OrderDocument) u.unmarshal(new StringReader(xml));
        } catch (JAXBException e) {
            throw new IllegalArgumentException("Invalid <order> XML", e);
        }
    }

    public static NotificationDocument notificationFromXml(String xml) {
        try {
            Unmarshaller u = CTX.createUnmarshaller();
            return (NotificationDocument) u.unmarshal(new StringReader(xml));
        } catch (JAXBException e) {
            throw new IllegalArgumentException("Invalid <notification> XML", e);
        }
    }

    /**
     * Parses either WLI <order> XML or WLS <webOrder> XML into a typed OrderDocument.
     * Throws IllegalArgumentException on malformed or incomplete XML (no swallow-and-ack).
     */
    public static OrderDocument parseIncomingOrder(String xml) {
        if (xml == null || xml.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty order XML");
        }
        String trimmed = xml.trim();
        if (trimmed.startsWith("<order")) {
            OrderDocument doc = orderFromXml(trimmed);
            validateOrder(doc);
            return doc;
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document d = f.newDocumentBuilder().parse(new InputSource(new StringReader(trimmed)));
            Element root = d.getDocumentElement();
            if (!"webOrder".equals(root.getTagName())) {
                throw new IllegalArgumentException("Unexpected root element: " + root.getTagName());
            }
            OrderDocument doc = new OrderDocument();
            doc.setOrderId(requireAttr(root, "id"));
            doc.setCustomerId(requireAttr(root, "customer"));
            doc.setAmount(new BigDecimal(requireAttr(root, "amount")));
            String ship = requireAttr(root, "ship");
            String[] parts = ship.split("\\|", -1);
            if (parts.length != 3 || parts[0].trim().isEmpty() || parts[1].trim().isEmpty() || parts[2].trim().isEmpty()) {
                throw new IllegalArgumentException("Invalid ship attribute format (expected street|city|postcode)");
            }
            doc.setShipTo(new AddressDto(parts[0].trim(), parts[1].trim(), parts[2].trim()));
            NodeList nl = root.getElementsByTagName("item");
            for (int i = 0; i < nl.getLength(); i++) {
                Element it = (Element) nl.item(i);
                String sku = requireAttr(it, "sku");
                int qty = Integer.parseInt(requireAttr(it, "qty"));
                if (qty <= 0) {
                    throw new IllegalArgumentException("Quantity must be positive for sku " + sku);
                }
                doc.getItems().add(new LineItemDto(sku, qty));
            }
            validateOrder(doc);
            return doc;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed webOrder XML", e);
        }
    }

    private static String requireAttr(Element el, String name) {
        String v = el.getAttribute(name);
        if (v == null || v.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing attribute: " + name);
        }
        return v.trim();
    }

    private static void validateOrder(OrderDocument doc) {
        if (doc.getOrderId() == null || doc.getOrderId().trim().isEmpty()) {
            throw new IllegalArgumentException("orderId is required");
        }
        if (doc.getCustomerId() == null || doc.getCustomerId().trim().isEmpty()) {
            throw new IllegalArgumentException("customerId is required");
        }
        if (doc.getAmount() == null || doc.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (doc.getShipTo() == null) {
            throw new IllegalArgumentException("shipTo is required");
        }
    }
}
