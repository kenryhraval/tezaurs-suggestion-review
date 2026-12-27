package lv.tezaurs.tip.suggestion.repository;

import java.util.List;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IncubatorSuggestionRepository extends JpaRepository<IncubatorSuggestion, Integer> {
    @Query("""
            SELECT suggestion FROM IncubatorSuggestion suggestion
            WHERE NOT EXISTS (
                SELECT 1 FROM ReviewSuggestion link WHERE link.sourceSuggestion = suggestion
            )
            ORDER BY suggestion.id
            """)
    List<IncubatorSuggestion> findUnlinked();
}
