package lv.tezaurs.tip.example.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.sense.entity.Sense;

@Entity
@Table(name = "examples", schema = "review")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Example {
    @Id
    private UUID id;
    @Column(name = "review_id", nullable = false, updatable = false)
    private UUID reviewId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sense_id")
    @Setter
    private Sense sense;

    @Column(nullable = false)
    @Setter
    private boolean approved;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ExampleSource source;
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private Corpus corpus;
    @Column(name = "token_number")
    private Long tokenNumber;
    @Column(name = "search_query", nullable = false)
    private String query;
    @Column(nullable = false, columnDefinition = "text")
    private String citation;
    @Column(name = "match_start")
    private Integer matchStart;
    @Column(name = "match_end")
    private Integer matchEnd;
    @Column(name = "model_noise_code", columnDefinition = "text")
    private String modelNoiseCode;
    @Column(name = "model_noise_reason", columnDefinition = "text")
    private String modelNoiseReason;
    @Column(columnDefinition = "text")
    private String url;
    @Column(columnDefinition = "text")
    private String reference;
    @Column(columnDefinition = "text")
    private String note;
    @Column(name = "created_by")
    private String createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public void setModelNoise(String code, String reason) {
        modelNoiseCode = code;
        modelNoiseReason = reason;
    }
}
