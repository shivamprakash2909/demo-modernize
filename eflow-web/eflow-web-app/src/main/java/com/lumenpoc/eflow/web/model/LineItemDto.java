package com.lumenpoc.eflow.web.model;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlRootElement;

@XmlRootElement(name = "line-item")
@XmlAccessorType(XmlAccessType.FIELD)
public class LineItemDto {
    @XmlAttribute(name = "sku")
    private String sku;

    @XmlAttribute(name = "qty")
    private int quantity;

    public LineItemDto() { }

    public LineItemDto(String sku, int quantity) {
        this.sku = sku;
        this.quantity = quantity;
    }

    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
}
