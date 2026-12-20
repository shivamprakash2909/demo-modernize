package com.lumenpoc.eflow.web.model;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

/**
 * JAXB replacement for Castor Notification mapping (conf/castor-mapping.xml).
 */
@XmlRootElement(name = "notification")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"customerId", "subject", "text", "itemCount"})
public class NotificationDocument {
    @XmlAttribute(name = "order-id")
    private String orderId;

    @XmlElement(name = "customer-id")
    private String customerId;

    @XmlElement(name = "subject")
    private String subject;

    @XmlElement(name = "text")
    private String text;

    @XmlElement(name = "item-count")
    private int itemCount;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) { this.itemCount = itemCount; }
}
