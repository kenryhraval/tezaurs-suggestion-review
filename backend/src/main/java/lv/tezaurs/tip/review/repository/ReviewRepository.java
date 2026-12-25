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
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<Review, UUID> {
    Optional<Review> findByPublicId(String publicId);

    long countByStatusNotIn(List<ReviewStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Review> findLockedById(UUID id);

    // Exact matches first, then terms starting with the query, then the rest.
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
    Slice<Review> findDuplicateCandidates(
            @Param("excludedReviewId") UUID excludedReviewId,
            @Param("excludedStatuses") List<ReviewStatus> excludedStatuses,
            @Param("query") String query, Pageable pageable);

    // The sort comes from the Pageable. The text search also looks in the lemma and gloss of the linked suggestions.
    @Query("""
            SELECT review FROM Review review
            WHERE (:status IS NULL OR review.status = :status)
              AND review.type IN :types
              AND (:assignee IS NULL OR review.assignee = :assignee)
              AND (:query = ''
                   OR LOWER(review.reviewedTerm) LIKE CONCAT('%', LOWER(:query), '%')
                   OR EXISTS (
                       SELECT link.sourceSuggestionId
                       FROM ReviewSuggestion link
                       WHERE link.review = review
                         AND (LOWER(link.sourceSuggestion.lemma) LIKE CONCAT('%', LOWER(:query), '%')
                              OR LOWER(link.sourceSuggestion.gloss) LIKE CONCAT('%', LOWER(:query), '%'))
                   ))
            """)
    Page<Review> findForReviewQueue(
            @Param("status") ReviewStatus status,
            @Param("types") List<ReviewType> types,
            @Param("assignee") String assignee,
            @Param("query") String query,
            Pageable pageable);

    // Words with the most reviews first (excluded statuses not counted), each word's reviews together, oldest first.
    @Query(value = """
            SELECT review FROM Review review
            LEFT JOIN (
                SELECT LOWER(TRIM(peer.reviewedTerm)) AS word,
                       COUNT(peer) AS groupSize
                FROM Review peer
                WHERE peer.status NOT IN (:excludedStatuses)
                GROUP BY LOWER(TRIM(peer.reviewedTerm))
            ) wordGroup ON wordGroup.word = LOWER(TRIM(review.reviewedTerm))
            WHERE (:status IS NULL OR review.status = :status)
              AND review.type IN :types
              AND (:assignee IS NULL OR review.assignee = :assignee)
              AND (:query = ''
                   OR LOWER(review.reviewedTerm) LIKE CONCAT('%', LOWER(:query), '%')
                   OR EXISTS (
                       SELECT link.sourceSuggestionId
                       FROM ReviewSuggestion link
                       WHERE link.review = review
                         AND (LOWER(link.sourceSuggestion.lemma) LIKE CONCAT('%', LOWER(:query), '%')
                              OR LOWER(link.sourceSuggestion.gloss) LIKE CONCAT('%', LOWER(:query), '%'))
                   ))
            ORDER BY COALESCE(wordGroup.groupSize, 0) DESC,
                     LOWER(TRIM(review.reviewedTerm)), review.createdAt, review.id
            """)
    Page<Review> findQueueByLemmaGroupSize(
            @Param("status") ReviewStatus status,
            @Param("types") List<ReviewType> types,
            @Param("assignee") String assignee,
            @Param("query") String query,
            @Param("excludedStatuses") List<ReviewStatus> excludedStatuses,
            Pageable pageable);

    @Query("""
            SELECT DISTINCT review.assignee
            FROM Review review
            WHERE review.assignee IS NOT NULL
            ORDER BY review.assignee
            """)
    List<String> findAssignees();
}
