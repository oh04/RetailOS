package com.retailos.backend;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUserEntity, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<AppUserEntity> {
    Optional<AppUserEntity> findByEmail(String email);
}
