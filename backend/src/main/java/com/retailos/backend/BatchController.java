package com.retailos.backend;

import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;

@RestController
public class BatchController {
    private final ProductRepository products;
    private final InventoryBatches batches;
    private final JdbcTemplate jdbc;
    private final CurrentActor actor;
    private final AuditService audit;
    public BatchController(ProductRepository products,InventoryBatches batches,JdbcTemplate jdbc,CurrentActor actor,AuditService audit) { this.products=products; this.batches=batches; this.jdbc=jdbc; this.actor=actor; this.audit=audit; }
    public record Receive(@NotNull @PositiveOrZero Integer floorQuantity,@NotNull @PositiveOrZero Integer backroomQuantity,LocalDate expirationDate) {}
    public record DateChange(LocalDate expirationDate) {}
    @GetMapping("/api/products/{id}/batches") public List<InventoryBatches.Batch> list(@PathVariable long id) { return batches.list(id); }
    @GetMapping("/api/inventory/expiration-batches") public List<InventoryBatches.Batch> expiring(@RequestParam(required=false) LocalDate through) { return batches.expiring(through==null?LocalDate.now().plusDays(7):through); }
    @GetMapping("/api/inventory/expiration-batches/export") public org.springframework.http.ResponseEntity<String> export(@RequestParam(required=false) LocalDate through) {
        StringBuilder csv=new StringBuilder("batchId,product,section,floorQuantity,backroomQuantity,expirationDate\r\n");
        for(var batch:expiring(through)) csv.append(CsvCells.quote(String.valueOf(batch.id()))).append(",").append(CsvCells.quote(batch.name())).append(",").append(CsvCells.quote(batch.section())).append(",").append(CsvCells.quote(String.valueOf(batch.floorQuantity()))).append(",").append(CsvCells.quote(String.valueOf(batch.backroomQuantity()))).append(",").append(CsvCells.quote(String.valueOf(batch.expirationDate()))).append("\r\n");
        return org.springframework.http.ResponseEntity.ok().header("Content-Type","text/csv; charset=UTF-8").header("Content-Disposition","attachment; filename=expiration-batches.csv").body(csv.toString());
    }
    @PostMapping("/api/products/{id}/batches") @Transactional public List<InventoryBatches.Batch> receive(@PathVariable long id,@Valid @RequestBody Receive request) {
        requireManager(); var product=lock(id); batches.requireNoPull(id);
        if((long)request.floorQuantity()+request.backroomQuantity()==0) throw bad("Receive at least one unit");
        long floor=(long)product.getQuantity()+request.floorQuantity(),back=(long)product.getBackroomQuantity()+request.backroomQuantity();
        if(floor>Integer.MAX_VALUE || back>Integer.MAX_VALUE || (product.getFloorCapacity()>0 && floor>product.getFloorCapacity())) throw bad("Quantity exceeds floor capacity or stock limits");
        jdbc.update("INSERT INTO stock_batches(product_id,floor_quantity,backroom_quantity,expiration_date) VALUES (?,?,?,?)",id,request.floorQuantity(),request.backroomQuantity(),request.expirationDate());
        product.setQuantity((int)floor); product.setBackroomQuantity((int)back); batches.earliest(product);
        audit.record("BATCH_RECEIVED","PRODUCT",id,"Received floor "+request.floorQuantity()+", backroom "+request.backroomQuantity()); return batches.list(id);
    }
    @PatchMapping("/api/inventory/batches/{id}/expiration") @Transactional public List<InventoryBatches.Batch> date(@PathVariable long id,@RequestBody DateChange request) {
        requireManager(); Long productId=jdbc.query("SELECT product_id FROM stock_batches WHERE id=?",(r,n)->r.getLong(1),id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Batch not found"));
        var product=lock(productId); batches.requireNoPull(productId);
        jdbc.update("UPDATE stock_batches SET expiration_date=? WHERE id=?",request.expirationDate(),id); batches.earliest(product);
        audit.record("BATCH_DATE_CHANGED","PRODUCT",productId,"Expiration date changed for batch "+id); return batches.list(productId);
    }
    private ProductEntity lock(long id) { return products.findByIdForUpdate(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found")); }
    private void requireManager() { if(!actor.isManager()) throw new org.springframework.security.access.AccessDeniedException("Manager permission required"); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
