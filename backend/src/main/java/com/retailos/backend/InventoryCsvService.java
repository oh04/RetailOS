package com.retailos.backend;

import java.util.List;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

@Service
public class InventoryCsvService {

    private final ProductService service;

    InventoryCsvService(ProductService service) {
        this.service = service;
    }

    private String escapeCell(String value) { return CsvCells.quote(value); }

    public String exportProducts(String category) { return exportProducts(category, null, null); }

    public String exportProducts(String category, LocalDate through, Integer threshold) {
        StringBuilder csv = new StringBuilder();
        csv.append("id,name,floorQuantity,section,expirationDate,floorCapacity,backroomQuantity,alertPercent,price\r\n");
        List<Product> products;
        if (category == null) {
            products = service.getProducts();
        } else {
            products = service.findProductsByCategory(category);
        }
        for (Product product : products) {
            if (through != null && (product.expirationDate() == null || product.expirationDate().isAfter(through))) continue;
            if (threshold != null && product.quantity() > threshold) continue;
            csv.append(escapeCell(String.valueOf(product.id())));
            csv.append(",");
            csv.append(escapeCell(product.name()));
            csv.append(",");
            csv.append(escapeCell(String.valueOf(product.quantity())));
            csv.append(",");
            csv.append(escapeCell(product.category()));
            csv.append(",");
            String expirationDate;
            if (product.expirationDate() == null) {
                expirationDate = "";
            } else {
                expirationDate = product.expirationDate().toString();
            }
            csv.append(escapeCell(expirationDate));
            csv.append(",").append(escapeCell(String.valueOf(product.floorCapacity())));
            csv.append(",").append(escapeCell(String.valueOf(product.backroomQuantity())));
            csv.append(",").append(escapeCell(String.valueOf(product.alertPercent())));
            csv.append(",").append(escapeCell(product.price().setScale(2).toPlainString()));
            csv.append("\r\n");
        }
        return csv.toString();

    }
}
