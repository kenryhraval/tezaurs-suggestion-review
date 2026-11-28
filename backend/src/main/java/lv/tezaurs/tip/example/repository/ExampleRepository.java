package lv.tezaurs.tip.example.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;

public interface ExampleRepository extends JpaRepository<Example, UUID> {
    String REVIEW_EXAMPLES = """
            FROM Example example LEFT JOIN example.sense sense
            WHERE example.reviewId = :reviewId
              AND (sense IS NULL OR sense.targetEntryId = :entryId
                   OR (:entryId IS NULL AND sense.targetEntryId IS NULL))
            """;
    String MATCHES_QUERY = """
              AND (:query = ''
                   OR LOCATE(LOWER(:query), LOWER(example.citation)) > 0
                   OR (example.source = lv.tezaurs.tip.example.entity.ExampleSource.CORPUS
                       AND LOCATE(LOWER(:query), LOWER(example.query)) > 0))
            """;
    String FILTERED_EXAMPLES = REVIEW_EXAMPLES + """
              AND (:source IS NULL OR example.source = :source)
              AND (:corpus IS NULL OR example.corpus = :corpus)
              AND (:senseId IS NULL OR sense.id = :senseId)
              AND (:unassigned = false OR sense IS NULL)
            """ + MATCHES_QUERY;

    long countByReviewId(UUID reviewId);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + REVIEW_EXAMPLES + " ORDER BY example.createdAt, example.id")
    List<Example> findForReview(UUID reviewId, Integer entryId);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + FILTERED_EXAMPLES + " ORDER BY example.createdAt, example.id")
    List<Example> findFilteredForReview(UUID reviewId, Integer entryId, ExampleSource source, Corpus corpus, String query,
            UUID senseId, boolean unassigned);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + FILTERED_EXAMPLES
            + " AND (:approvedOnly = false OR example.approved = true) ORDER BY example.createdAt, example.id")
    List<Example> findSavedExamplePage(UUID reviewId, Integer entryId, ExampleSource source, Corpus corpus, String query,
            UUID senseId, boolean unassigned, boolean approvedOnly, Pageable page);

    @Query("SELECT example.approved AS approved, COUNT(example) AS total " + FILTERED_EXAMPLES + " GROUP BY example.approved")
    List<ApprovalCount> countSavedExamplesByApproval(UUID reviewId, Integer entryId, ExampleSource source, Corpus corpus,
            String query, UUID senseId, boolean unassigned);

    @Query("SELECT example " + REVIEW_EXAMPLES + " AND example.corpus = :corpus AND example.tokenNumber IN :tokenNumbers")
    List<Example> findSavedCorpusExamples(UUID reviewId, Integer entryId, Corpus corpus, List<Long> tokenNumbers);

    interface ApprovalCount {
        boolean getApproved();
        long getTotal();
    }

    @Query("SELECT sense.id AS senseId, COUNT(example) AS total " + REVIEW_EXAMPLES + " GROUP BY sense.id")
    List<SenseCount> countSavedExamplesBySense(UUID reviewId, Integer entryId);

    interface SenseCount {
        UUID getSenseId();
        long getTotal();
    }

    @Query("SELECT example.corpus AS corpus, COUNT(example) AS total " + REVIEW_EXAMPLES
            + MATCHES_QUERY + " GROUP BY example.corpus ORDER BY example.corpus NULLS LAST")
    List<SourceCount> countSavedExamplesBySource(UUID reviewId, Integer entryId, String query);

    interface SourceCount {
        Corpus getCorpus();
        long getTotal();
    }

    @Query("SELECT example.tokenNumber FROM Example example WHERE example.reviewId = :reviewId AND example.corpus = :corpus")
    List<Long> findSelectedTokenNumbers(UUID reviewId, Corpus corpus);
    Optional<Example> findByIdAndReviewId(UUID id, UUID reviewId);
    Optional<Example> findByReviewIdAndCorpusAndTokenNumber(UUID reviewId, Corpus corpus, Long tokenNumber);
}
