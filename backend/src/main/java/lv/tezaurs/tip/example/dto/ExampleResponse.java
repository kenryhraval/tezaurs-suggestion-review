package lv.tezaurs.tip.example.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;
import lv.tezaurs.tip.common.util.CorpusTextFormatter;
import lv.tezaurs.tip.common.util.ExampleSourceFormatter;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;

@Builder
public record ExampleResponse(
        UUID id,
        UUID senseId,
        boolean approved,
        ExampleSource source,
        Corpus corpus,
        String corpusLabel,
        Long tokenNumber,
        String query,
        String citation,
        String url,
        String reference,
        String note,
        String createdBy,
        Instant createdAt,
        String sourceLabel,
        String sourceUrl,
        String corpusExampleUrl,
        Integer matchStart,
        Integer matchEnd,
        String modelNoiseCode,
        String modelNoiseReason) {

    public static ExampleResponse from(Example example) {
        Corpus corpus = example.getCorpus();
        var formattedSource = ExampleSourceFormatter.format(corpus, example.getReference(), example.getUrl());
        UUID senseId = example.getSense() == null ? null : example.getSense().getId();
        String citation = example.getCitation();

        if (example.getSource() == ExampleSource.CORPUS) {
            citation = CorpusTextFormatter.format(citation).trim();
        }

        return ExampleResponse.builder()
                .id(example.getId())
                .senseId(senseId)
                .approved(example.isApproved())
                .source(example.getSource())
                .corpus(corpus)
                .corpusLabel(corpus == null ? null : corpus.label)
                .tokenNumber(example.getTokenNumber())
                .query(example.getQuery())
                .citation(citation)
                .url(example.getUrl())
                .reference(example.getReference())
                .note(example.getNote())
                .createdBy(example.getCreatedBy())
                .createdAt(example.getCreatedAt())
                .sourceLabel(formattedSource.label())
                .sourceUrl(formattedSource.url())
                .corpusExampleUrl(corpus == null || example.getTokenNumber() == null
                        ? null : corpus.exampleUrl(example.getTokenNumber()))
                .matchStart(example.getMatchStart())
                .matchEnd(example.getMatchEnd())
                .modelNoiseCode(example.getModelNoiseCode())
                .modelNoiseReason(example.getModelNoiseReason())
                .build();
    }
}
