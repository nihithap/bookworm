package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.Gateway;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code payment.gateway}. */
public interface GatewayRepository extends BaseRepository<Gateway> {

    /** Unique lookup, index {@code uq_gateway_code}. */
    Optional<Gateway> findByCode(String code);

    /** Unique lookup, index {@code uq_gateway_code}. */
    boolean existsByCode(String code);
}
