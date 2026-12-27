package com.bookworm.payment.domain.repository;

import com.bookworm.payment.domain.model.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Search port for payments. Kept apart from the Spring Data repository: it is implemented in {@code infrastructure.persistence}
 * and injected next to the repository.
 */
public interface PaymentSearchRepository {

    /** Payments matching all given filters; ordering comes from {@code pageable}. */
    Page<Payment> search(PaymentSearchCriteria criteria, Pageable pageable);
}
