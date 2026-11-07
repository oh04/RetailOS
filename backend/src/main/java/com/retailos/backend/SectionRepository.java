package com.retailos.backend;
public interface SectionRepository extends org.springframework.data.jpa.repository.JpaRepository<SectionEntity,Long> {
    java.util.List<SectionEntity> findAllByOrderByNameAsc();
    java.util.Optional<SectionEntity> findByNameIgnoreCase(String name);
}
