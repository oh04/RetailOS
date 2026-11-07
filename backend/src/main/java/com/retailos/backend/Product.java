package com.retailos.backend;
import java.time.LocalDate;
import java.math.BigDecimal;
public record Product(long id, String name, int quantity, String category, LocalDate expirationDate,
                      int floorCapacity, int backroomQuantity, int alertPercent, BigDecimal price) {
    public int alertAt() { return (int) Math.ceil(floorCapacity * alertPercent / 100.0); }
}
