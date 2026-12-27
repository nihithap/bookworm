package com.bookworm.contracts.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Small read ports of the engagement and review modules. */
public final class EngagementPorts {

    private EngagementPorts() {
    }

    public interface WishlistQueryPort {

        /** The subset of {@code bookIds} that are on the member's wishlist. */
        Set<UUID> wishlistedBookIds(UUID memberId, Collection<UUID> bookIds);
    }
    public interface AuthorFollowQueryPort {

        Map<UUID, Integer> followerCounts(Collection<UUID> authorIds);

        /** The subset of {@code authorIds} that the member follows. */
        Set<UUID> followedBy(UUID memberId, Collection<UUID> authorIds);
    }



    public record RatingView(BigDecimal average, int count, int[] histogram) {
    }

    public interface RatingQueryPort {

        /** Rating of each book that has at least one published review. Books without reviews are absent. */
        Map<UUID, RatingView> ratings(Collection<UUID> bookIds);
    }
}
