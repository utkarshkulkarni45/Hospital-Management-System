package com.utkarsh.hms.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * A single catalogue of chargeable procedures, consumables and investigations.
 * It is a price list only: pharmacy stock is out of scope.
 */
@Entity
@Table(
        name = "billable_items",
        uniqueConstraints = @UniqueConstraint(name = "uk_billable_code", columnNames = "code")
)
@Getter
@Setter
@NoArgsConstructor
public class BillableItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BillableCategory category;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private boolean active = true;

    public BillableItem(String code, String name, BillableCategory category, BigDecimal unitPrice) {
        this.code = code;
        this.name = name;
        this.category = category;
        this.unitPrice = unitPrice;
    }
}
