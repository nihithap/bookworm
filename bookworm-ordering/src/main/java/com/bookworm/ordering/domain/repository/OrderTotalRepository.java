package com.bookworm.ordering.domain.repository;

import com.bookworm.ordering.domain.model.OrderTotal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read-only access to the view {@code ordering.v_order_total}. */
public interface OrderTotalRepository extends Repository<OrderTotal, UUID> {

    Optional<OrderTotal> findById(UUID id);

    List<OrderTotal> findAllById(Iterable<UUID> ids);

    Page<OrderTotal> findAll(Pageable pageable);
}
