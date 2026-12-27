package com.bookworm.payment.infrastructure.persistence;

import com.bookworm.common.persistence.SpecificationSearchSupport;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.repository.PaymentSearchCriteria;
import com.bookworm.payment.domain.repository.PaymentSearchRepository;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter for the search port: runs the criteria as a JPA {@code Specification}. */
@Component
@Transactional(readOnly = true)
class PaymentSearchRepositoryImpl extends SpecificationSearchSupport<Payment> implements PaymentSearchRepository {

    PaymentSearchRepositoryImpl(EntityManager entityManager) {
        super(Payment.class, entityManager);
    }

    @Override
    public Page<Payment> search(PaymentSearchCriteria criteria, Pageable pageable) {
        return findAll(PaymentSpecifications.matching(criteria), pageable);
    }
}
