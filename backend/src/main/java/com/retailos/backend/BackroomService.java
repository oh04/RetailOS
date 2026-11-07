package com.retailos.backend;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Comparator;

@Service
public class BackroomService {
    private final ProductRepository products;
    private final CurrentActor actor;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final InventoryBatches batches;
    public BackroomService(ProductRepository products, CurrentActor actor, AuditService audit, JdbcTemplate jdbc, InventoryBatches batches) {
        this.products=products; this.actor=actor; this.audit=audit; this.jdbc=jdbc; this.batches=batches;
    }
    public record Pull(long productId, String name, String section, int floorQuantity, int floorCapacity,
                       int backroomQuantity, int alertAt, int pullQuantity, int alertPercent, java.math.BigDecimal price) {}
    private int alertAt(ProductEntity product) { return (int)Math.ceil(product.getFloorCapacity()*product.getAlertPercent()/100.0); }
    private Pull response(ProductEntity p) {
        return new Pull(p.getId(),p.getName(),p.getCategory(),p.getQuantity(),p.getFloorCapacity(),p.getBackroomQuantity(),alertAt(p),
            Math.min(batches.availableForPull(p.getId()), Math.max(0,p.getFloorCapacity()-p.getQuantity())),p.getAlertPercent(),p.getPrice());
    }
    public java.util.List<Pull> priorities() {
        return products.findAllByOrderByIdAsc().stream().filter(p -> p.getFloorCapacity()>0 && p.getBackroomQuantity()>0
            && p.getQuantity()<p.getFloorCapacity() && p.getQuantity()<=alertAt(p)
            && batches.availableForPull(p.getId())>0
            && jdbc.queryForObject("SELECT count(*) FROM backroom_pulls WHERE product_id=? AND status='STARTED'",Integer.class,p.getId())==0)
            .sorted(Comparator.comparingDouble((ProductEntity p) -> (double)p.getQuantity()/p.getFloorCapacity()).thenComparing(ProductEntity::getId))
            .map(this::response).toList();
    }
    public record Summary(long floorUnits, long backroomUnits, long lowStockCount, long priorityCount) {}
    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Summary summary() {
        var all=products.findAllByOrderByIdAsc();
        return new Summary(all.stream().mapToLong(ProductEntity::getQuantity).sum(),all.stream().mapToLong(ProductEntity::getBackroomQuantity).sum(),
            all.stream().filter(p -> p.getFloorCapacity()>0 && p.getQuantity()<=alertAt(p)).count(), priorities().size());
    }
    public record Transfer(long id,long productId,String name,int quantity,int completedQuantity,Long actorId,String actorEmail,String status,java.time.Instant startedAt) {}
    private java.util.List<Transfer> transfers(String condition,Object... args) {
        return jdbc.query("SELECT b.*,p.name FROM backroom_pulls b LEFT JOIN products p ON p.id=b.product_id WHERE "+condition+" ORDER BY b.id DESC",(r,n)->new Transfer(r.getLong("id"),r.getLong("product_id"),r.getString("name"),r.getInt("quantity"),r.getInt("completed_quantity"),r.getObject("actor_id",Long.class),r.getString("actor_email"),r.getString("status"),r.getTimestamp("created_at").toInstant()),args);
    }
    public java.util.List<Transfer> active() {
        return actor.isManager()?transfers("b.status='STARTED'"):transfers("b.status='STARTED' AND b.actor_id=?",actor.requireId());
    }
    @Transactional public Transfer start(long id) {
        var p=products.findByIdForUpdate(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found"));
        batches.requireNoPull(id); int amount=response(p).pullQuantity();
        if(amount==0 || p.getQuantity()>alertAt(p)) throw new ResponseStatusException(HttpStatus.CONFLICT,"This product no longer needs a priority pull");
        long transfer=jdbc.queryForObject("INSERT INTO backroom_pulls(product_id,quantity,actor_id,actor_email,status) VALUES (?,?,?,?,'STARTED') RETURNING id",Long.class,id,amount,actor.requireId(),actor.email());
        audit.record("PULL_STARTED","PRODUCT",id,"Reserved "+amount+" backroom units; floor quantities unchanged"); return transfers("b.id=?",transfer).getFirst();
    }
    @Transactional public Transfer finish(long id,Integer placed,boolean cancel) {
        var initial=transfers("b.id=?",id); if(initial.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Pull not found");
        var p=products.findByIdForUpdate(initial.getFirst().productId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found"));
        jdbc.queryForList("SELECT id FROM backroom_pulls WHERE id=? FOR UPDATE",id); var pull=transfers("b.id=?",id).getFirst();
        if(!actor.isManager() && !java.util.Objects.equals(pull.actorId(),actor.id())) throw new org.springframework.security.access.AccessDeniedException("This pull belongs to another employee");
        if(!pull.status().equals("STARTED")) {
            if(pull.status().equals(cancel?"CANCELLED":"COMPLETED")) return pull;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"This pull was already "+pull.status().toLowerCase(java.util.Locale.ROOT));
        }
        int amount=cancel?0:(placed==null?pull.quantity():placed);
        if(!cancel && (amount<1 || amount>pull.quantity() || (long)p.getQuantity()+amount>p.getFloorCapacity())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Placed quantity must be positive, fit the floor, and not exceed the reserved quantity");
        if(!cancel) batches.transfer(p,amount);
        jdbc.update("UPDATE backroom_pulls SET status=?,completed_quantity=?,finished_at=CURRENT_TIMESTAMP WHERE id=?",cancel?"CANCELLED":"COMPLETED",amount,id);
        audit.record(cancel?"PULL_CANCELLED":"PULL_COMPLETED","PRODUCT",p.getId(),"Placed "+amount+" units; unused reservation released");
        return transfers("b.id=?",id).getFirst();
    }
}
