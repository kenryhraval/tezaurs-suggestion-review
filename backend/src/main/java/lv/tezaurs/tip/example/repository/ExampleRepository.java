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
import org.springframework.data.jpa.repository.Query;

public interface ExampleRepository extends JpaRepository<Example, UUID> {
    // Include unassigned examples and examples assigned to senses of the currently matched entry.
    // If no entry is matched yet, include senses that also have no matched entry.
    String EXAMPLES_FOR_CURRENT_ENTRY = """
            FROM Example example LEFT JOIN example.sense sense
            WHERE example.reviewId = :reviewId
              AND (sense IS NULL OR sense.targetEntryId = :matchedEntryId
                   OR (:matchedEntryId IS NULL AND sense.targetEntryId IS NULL))
            """;
    String QUERY_MATCH_CONDITION = """
              AND (:query = ''
                   OR LOCATE(LOWER(:query), LOWER(example.citation)) > 0
                   OR (example.source = lv.tezaurs.tip.example.entity.ExampleSource.CORPUS
                       AND LOCATE(LOWER(:query), LOWER(example.query)) > 0))
            """;
    String FILTERED_EXAMPLES_FOR_CURRENT_ENTRY = EXAMPLES_FOR_CURRENT_ENTRY + """
              AND (:source IS NULL OR example.source = :source)
              AND (:corpus IS NULL OR example.corpus = :corpus)
              AND (:senseId IS NULL OR sense.id = :senseId)
              AND (:unassigned = false OR sense IS NULL)
            """ + QUERY_MATCH_CONDITION;

    long countByReviewId(UUID reviewId);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + EXAMPLES_FOR_CURRENT_ENTRY + " ORDER BY example.createdAt, example.id")
    List<Example> findForReviewAndCurrentEntry(UUID reviewId, Integer matchedEntryId);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + FILTERED_EXAMPLES_FOR_CURRENT_ENTRY + " ORDER BY example.createdAt, example.id")
    List<Example> findFilteredForReviewAndCurrentEntry(UUID reviewId, Integer matchedEntryId, ExampleSource source,
            Corpus corpus, String query, UUID senseId, boolean unassigned);

    @EntityGraph(attributePaths = "sense")
    @Query("SELECT example " + FILTERED_EXAMPLES_FOR_CURRENT_ENTRY
            + " AND (:approvedOnly = false OR example.approved = true) ORDER BY example.createdAt, example.id")
    List<Example> findSavedExamplePageForCurrentEntry(UUID reviewId, Integer matchedEntryId, ExampleSource source,
            Corpus corpus, String query, UUID senseId, boolean unassigned, boolean approvedOnly, Pageable page);

    @Query("SELECT example.approved AS approved, COUNT(example) AS total "
            + FILTERED_EXAMPLES_FOR_CURRENT_ENTRY + " GROUP BY example.approved")
    List<ApprovalCount> countSavedExamplesByApprovalForCurrentEntry(UUID reviewId, Integer matchedEntryId,
            ExampleSource source, Corpus corpus, String query, UUID senseId, boolean unassigned);

    @Query("SELECT example " + EXAMPLES_FOR_CURRENT_ENTRY
            + " AND example.corpus = :corpus AND example.tokenNumber IN :tokenNumbers")
    List<Example> findSavedCorpusExamplesForCurrentEntry(UUID reviewId, Integer matchedEntryId, Corpus corpus,
            List<Long> tokenNumbers);

    interface ApprovalCount {
        boolean getApproved();
        long getTotal();
    }

    @Query("SELECT sense.id AS senseId, COUNT(example) AS total "
            + EXAMPLES_FOR_CURRENT_ENTRY + " GROUP BY sense.id")
    List<SenseCount> countSavedExamplesBySenseForCurrentEntry(UUID reviewId, Integer matchedEntryId);

    interface SenseCount {
        UUID getSenseId();
        long getTotal();
    }

    @Query("SELECT example.corpus AS corpus, COUNT(example) AS total " + EXAMPLES_FOR_CURRENT_ENTRY
            + QUERY_MATCH_CONDITION + " GROUP BY example.corpus ORDER BY example.corpus NULLS LAST")
    List<SourceCount> countSavedExamplesBySourceForCurrentEntry(UUID reviewId, Integer matchedEntryId, String query);

    interface SourceCount {
        Corpus getCorpus();
        long getTotal();
    }

    @Query("SELECT example.tokenNumber FROM Example example WHERE example.reviewId = :reviewId AND example.corpus = :corpus")
    List<Long> findSelectedTokenNumbersByReviewAndCorpus(UUID reviewId, Corpus corpus);

    Optional<Example> findByIdAndReviewId(UUID id, UUID reviewId);

    Optional<Example> findByReviewIdAndCorpusAndTokenNumber(UUID reviewId, Corpus corpus, Long tokenNumber);
}
