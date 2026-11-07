package com.retailos.backend;

import java.time.LocalDate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "products")
public class ProductEntity {
    
    @GeneratedValue(strategy = GenerationType.IDENTITY) @Id private Long id;
    @Column(nullable = false, columnDefinition = "text") private String name;
    @Column(nullable = false, columnDefinition = "text") private String category = "Uncategorized";
    @Column(nullable = false) private int quantity;

    @Column()
    private LocalDate expirationDate;


    @Column(nullable = false) private int floorCapacity;
    @Column(nullable = false) private int backroomQuantity;
    @Column(nullable = false) private int alertPercent = 20;
    @Column(nullable = false, precision = 12, scale = 2) private java.math.BigDecimal price = java.math.BigDecimal.ZERO;
    public int getFloorCapacity() { return floorCapacity; }
    public void setFloorCapacity(int value) { floorCapacity = value; }
    public int getBackroomQuantity() { return backroomQuantity; }
    public void setBackroomQuantity(int value) { backroomQuantity = value; }
    public int getAlertPercent() { return alertPercent; }
    public void setAlertPercent(int value) { alertPercent = value; }
    public java.math.BigDecimal getPrice() { return price; }
    public void setPrice(java.math.BigDecimal value) { price = value; }
    @Column(nullable=false) private java.time.Instant salesTrackingSince=java.time.Instant.now();
    @Column private java.time.Instant lastSoldAt;
    public java.time.Instant getSalesTrackingSince(){return salesTrackingSince;}
    public java.time.Instant getLastSoldAt(){return lastSoldAt;}
    public void markSold(){lastSoldAt=java.time.Instant.now();}
    protected ProductEntity() {}

    public ProductEntity(String name, int quantity) {
        this.name = name;
        this.quantity = quantity;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getCategory(){
        return category;
    }

    public LocalDate getExpirationDate(){
        return expirationDate;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public void setCategory(String category){
        this.category = category;
    }

    public void setExpirationDate(LocalDate expirationDate){
        this.expirationDate = expirationDate;
    }
}
