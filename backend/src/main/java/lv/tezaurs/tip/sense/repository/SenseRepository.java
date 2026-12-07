package lv.tezaurs.tip.sense.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.sense.entity.Sense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SenseRepository extends JpaRepository<Sense, UUID> {
    Optional<Sense> findByIdAndReviewId(UUID id, UUID reviewId);
    List<Sense> findAllByReviewIdOrderByCreatedAtAscIdAsc(UUID reviewId);

    @Modifying
    @Query("DELETE FROM Sense sense WHERE sense.reviewId = :reviewId")
    void deleteForReview(UUID reviewId);
}
