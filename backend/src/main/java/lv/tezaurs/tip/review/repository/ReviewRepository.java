package lv.tezaurs.tip.review.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<Review, UUID> {
    Optional<Review> findByPublicId(String publicId);

    long countByStatusNotIn(List<ReviewStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Review> findLockedById(UUID id);

    @Query("""
            SELECT review FROM Review review
            WHERE (:excludedReviewId IS NULL OR review.id <> :excludedReviewId)
              AND review.status NOT IN :excludedStatuses
              AND LOWER(review.reviewedTerm) LIKE CONCAT('%', LOWER(:query), '%')
            ORDER BY CASE
                WHEN LOWER(review.reviewedTerm) = LOWER(:query) THEN 0
                WHEN LOWER(review.reviewedTerm) LIKE CONCAT(LOWER(:query), '%') THEN 1
                ELSE 2
            END, review.reviewedTerm, review.id
            """)
    List<Review> findDuplicateCandidates(
            @Param("excludedReviewId") UUID excludedReviewId,
            @Param("excludedStatuses") List<ReviewStatus> excludedStatuses,
            @Param("query") String query, Pageable pageable);

    String QUEUE_FILTERS = """
            WHERE (:status IS NULL OR review.status = :status)
              AND review.type IN :types
              AND (:assignee IS NULL OR review.lastStatusChangedBy = :assignee)
              AND (:query = ''
                   OR LOWER(review.reviewedTerm) LIKE CONCAT('%', LOWER(:query), '%')
                   OR EXISTS (
                       SELECT link.sourceSuggestionId
                       FROM ReviewSuggestion link
                       WHERE link.review = review
                         AND (LOWER(link.sourceSuggestion.lemma) LIKE CONCAT('%', LOWER(:query), '%')
                              OR LOWER(link.sourceSuggestion.gloss) LIKE CONCAT('%', LOWER(:query), '%'))
                   ))
            """;

    @Query("SELECT review FROM Review review " + QUEUE_FILTERS)
    Page<Review> findForReviewQueue(
            @Param("status") ReviewStatus status,
            @Param("types") List<ReviewType> types,
            @Param("assignee") String assignee,
            @Param("query") String query,
            Pageable pageable);

    @Query(value = """
            SELECT review FROM Review review
            LEFT JOIN (
                SELECT LOWER(CAST(FUNCTION('normalize', TRIM(peer.reviewedTerm)) AS String)) AS lemma,
                       COUNT(peer) AS groupSize
                FROM Review peer
                WHERE peer.status NOT IN (:excludedStatuses)
                GROUP BY LOWER(CAST(FUNCTION('normalize', TRIM(peer.reviewedTerm)) AS String))
            ) lemmaGroup ON lemmaGroup.lemma = LOWER(CAST(FUNCTION('normalize', TRIM(review.reviewedTerm)) AS String))
            """ + QUEUE_FILTERS + """
            ORDER BY COALESCE(lemmaGroup.groupSize, 0) DESC,
                     LOWER(CAST(FUNCTION('normalize', TRIM(review.reviewedTerm)) AS String)), review.id
            """, countQuery = "SELECT COUNT(review) FROM Review review " + QUEUE_FILTERS)
    Page<Review> findQueueByLemmaGroupSize(
            @Param("status") ReviewStatus status,
            @Param("types") List<ReviewType> types,
            @Param("assignee") String assignee,
            @Param("query") String query,
            @Param("excludedStatuses") List<ReviewStatus> excludedStatuses,
            Pageable pageable);

    @Query("""
            SELECT DISTINCT review.lastStatusChangedBy
            FROM Review review
            WHERE review.lastStatusChangedBy IS NOT NULL
            ORDER BY review.lastStatusChangedBy
            """)
    List<String> findAssignees();
}
