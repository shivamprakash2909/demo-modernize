package com.lumenpoc.eflow.web.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

/**
 * JAXB replacement for Castor Order mapping (conf/castor-mapping.xml), using BigDecimal for money.
 */
@XmlRootElement(name = "order")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"customerId", "amount", "shipTo", "items"})
public class OrderDocument {
    @XmlAttribute(name = "id")
    private String orderId;

    @XmlElement(name = "customer-id")
    private String customerId;

    @XmlElement(name = "amount")
    private BigDecimal amount;

    @XmlElement(name = "ship-to")
    private AddressDto shipTo;

    @XmlElement(name = "line-item")
    private List<LineItemDto> items = new ArrayList<LineItemDto>();

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public AddressDto getShipTo() { return shipTo; }
    public void setShipTo(AddressDto shipTo) { this.shipTo = shipTo; }
    public List<LineItemDto> getItems() { return items; }
    public void setItems(List<LineItemDto> items) { this.items = items; }
}
