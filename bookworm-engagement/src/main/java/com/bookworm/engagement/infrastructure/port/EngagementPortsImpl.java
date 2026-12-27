package com.bookworm.engagement.infrastructure.port;

import com.bookworm.common.persistence.Specs;
import com.bookworm.contracts.port.EngagementPorts.AuthorFollowQueryPort;
import com.bookworm.contracts.port.EngagementPorts.WishlistQueryPort;
import com.bookworm.engagement.domain.model.AuthorFollow;
import com.bookworm.engagement.domain.repository.AuthorFollowRepository;
import com.bookworm.engagement.domain.repository.WishlistRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read ports of the engagement module. Kept apart from the services on purpose: the catalog calls these ports while
 * the services call the catalog, and the split keeps the bean graph free of cycles.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EngagementPortsImpl implements WishlistQueryPort, AuthorFollowQueryPort {

    private final WishlistRepository wishlists;
    private final AuthorFollowRepository follows;

    @Override
    public Set<UUID> wishlistedBookIds(UUID memberId, Collection<UUID> bookIds) {
        return wishlists.findByMemberId(memberId)
                .map(w -> w.getItems().stream().map(i -> i.getBookId()).filter(bookIds::contains).collect(Collectors.toSet()))
                .orElseGet(HashSet::new);
    }

    @Override
    public Map<UUID, Integer> followerCounts(Collection<UUID> authorIds) {
        Map<UUID, Integer> out = new HashMap<>();
        if (authorIds.isEmpty()) {
            return out;
        }
        follows.findAll(Specs.<AuthorFollow>in("authorId", authorIds))
                .forEach(f -> out.merge(f.getAuthorId(), 1, Integer::sum));
        return out;
    }

    @Override
    public Set<UUID> followedBy(UUID memberId, Collection<UUID> authorIds) {
        if (authorIds.isEmpty()) {
            return Set.of();
        }
        return follows.findAll(Specs.<AuthorFollow>eq("memberId", memberId).and(Specs.in("authorId", authorIds))).stream()
                .map(AuthorFollow::getAuthorId).collect(Collectors.toSet());
    }
}
