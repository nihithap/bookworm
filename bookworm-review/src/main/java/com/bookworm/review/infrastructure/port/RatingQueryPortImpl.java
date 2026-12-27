package com.bookworm.review.infrastructure.port;

import com.bookworm.contracts.port.EngagementPorts.RatingQueryPort;
import com.bookworm.contracts.port.EngagementPorts.RatingView;
import com.bookworm.review.domain.model.ReviewStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Average, count and 1-to-5 histogram of the PUBLISHED reviews of each book. It reads the review table directly
 * and not the materialized view, so a decision of a moderator shows at once (the view needs a scheduled refresh).
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RatingQueryPortImpl implements RatingQueryPort {

    private final EntityManager em;

    @Override
    public Map<UUID, RatingView> ratings(Collection<UUID> bookIds) {
        Map<UUID, RatingView> result = new HashMap<>();
        if (bookIds == null || bookIds.isEmpty()) {
            return result;
        }
        em.createQuery("""
                select r.bookId, count(r), avg(r.rating),
                       sum(case when r.rating = 1 then 1 else 0 end), sum(case when r.rating = 2 then 1 else 0 end),
                       sum(case when r.rating = 3 then 1 else 0 end), sum(case when r.rating = 4 then 1 else 0 end),
                       sum(case when r.rating = 5 then 1 else 0 end)
                  from Review r
                 where r.status = :published and r.bookId in :ids
                 group by r.bookId""", Object[].class)
                .setParameter("published", ReviewStatus.PUBLISHED)
                .setParameter("ids", bookIds)
                .getResultList()
                .forEach(row -> {
                    int[] histogram = new int[5];
                    for (int i = 0; i < 5; i++) {
                        histogram[i] = ((Number) row[3 + i]).intValue();
                    }
                    result.put((UUID) row[0], new RatingView(
                            BigDecimal.valueOf(((Number) row[2]).doubleValue()).setScale(2, RoundingMode.HALF_UP),
                            ((Number) row[1]).intValue(), histogram));
                });
        return result;
    }
}
