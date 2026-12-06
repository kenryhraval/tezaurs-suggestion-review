package lv.tezaurs.tip.review.repository;

import java.util.UUID;
import lv.tezaurs.tip.review.entity.ReviewHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewHistoryRepository extends JpaRepository<ReviewHistory, Long> {
    Slice<ReviewHistory> findByReviewIdOrderByIdDesc(UUID reviewId, Pageable page);

    Slice<ReviewHistory> findByReviewIdAndIdLessThanOrderByIdDesc(UUID reviewId, long before, Pageable page);
}
