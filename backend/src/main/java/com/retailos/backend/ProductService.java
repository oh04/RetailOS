package com.retailos.backend;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import jakarta.transaction.Transactional;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

@Service
public class ProductService{

    private final ProductRepository repository;
    private final StockAdjustmentRepository adjustmentRepository;
    private final CurrentActor actor;
    private final AuditService audit;
    private final InventoryBatches batches;

    private Product toProduct(ProductEntity entity) {
        return new Product(entity.getId(), entity.getName(), entity.getQuantity(), entity.getCategory(), entity.getExpirationDate(), entity.getFloorCapacity(), entity.getBackroomQuantity(), entity.getAlertPercent(), entity.getPrice());
    }

    public ProductService(ProductRepository repository, StockAdjustmentRepository adjustmentRepository, CurrentActor actor, AuditService audit, InventoryBatches batches) {
        this.repository = repository;
        this.adjustmentRepository = adjustmentRepository;
        this.actor = actor;
        this.audit = audit; this.batches=batches;
    }

    public List<Product> getProducts() {
        return repository.findAllByOrderByIdAsc().stream().map(this::toProduct).toList();
    }

    public Optional<Product> findProductById(long id) {
        return repository.findById(id).map(this::toProduct);
    }
    
    public List<Product> findLowStockProducts(int threshold){
        return repository.findByQuantityLessThanEqualOrderByIdAsc(threshold).stream().map(this::toProduct).toList();
    }

    public List<Product> searchProducts(String query){
        return repository.findByNameContainingIgnoreCaseOrderByIdAsc(query.strip()).stream().map(this::toProduct).toList();
    }

    @Transactional
    public Product addProduct(String name, int quantity, String category, LocalDate expirationDate){
        ProductEntity entity = new ProductEntity(name.strip(), quantity);
        if(category != null){
            entity.setCategory(category.strip());
        }
        entity.setExpirationDate(expirationDate);
        ProductEntity savedEntity = repository.save(entity);
        batches.reconcile(savedEntity);
        audit.record("PRODUCT_CREATED", "PRODUCT", savedEntity.getId(), "Product created: " + savedEntity.getName());
        return toProduct(savedEntity);
    }

    public List<StockAdjustment> getStockHistory(long productId, int limit, int page){
        Pageable pageable = PageRequest.of(page, limit);
        return adjustmentRepository.findByProductIdOrderByIdDesc(productId, pageable).stream().map(this::toStockAdjustment).toList();
    }

    private StockAdjustment toStockAdjustment(StockAdjustmentEntity entity){
        return new StockAdjustment(entity.getId(), entity.getProductId(), entity.getChange(), entity.getResultingQuantity(), entity.getCreatedAt(), entity.getActorId(), entity.getActorEmail());
    }

    public InventorySummary getInventorySummary(int threshold){
        return repository.summarize(threshold);
    }

    public List<Product> findProductsByCategory(String category){
        List<ProductEntity> entity = repository.findByCategoryIgnoreCaseOrderByIdAsc(category.strip());
        ArrayList<Product> list = new ArrayList<>();
        for(ProductEntity p : entity){
            list.add(toProduct(p));
        }
        return list;
    }

    public List<Product> findExpiringProducts(LocalDate through){
        List<ProductEntity> entity = repository.findByExpirationDateLessThanEqualOrderByExpirationDateAscIdAsc(through);
        ArrayList<Product> list = new ArrayList<>();
        for(ProductEntity p : entity){
            list.add(toProduct(p));
        }
        return list;
    }

    @Transactional
    public Optional<Product> updateProduct(long id, String name, int quantity, String category, LocalDate expirationDate){
        Optional<ProductEntity> optionalEntity = repository.findByIdForUpdate(id);
        if(optionalEntity.isEmpty()){
            return Optional.empty();
        }
        ProductEntity entity = optionalEntity.get();
        batches.requireNoPull(id);
        int diff = quantity - entity.getQuantity();
        if(diff != 0){
            adjustmentRepository.save(new StockAdjustmentEntity(id, diff, quantity, actor.id(), actor.email()));
        }
        entity.setName(name.strip());
        entity.setQuantity(quantity);
        if(category != null){
            entity.setCategory(category.strip());
        }
        entity.setExpirationDate(expirationDate);
        ProductEntity updatedEntity = repository.save(entity);
        batches.reconcile(updatedEntity);
        audit.record("PRODUCT_UPDATED", "PRODUCT", id, "Product details updated; quantity change " + diff);
        return Optional.of(toProduct(updatedEntity));
    }

    @Transactional
    public boolean deleteProduct(long id){
        Optional<ProductEntity> entity = repository.findByIdForUpdate(id);
        if (entity.isEmpty()) {
            return false;
        }
        batches.requireNoPull(id);
        repository.delete(entity.get());
        audit.record("PRODUCT_DELETED", "PRODUCT", id, "Product deleted: " + entity.get().getName());
        return true;
    }

    @Transactional
    public Optional<Product> adjustStock(long id, int change){
        Optional<ProductEntity> optionalEntity = repository.findByIdForUpdate(id);
        if(optionalEntity.isEmpty()){
            return Optional.empty();
        }
        ProductEntity entity = optionalEntity.get();
        batches.requireNoPull(id);
        long newQuantity = (long) entity.getQuantity() + change;
        if(newQuantity < 0 || newQuantity > Integer.MAX_VALUE){
            throw new IllegalArgumentException("Stock adjustment is out of range");
        }
        if (entity.getFloorCapacity()>0 && newQuantity>entity.getFloorCapacity())
            throw new IllegalArgumentException("Floor capacity exceeded. Receive extra stock into the backroom instead.");
        entity.setQuantity((int) newQuantity);
        if(change<0)entity.markSold();
        ProductEntity updatedEntity = repository.save(entity);
        batches.reconcile(updatedEntity);
        adjustmentRepository.save(new StockAdjustmentEntity(id, change, updatedEntity.getQuantity(), actor.id(), actor.email()));
        audit.record("STOCK_ADJUSTED", "PRODUCT", id, "Change " + change + "; resulting quantity " + updatedEntity.getQuantity());
        return Optional.of(toProduct(updatedEntity));
    }

    private Specification<ProductEntity> matching(String queryText, String category) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (queryText != null) {
                String escaped = queryText.strip().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                predicates.add(cb.like(cb.lower(root.get("name")), "%" + escaped + "%", '\\'));
            }
            if (category != null) predicates.add(cb.equal(cb.lower(root.get("category")), category.strip().toLowerCase(Locale.ROOT)));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
    public List<Product> searchProducts(String query, String category) {
        return repository.findAll(matching(query, category), Sort.by("id")).stream().map(this::toProduct).toList();
    }
    public PageResponse<Product> page(String query, String category, int page, int size) {
        Paging.validate(page, size);
        return PageResponse.from(repository.findAll(matching(query, category),
                PageRequest.of(page, size, Sort.by("id"))).map(this::toProduct));
    }

    @Transactional
    public Product create(CreateProductRequest request) {
        Product created = addProduct(request.name(), request.quantity(), request.category(), request.expirationDate());
        configure(created.id(), request.floorCapacity(), request.backroomQuantity(), request.alertPercent(), request.price());
        return findProductById(created.id()).orElseThrow();
    }
    @Transactional
    public Optional<Product> update(long id, UpdateProductRequest request) {
        var updated = updateProduct(id, request.name(), request.quantity(), request.category(), request.expirationDate());
        if (updated.isEmpty()) return Optional.empty();
        configure(id, request.floorCapacity(), request.backroomQuantity(), request.alertPercent(), request.price());
        return findProductById(id);
    }
    private void configure(long id, Integer capacity, Integer backroom, Integer percent, java.math.BigDecimal price) {
        var entity = repository.findByIdForUpdate(id).orElseThrow();
        if (capacity != null) entity.setFloorCapacity(capacity);
        if (backroom != null) entity.setBackroomQuantity(backroom);
        if (percent != null) entity.setAlertPercent(percent);
        if (price != null) entity.setPrice(price);
        if (entity.getFloorCapacity() > 0 && entity.getQuantity() > entity.getFloorCapacity())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Floor quantity cannot exceed floor capacity");
        batches.reconcile(entity);
    }

    public PageResponse<Product> page(String query, String section, int page, int size, boolean lowStock) {
        Paging.validate(page,size);
        Specification<ProductEntity> filter=matching(query,section);
        if(lowStock) filter=filter.and((root,q,cb) -> cb.and(cb.greaterThan(root.get("floorCapacity"),0),
            cb.le(root.get("quantity"),cb.function("ceil",Double.class,cb.quot(cb.prod(root.get("floorCapacity").as(Double.class),root.get("alertPercent").as(Double.class)),100.0)))));
        return PageResponse.from(repository.findAll(filter,PageRequest.of(page,size,Sort.by("id"))).map(this::toProduct));
    }
}