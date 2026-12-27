package com.bookworm.catalog.application.service;

import com.bookworm.api.model.AuthorRequest;
import com.bookworm.api.model.AuthorResponse;
import com.bookworm.api.model.PageOfAuthorResponse;
import com.bookworm.catalog.domain.model.Author;
import com.bookworm.catalog.domain.repository.AuthorRepository;
import com.bookworm.catalog.domain.service.Slugs;
import com.bookworm.catalog.infrastructure.persistence.CatalogStats;
import com.bookworm.catalog.web.mapper.AuthorMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.EngagementPorts.AuthorFollowQueryPort;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authors (AU1 to AU6). Writes are for CATALOG_MANAGER; the web layer enforces the role.
 * Deleting an author who is linked to a book is refused. Follower data comes from the engagement module.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AuthorService {

    private final AuthorRepository authors;
    private final AuthorMapper mapper;
    private final CatalogStats stats;
    private final AuthorFollowQueryPort follows;

    @Transactional(readOnly = true)
    public PageOfAuthorResponse list(String q, Pageable pageable, CallerPrincipal caller) {
        Page<Author> page = authors.findAll(Specs.<Author>containsIgnoreCase("displayName", q), pageable);
        return new PageOfAuthorResponse(page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), responses(page.getContent(), memberOf(caller)));
    }

    @Transactional(readOnly = true)
    public AuthorResponse get(UUID id, CallerPrincipal caller) {
        return responses(List.of(require(id)), memberOf(caller)).get(0);
    }

    public AuthorResponse create(AuthorRequest request, CallerPrincipal caller) {
        Author a = mapper.toEntity(request);
        String slug = a.getSlug() != null ? a.getSlug() : Slugs.of(a.getDisplayName());
        if (request.slug() != null && authors.existsBySlug(slug)) {
            throw new DomainException(ErrorCode.AUTHOR_SLUG_ALREADY_EXISTS);
        }
        a.setSlug(Slugs.unique(slug, authors::existsBySlug));
        authors.saveAndFlush(a);
        log.info("Author {} created by {}", a.getId(), caller.logId());
        return responses(List.of(a), null).get(0);
    }

    public AuthorResponse update(UUID id, AuthorRequest request, Long expectedVersion, CallerPrincipal caller) {
        Author a = require(id);
        Versions.check(a, expectedVersion);
        String slug = request.slug() != null && !request.slug().isBlank() ? request.slug().trim()
                : Slugs.of(request.displayName().trim());
        boolean clash = authors.findBySlug(slug).filter(o -> !o.getId().equals(id)).isPresent();
        if (clash && request.slug() != null) {
            throw new DomainException(ErrorCode.AUTHOR_SLUG_ALREADY_EXISTS);
        }
        if (clash) {
            slug = Slugs.unique(slug, s -> authors.findBySlug(s).filter(o -> !o.getId().equals(id)).isPresent());
        }
        mapper.update(request, a);
        a.setSlug(slug);
        authors.saveAndFlush(a);
        log.info("Author {} updated by {}", id, caller.logId());
        return responses(List.of(a), null).get(0);
    }

    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Author a = require(id);
        Versions.check(a, expectedVersion);
        if (stats.authorHasBooks(id)) {
            log.warn("Delete of author {} refused: still linked to books", id);
            throw new DomainException(ErrorCode.AUTHOR_HAS_BOOKS);
        }
        authors.delete(a);
        log.info("Author {} deleted by {}", id, caller.logId());
    }

    /** Responses for the authors that exist, in no particular order. */
    @Transactional(readOnly = true)
    public List<AuthorResponse> byIds(Collection<UUID> ids, UUID memberId) {
        return responses(authors.findAllById(ids), memberId);
    }

    /** Throws 404 when the author does not exist. Used by other services that need the author to be present. */
    @Transactional(readOnly = true)
    public Author require(UUID id) {
        return authors.findById(id).orElseThrow(() -> DomainException.notFound("Author"));
    }

    // ------------------------------------------------------------------

    private List<AuthorResponse> responses(Collection<Author> list, UUID memberId) {
        List<UUID> ids = list.stream().map(Author::getId).toList();
        Map<UUID, Long> bookCounts = stats.publishedBooksByAuthor(ids);
        Map<UUID, Integer> followers = follows.followerCounts(ids);
        Set<UUID> mine = memberId == null ? Set.of() : follows.followedBy(memberId, ids);
        return list.stream().map(a -> {
            AuthorResponse b = mapper.toAuthorResponse(a);
            return new AuthorResponse(b.id(), b.displayName(), b.slug(), b.biography(), b.photoUrl(),
                    bookCounts.getOrDefault(a.getId(), 0L).intValue(), followers.getOrDefault(a.getId(), 0),
                    mine.contains(a.getId()), b.version(), b.createdAt(), b.updatedAt());
        }).toList();
    }

    private static UUID memberOf(CallerPrincipal caller) {
        return caller != null && caller.isMember() ? caller.memberId() : null;
    }
}
