package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryBatches {
    private final JdbcTemplate jdbc;
    public InventoryBatches(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record Batch(long id,long productId,String name,String section,int floorQuantity,int backroomQuantity,LocalDate expirationDate,Instant receivedAt) {}
    public void requireNoPull(long id) {
        if(jdbc.queryForObject("SELECT count(*) FROM backroom_pulls WHERE product_id=? AND status='STARTED'",Integer.class,id)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Complete or cancel the active pull before changing this product's stock");
    }
    public List<Batch> list(long id) {
        return jdbc.query("SELECT b.*,p.name,p.category FROM stock_batches b JOIN products p ON p.id=b.product_id WHERE b.product_id=? ORDER BY b.expiration_date NULLS LAST,b.id",(r,n)->map(r),id);
    }
    private Batch map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Batch(r.getLong("id"),r.getLong("product_id"),r.getString("name"),r.getString("category"),r.getInt("floor_quantity"),r.getInt("backroom_quantity"),r.getObject("expiration_date",LocalDate.class),r.getTimestamp("received_at").toInstant());
    }
    public List<Batch> expiring(LocalDate through) {
        return jdbc.query("SELECT b.*,p.name,p.category FROM stock_batches b JOIN products p ON p.id=b.product_id WHERE b.expiration_date<=? AND b.floor_quantity+b.backroom_quantity>0 ORDER BY b.expiration_date,b.id",(r,n)->map(r),through);
    }
    public void reconcile(ProductEntity product) {
        var batches=list(product.getId());
        if(batches.isEmpty()) {
            jdbc.update("INSERT INTO stock_batches(product_id,floor_quantity,backroom_quantity,expiration_date) VALUES (?,?,?,?)",product.getId(),product.getQuantity(),product.getBackroomQuantity(),product.getExpirationDate()); return;
        }
        int floor=batches.stream().mapToInt(Batch::floorQuantity).sum(),back=batches.stream().mapToInt(Batch::backroomQuantity).sum();
        change(product,product.getQuantity()-floor,true); change(product,product.getBackroomQuantity()-back,false);
        // A product with a single batch can still use the original date editor.
        if(batches.size()==1) jdbc.update("UPDATE stock_batches SET expiration_date=? WHERE id=?",product.getExpirationDate(),batches.getFirst().id());
        earliest(product);
    }
    private void change(ProductEntity p,int delta,boolean floor) {
        if(delta==0) return;
        String column=floor?"floor_quantity":"backroom_quantity";
        if(delta>0) {
            jdbc.update("INSERT INTO stock_batches(product_id,floor_quantity,backroom_quantity,expiration_date) VALUES (?,?,?,?)",p.getId(),floor?delta:0,floor?0:delta,p.getExpirationDate()); return;
        }
        int remaining=-delta;
        for(var batch:list(p.getId())) {
            int take=Math.min(remaining,floor?batch.floorQuantity():batch.backroomQuantity());
            if(take>0) jdbc.update("UPDATE stock_batches SET "+column+"="+column+"-? WHERE id=?",take,batch.id());
            remaining-=take; if(remaining==0) break;
        }
        if(remaining!=0) throw new IllegalStateException("Batch quantities do not match product quantities");
    }
    public int availableForPull(long id) {
        return jdbc.queryForObject("SELECT coalesce(sum(backroom_quantity),0) FROM stock_batches WHERE product_id=? AND (expiration_date IS NULL OR expiration_date>=?)",Integer.class,id,LocalDate.now());
    }
    public void transfer(ProductEntity product,int amount) {
        int remaining=amount;
        for(var batch:list(product.getId())) {
            if(batch.expirationDate()!=null && batch.expirationDate().isBefore(LocalDate.now())) continue;
            int take=Math.min(remaining,batch.backroomQuantity());
            if(take>0) jdbc.update("UPDATE stock_batches SET backroom_quantity=backroom_quantity-?,floor_quantity=floor_quantity+? WHERE id=?",take,take,batch.id());
            remaining-=take; if(remaining==0) break;
        }
        if(remaining!=0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Not enough eligible backroom stock remains");
        product.setQuantity(product.getQuantity()+amount); product.setBackroomQuantity(product.getBackroomQuantity()-amount); earliest(product);
    }
    public void earliest(ProductEntity product) {
        var dates=jdbc.query("SELECT min(expiration_date) FROM stock_batches WHERE product_id=? AND floor_quantity+backroom_quantity>0",(r,n)->r.getObject(1,LocalDate.class),product.getId());
        product.setExpirationDate(dates.isEmpty()?null:dates.getFirst());
    }
}
