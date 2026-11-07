package com.retailos.backend;

import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import jakarta.validation.Validator;

@RestController
public class ProductDetailsController {
 private final SchedulingSetup setup;private final ProductService service;private final ProductRepository products;private final Validator validator;
 public ProductDetailsController(SchedulingSetup setup,ProductService service,ProductRepository products,Validator validator){this.setup=setup;this.service=service;this.products=products;this.validator=validator;}
 public record Details(Product product,Instant trackingSince,Instant lastSoldAt){}
 @GetMapping("/api/products/{id}/details") public Details details(@PathVariable long id){var p=products.findById(id).orElseThrow(()->setup.missing("Product not found"));return new Details(service.findProductById(id).orElseThrow(),p.getSalesTrackingSince(),p.getLastSoldAt());}
 public record Field(String field,String value){}
 @PatchMapping("/api/products/{id}/field") @Transactional public Product change(@PathVariable long id,@RequestBody Field field){
  if(!setup.actor().isManager())throw new AccessDeniedException("Supervisor access required");
  var p=products.findByIdForUpdate(id).orElseThrow(()->setup.missing("Product not found"));
  if(field.field()==null||field.value()==null)throw setup.bad("Choose a field and value");
  String name=p.getName(),category=p.getCategory();int quantity=p.getQuantity(),capacity=p.getFloorCapacity(),back=p.getBackroomQuantity(),percent=p.getAlertPercent();BigDecimal price=p.getPrice();
  try{switch(field.field()){
   case "name" -> name=field.value();case "category" -> category=field.value();
   case "quantity" -> quantity=Integer.parseInt(field.value());case "floorCapacity" -> capacity=Integer.parseInt(field.value());
   case "backroomQuantity" -> back=Integer.parseInt(field.value());case "alertPercent" -> percent=Integer.parseInt(field.value());
   case "price" -> price=new BigDecimal(field.value());default -> throw setup.bad("This field cannot be changed here");
  }}catch(NumberFormatException e){throw setup.bad("Enter a valid number");}
  if(category==null||setup.jdbc().queryForObject("SELECT count(*) FROM sections WHERE lower(name)=lower(?)",Integer.class,category.strip())==0)throw setup.bad("Choose an existing section");
  var request=new UpdateProductRequest(name,quantity,category,p.getExpirationDate(),capacity,back,percent,price);
  var violations=validator.validate(request);if(!violations.isEmpty())throw setup.bad(violations.iterator().next().getMessage());
  return service.update(id,request).orElseThrow();
 }
 public record SlowProduct(long id,String name,String section,int floorQuantity,int backroomQuantity,Instant lastSoldAt,Instant trackingSince,long daysWithoutSales){}
 public record SlowReport(int thresholdDays,List<SlowProduct> items){}
 @GetMapping("/api/inventory/slow-selling") public SlowReport slow(){
  if(!setup.actor().isManager())throw new AccessDeniedException("Supervisor access required");
  int days=setup.jdbc().queryForObject("SELECT slow_sales_days FROM store_policy WHERE id=1",Integer.class);
  var items=setup.jdbc().query("SELECT *,floor(extract(epoch FROM (CURRENT_TIMESTAMP-coalesce(last_sold_at,sales_tracking_since)))/86400)::bigint AS idle_days FROM products WHERE quantity::bigint+backroom_quantity>0 AND coalesce(last_sold_at,sales_tracking_since)<=CURRENT_TIMESTAMP-make_interval(days=>?) ORDER BY coalesce(last_sold_at,sales_tracking_since),id",(r,n)->new SlowProduct(r.getLong("id"),r.getString("name"),r.getString("category"),r.getInt("quantity"),r.getInt("backroom_quantity"),r.getTimestamp("last_sold_at")==null?null:r.getTimestamp("last_sold_at").toInstant(),r.getTimestamp("sales_tracking_since").toInstant(),r.getLong("idle_days")),days);
  return new SlowReport(days,items);
 }
}
