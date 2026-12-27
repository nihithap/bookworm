package com.bookworm.engagement.application.service;

import com.bookworm.api.model.AuthorResponse;
import com.bookworm.api.model.FollowedAuthorResponse;
import com.bookworm.api.model.PageOfFollowedAuthorResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.engagement.domain.model.AuthorFollow;
import com.bookworm.engagement.domain.repository.AuthorFollowRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Following authors (AU7 to AU9). A member follows at most {@value #MAX_FOLLOWS} authors. Following and unfollowing
 * are idempotent.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AuthorFollowService {

    public static final int MAX_FOLLOWS = 500;
    private static final int LATEST_BOOKS = 3;

    private final AuthorFollowRepository follows;
    private final CatalogQueryPort catalog;
    private final StorePolicyPort storePolicy;

    public void follow(UUID authorId, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        if (catalog.authors(List.of(authorId), null).isEmpty()) {
            throw DomainException.notFound("Author");
        }
        if (follows.existsByMemberIdAndAuthorId(memberId, authorId)) {
            return;
        }
        if (follows.count(Specs.<AuthorFollow>eq("memberId", memberId)) >= MAX_FOLLOWS) {
            throw new DomainException(ErrorCode.AUTHOR_FOLLOW_LIMIT_REACHED);
        }
        AuthorFollow f = new AuthorFollow();
        f.setMemberId(memberId);
        f.setAuthorId(authorId);
        follows.saveAndFlush(f);
        log.info("Member {} follows author {}", memberId, authorId);
    }

    public void unfollow(UUID authorId, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        follows.findByMemberIdAndAuthorId(memberId, authorId).ifPresent(f -> {
            follows.delete(f);
            log.info("Member {} unfollowed author {}", memberId, authorId);
        });
    }

    /** Newest follow first, each with the author's latest books. */
    @Transactional(readOnly = true)
    public PageOfFollowedAuthorResponse list(Pageable pageable, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        Pageable p = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<AuthorFollow> page = follows.findAll(Specs.<AuthorFollow>eq("memberId", memberId), p);
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        Map<UUID, AuthorResponse> authors = catalog.authors(page.getContent().stream().map(AuthorFollow::getAuthorId).toList(), memberId);
        List<FollowedAuthorResponse> content = page.getContent().stream()
                .filter(f -> authors.containsKey(f.getAuthorId())) // the author may have been deleted since
                .map(f -> new FollowedAuthorResponse(authors.get(f.getAuthorId()), f.getCreatedAt(),
                        catalog.latestBooksOfAuthor(f.getAuthorId(), LATEST_BOOKS, currency, memberId)))
                .toList();
        return new PageOfFollowedAuthorResponse(page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), content);
    }
}
