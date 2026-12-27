package com.bookworm.catalog.application.service;

import com.bookworm.api.model.PageOfPublisherResponse;
import com.bookworm.api.model.PublisherRequest;
import com.bookworm.api.model.PublisherResponse;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.repository.PublisherRepository;
import com.bookworm.catalog.domain.service.Slugs;
import com.bookworm.catalog.infrastructure.persistence.CatalogStats;
import com.bookworm.catalog.web.mapper.PublisherMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Publishers (PB1 to PB6). Names and slugs are unique among active publishers; a publisher with books cannot be deleted. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PublisherService {

    private final PublisherRepository publishers;
    private final PublisherMapper mapper;
    private final CatalogStats stats;

    @Transactional(readOnly = true)
    public PageOfPublisherResponse list(String q, Pageable pageable) {
        Page<Publisher> page = publishers.findAll(Specs.<Publisher>containsIgnoreCase("name", q), pageable);
        return new PageOfPublisherResponse(page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), responses(page.getContent()));
    }

    @Transactional(readOnly = true)
    public PublisherResponse get(UUID id) {
        return responses(List.of(require(id))).get(0);
    }

    public PublisherResponse create(PublisherRequest request, CallerPrincipal caller) {
        Publisher p = mapper.toEntity(request);
        requireNameFree(p.getName(), null);
        String slug = p.getSlug() != null ? p.getSlug() : Slugs.of(p.getName());
        if (request.slug() != null && publishers.existsBySlug(slug)) {
            throw new DomainException(ErrorCode.PUBLISHER_SLUG_ALREADY_EXISTS);
        }
        p.setSlug(Slugs.unique(slug, publishers::existsBySlug));
        publishers.saveAndFlush(p);
        log.info("Publisher {} created by {}", p.getId(), caller.logId());
        return responses(List.of(p)).get(0);
    }

    public PublisherResponse update(UUID id, PublisherRequest request, Long expectedVersion, CallerPrincipal caller) {
        Publisher p = require(id);
        Versions.check(p, expectedVersion);
        String name = request.name().trim();
        requireNameFree(name, id);
        String slug = request.slug() != null && !request.slug().isBlank() ? request.slug().trim() : Slugs.of(name);
        boolean clash = publishers.findBySlug(slug).filter(o -> !o.getId().equals(id)).isPresent();
        if (clash && request.slug() != null) {
            throw new DomainException(ErrorCode.PUBLISHER_SLUG_ALREADY_EXISTS);
        }
        if (clash) {
            slug = Slugs.unique(slug, s -> publishers.findBySlug(s).filter(o -> !o.getId().equals(id)).isPresent());
        }
        mapper.update(request, p);
        p.setSlug(slug);
        publishers.saveAndFlush(p);
        log.info("Publisher {} updated by {}", id, caller.logId());
        return responses(List.of(p)).get(0);
    }

    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Publisher p = require(id);
        Versions.check(p, expectedVersion);
        if (stats.publisherHasBooks(id)) {
            log.warn("Delete of publisher {} refused: still has books", id);
            throw new DomainException(ErrorCode.PUBLISHER_HAS_BOOKS);
        }
        publishers.delete(p);
        log.info("Publisher {} deleted by {}", id, caller.logId());
    }

    @Transactional(readOnly = true)
    public Publisher require(UUID id) {
        return publishers.findById(id).orElseThrow(() -> DomainException.notFound("Publisher"));
    }

    // ------------------------------------------------------------------

    private void requireNameFree(String name, UUID selfId) {
        Specification<Publisher> sameName = (root, q, cb) -> cb.equal(cb.lower(root.get("name")), name.toLowerCase());
        Specification<Publisher> spec = selfId == null ? sameName
                : sameName.and((root, q, cb) -> cb.notEqual(root.get("id"), selfId));
        if (publishers.exists(spec)) {
            throw new DomainException(ErrorCode.PUBLISHER_NAME_ALREADY_EXISTS);
        }
    }

    private List<PublisherResponse> responses(Collection<Publisher> list) {
        Map<UUID, Long> counts = stats.publishedBooksByPublisher(list.stream().map(Publisher::getId).toList());
        return list.stream().map(p -> {
            PublisherResponse b = mapper.toPublisherResponse(p);
            return new PublisherResponse(b.id(), b.name(), b.slug(), b.websiteUrl(), b.contactEmail(), b.description(),
                    counts.getOrDefault(p.getId(), 0L).intValue(), b.version(), b.createdAt(), b.updatedAt());
        }).toList();
    }
}
