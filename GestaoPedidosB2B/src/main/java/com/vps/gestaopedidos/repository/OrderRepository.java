package com.vps.gestaopedidos.repository;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.domain.model.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id = :id")
    Optional<Order> findByIdWithItems(@Param("id") UUID id);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items WHERE o.status = :status")
    List<Order> findByStatusWithItems(@Param("status") OrderStatus status);

    @Query("""
            SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items
            WHERE o.createdAt >= :startDate AND o.createdAt <= :endDate
            ORDER BY o.createdAt DESC
            """)
    List<Order> findByCreatedAtBetweenWithItems(
            @Param("startDate") Instant startDate,
            @Param("endDate") Instant endDate);
}
