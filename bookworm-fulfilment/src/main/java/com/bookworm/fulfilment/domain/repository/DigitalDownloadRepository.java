package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.fulfilment.domain.model.DigitalDownload;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code fulfilment.digital_download}. */
public interface DigitalDownloadRepository extends AppendOnlyRepository<DigitalDownload> {

    /** Index {@code ix_digital_download_entitlement}. */
    Page<DigitalDownload> findByDigitalEntitlementId(UUID digitalEntitlementId, Pageable pageable);
}
