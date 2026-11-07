package com.retailos.backend;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<TaskEntity, Long>, JpaSpecificationExecutor<TaskEntity>{

    List<TaskEntity> findAllByOrderByIdAsc();
    List<TaskEntity> findByStatusOrderByIdAsc(TaskStatus status);
    List<TaskEntity> findByDueDateBeforeAndStatusNotOrderByDueDateAscIdAsc(LocalDate before, TaskStatus status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TaskEntity t where t.id = :id")
    Optional<TaskEntity> findByIdForUpdate(@Param("id") long id);
}
