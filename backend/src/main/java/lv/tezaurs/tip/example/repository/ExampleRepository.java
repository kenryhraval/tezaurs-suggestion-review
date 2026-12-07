package lv.tezaurs.tip.example.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ExampleRepository extends JpaRepository<Example, UUID> {
    String SEARCH_FILTER = """
            AND (
                :query = ''
                OR LOCATE(LOWER(:query), LOWER(example.citation)) > 0
                OR (
                    example.source = CORPUS
                    AND LOCATE(LOWER(:query), LOWER(example.query)) > 0
                )
            )
            """;

    String SAVED_EXAMPLE_FILTERS = """
            FROM Example example
            WHERE example.reviewId = :reviewId
              AND (:source IS NULL OR example.source = :source)
              AND (:corpus IS NULL OR example.corpus = :corpus)
              AND (:senseId IS NULL OR example.sense.id = :senseId)
              AND (:unassigned = false OR example.sense IS NULL)
            """ + SEARCH_FILTER;

    long countByReviewId(UUID reviewId);

    @EntityGraph(attributePaths = "sense")
    @Query("""
            SELECT example
            FROM Example example
            WHERE example.reviewId = :reviewId
            ORDER BY example.createdAt, example.id
            """)
    List<Example> findForReview(UUID reviewId);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example\n" + SAVED_EXAMPLE_FILTERS + """
            AND (:approvedOnly = false OR example.approved = true)
            ORDER BY example.createdAt, example.id
            """)
    List<Example> findSavedExamplePage(UUID reviewId, ExampleSource source,
            Corpus corpus, String query, UUID senseId, boolean unassigned, boolean approvedOnly, Pageable page);

    @Query("""
            SELECT example.approved AS approved, COUNT(example) AS total
            """ + SAVED_EXAMPLE_FILTERS + """
            GROUP BY example.approved
            """)
    List<ApprovalCount> countSavedExamplesByApproval(UUID reviewId,
            ExampleSource source, Corpus corpus, String query, UUID senseId, boolean unassigned);

    @Query("""
            SELECT example
            FROM Example example
            WHERE example.reviewId = :reviewId
              AND example.corpus = :corpus
              AND example.tokenNumber IN :tokenNumbers
            """)
    List<Example> findSavedCorpusExamples(UUID reviewId, Corpus corpus, List<Long> tokenNumbers);

    interface ApprovalCount {
        boolean getApproved();
        long getTotal();
    }

    @Query("""
            SELECT sense.id AS senseId, COUNT(example) AS total,
                   COUNT(CASE WHEN example.approved = true THEN 1 ELSE NULL END) AS approved
            FROM Example example
            LEFT JOIN example.sense sense
            WHERE example.reviewId = :reviewId
            GROUP BY sense.id
            """)
    List<SenseCount> countSavedExamplesBySense(UUID reviewId);

    interface SenseCount {
        UUID getSenseId();
        long getTotal();
        long getApproved();
    }

    @Query("""
            SELECT example.corpus AS corpus, COUNT(example) AS total
            FROM Example example
            WHERE example.reviewId = :reviewId
            """ + SEARCH_FILTER + """
            GROUP BY example.corpus
            ORDER BY example.corpus NULLS LAST
            """)
    List<SourceCount> countSavedExamplesBySource(UUID reviewId, String query);

    interface SourceCount {
        Corpus getCorpus();
        long getTotal();
    }

    @Query("""
            SELECT example.tokenNumber
            FROM Example example
            WHERE example.reviewId = :reviewId
              AND example.corpus = :corpus
            """)
    List<Long> findSelectedTokenNumbersByReviewAndCorpus(UUID reviewId, Corpus corpus);

    Optional<Example> findByIdAndReviewId(UUID id, UUID reviewId);

    Optional<Example> findByReviewIdAndCorpusAndTokenNumber(UUID reviewId, Corpus corpus, Long tokenNumber);

    @Modifying
    @Query("""
            DELETE FROM Example example
            WHERE example.reviewId = :reviewId
              AND example.approved = false
              AND example.source = :source
              AND (:corpus IS NULL OR example.corpus = :corpus)
            """)
    void deleteUnapprovedBySource(UUID reviewId, ExampleSource source, Corpus corpus);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Example example
            SET example.reviewId = :targetReviewId, example.approved = false
            WHERE example.sense.id = :senseId
            """)
    void moveSenseExamplesToReview(UUID senseId, UUID targetReviewId);

    @Modifying
    @Query("DELETE FROM Example example WHERE example.reviewId = :reviewId")
    void deleteForReview(UUID reviewId);
}
