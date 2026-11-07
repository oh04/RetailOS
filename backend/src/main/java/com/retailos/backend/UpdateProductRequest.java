package com.retailos.backend;

import java.time.LocalDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UpdateProductRequest(@NotBlank @Size(max = 200) String name, @NotNull @PositiveOrZero Integer quantity, @Pattern(regexp = "(?s).*\\S.*", message = "Category must not be blank") @Size(max = 80) String category, LocalDate expirationDate,
    @PositiveOrZero Integer floorCapacity, @PositiveOrZero Integer backroomQuantity,
    @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) Integer alertPercent,
    @jakarta.validation.constraints.DecimalMin("0.00") @jakarta.validation.constraints.Digits(integer = 10, fraction = 2) java.math.BigDecimal price){

}