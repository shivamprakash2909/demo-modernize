package com.lumenpoc.eflow.web.model;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OrderXmlCodecTest {

    @Test
    void jaxbOrderXmlMatchesLegacyCastorStructure() {
        OrderDocument o = new OrderDocument();
        o.setOrderId("ORD-WF-01-HAPPY");
        o.setCustomerId("CUST-1001");
        o.setAmount(new BigDecimal("1200.00"));
        o.setShipTo(new AddressDto("1 Main St", "Springfield", "12345"));
        o.getItems().add(new LineItemDto("SKU-ROUTER-100", 1));
        o.getItems().add(new LineItemDto("SKU-SIM-5G", 2));

        String xml = OrderXmlCodec.toXml(o);
        assertTrue(xml.contains("<order id=\"ORD-WF-01-HAPPY\">"));
        assertTrue(xml.contains("<customer-id>CUST-1001</customer-id>"));
        assertTrue(xml.contains("<amount>1200.00</amount>"));
        assertTrue(xml.contains("<line-item sku=\"SKU-ROUTER-100\" qty=\"1\"/>"));

        OrderDocument parsed = OrderXmlCodec.parseIncomingOrder(xml);
        assertEquals("ORD-WF-01-HAPPY", parsed.getOrderId());
        assertEquals(0, new BigDecimal("1200.00").compareTo(parsed.getAmount()));
        assertEquals(2, parsed.getItems().size());
    }

    @Test
    void jaxbNotificationXmlMatchesLegacyCastorStructure() {
        NotificationDocument n = new NotificationDocument();
        n.setOrderId("ORD-WF-02-HAPPY");
        n.setCustomerId("CUST-1001");
        n.setSubject("Order Confirmation");
        n.setText("Order ORD-WF-02-HAPPY received");
        n.setItemCount(3);

        String xml = OrderXmlCodec.toXml(n);
        assertTrue(xml.contains("<notification order-id=\"ORD-WF-02-HAPPY\">"));
        assertTrue(xml.contains("<item-count>3</item-count>"));
        NotificationDocument back = OrderXmlCodec.notificationFromXml(xml);
        assertEquals("Order Confirmation", back.getSubject());
    }

    @Test
    void parsesWlsWebOrderAndRejectsPoisonXml() {
        String webOrder = "<webOrder id=\"WEB-1\" customer=\"CUST-1001\" amount=\"1200.0\" ship=\"1 Main St|Springfield|12345\">"
                + "<item sku=\"SKU-ROUTER-100\" qty=\"1\"/></webOrder>";
        OrderDocument doc = OrderXmlCodec.parseIncomingOrder(webOrder);
        assertEquals("WEB-1", doc.getOrderId());
        assertEquals("Springfield", doc.getShipTo().getCity());

        assertThrows(IllegalArgumentException.class,
                () -> OrderXmlCodec.parseIncomingOrder("<webOrder id=\"WEB-3\" customer="));
    }
}
