// java
package com.openclaw.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    private Order order;

    private String productName;
    private int quantity;
    private BigDecimal unitPriceUah;

    // getters / setters

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public BigDecimal getUnitPriceUah() { return unitPriceUah; }
    public void setUnitPriceUah(BigDecimal unitPriceUah) { this.unitPriceUah = unitPriceUah; }

    public BigDecimal getSubtotal() {
        if (unitPriceUah == null) {
            return BigDecimal.ZERO;
        }
        return unitPriceUah.multiply(BigDecimal.valueOf(quantity));
    }
}