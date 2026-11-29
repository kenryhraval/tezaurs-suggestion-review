package lv.tezaurs.tip.corpus.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.CorpusUnavailableException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.util.CorpusTextFormatter;
import lv.tezaurs.tip.common.util.ExampleSourceFormatter;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.corpus.dto.CorpusMatchCount;
import lv.tezaurs.tip.corpus.dto.CorpusSearchResponse;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.dto.SelectCorpusExamplesRequest;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.example.service.ExampleService;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class CorpusService {
    private static final int PAGE_SIZE = 25;
    private static final int BULK_PAGE_SIZE = 1000;
    private static final int CONCURRENT_CORPUS_LOOKUPS = 12;
    private static final String CASE_INSENSITIVE_PREFIX = "(?i)";
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    private final ReviewRepository reviewRepository;
    private final ExampleService exampleService;

    public void selectAndSaveCorpusExamples(UUID reviewId, SelectCorpusExamplesRequest request, String authorization) {
        requireEditableReview(reviewId);

        long remainingSlots = exampleService.countRemainingExampleSlots(reviewId);
        Set<Long> selectedTokenNumbers = exampleService.findSelectedTokenNumbersByReviewAndCorpus(reviewId, request.corpus());

        List<SaveExampleRequest> examplesToSave;
        if (request.count() == null) {
            examplesToSave = fetchAllUnselectedExamples(request, selectedTokenNumbers, remainingSlots);
        } else {
            examplesToSave = fetchRandomUnselectedExamples(request, selectedTokenNumbers, remainingSlots);
        }

        exampleService.saveExamples(reviewId, examplesToSave, authorization);
    }

    private void requireEditableReview(UUID reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + reviewId + "” netika atrasts."));

        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            throw new ConflictException("Izmaiņas iespējamas tikai stāvoklī “Apstrādē”.");
        }
    }

    private List<SaveExampleRequest> fetchAllUnselectedExamples(SelectCorpusExamplesRequest request,
            Set<Long> selectedTokenNumbers, long remainingSlots) {

        CorpusSearchResponse firstPage = fetchBulkResultsPage(request, 1);

        long totalCorpusExamplesCount = firstPage.total();
        long totalSelectedTokenCount = selectedTokenNumbers.size();
        // This assumes every saved example matches the current query, so it can only rule out selections that definitely won't fit.
        long totalNewExamplesCount = Math.max(0, totalCorpusExamplesCount - totalSelectedTokenCount);
        requireEnoughExampleSlots(totalNewExamplesCount, remainingSlots);

        List<SaveExampleRequest> examplesToSave = new ArrayList<>();
        long totalPages = Math.ceilDiv(firstPage.total(), firstPage.pageSize());

        for (int pageNumber = 1; pageNumber <= totalPages; pageNumber++) {
            CorpusSearchResponse corpusPage = pageNumber == 1 ? firstPage : fetchBulkResultsPage(request, pageNumber);

            for (var corpusExample : corpusPage.examples()) {
                if (selectedTokenNumbers.add(corpusExample.tokenNumber())) {
                    examplesToSave.add(toSaveExampleRequest(corpusPage, corpusExample));
                }
            }

            // After skipping saved occurrences, this is the actual number of new examples found so far.
            requireEnoughExampleSlots(examplesToSave.size(), remainingSlots);
        }

        return examplesToSave;
    }

    private void requireEnoughExampleSlots(long exampleCount, long remainingSlots) {
        if (exampleCount > remainingSlots) {
            throw new ConflictException("Perēklim var pievienot vēl " + remainingSlots + " piemērus.");
        }
    }

    private List<SaveExampleRequest> fetchRandomUnselectedExamples(SelectCorpusExamplesRequest request,
            Set<Long> selectedTokenNumbers, long remainingSlots) {

        requireEnoughExampleSlots(request.count(), remainingSlots);

        int randomSampleSize = request.count() + selectedTokenNumbers.size();

        CorpusSearchResponse firstPage = fetchRandomSamplePage(request, randomSampleSize, 1);
        long sampleSizeToFetch = Math.min(randomSampleSize, firstPage.total());
        long totalPages = Math.ceilDiv(sampleSizeToFetch, firstPage.pageSize());

        List<SaveExampleRequest> availableExamples = new ArrayList<>();

        for (int pageNumber = 1; pageNumber <= totalPages; pageNumber++) {
            CorpusSearchResponse samplePage = pageNumber == 1 ? firstPage
                    : fetchRandomSamplePage(request, randomSampleSize, pageNumber);

            for (var example : samplePage.examples()) {
                if (selectedTokenNumbers.add(example.tokenNumber())) {
                    availableExamples.add(toSaveExampleRequest(samplePage, example));
                }
            }
        }

        Collections.shuffle(availableExamples);

        return availableExamples.stream().limit(request.count()).toList();
    }

    CorpusSearchResponse fetchRandomSamplePage(SelectCorpusExamplesRequest request, int randomSampleSize, int pageNumber) {
        return fetchRandomSamplePage(request.query(), request.corpus(), pageNumber, request.exactOnly(),
                request.corpus().apiUrl, randomSampleSize);
    }

    CorpusSearchResponse fetchBulkResultsPage(SelectCorpusExamplesRequest request, int pageNumber) {
        return requestConcordancePage(request.query(), request.corpus(), pageNumber, request.exactOnly(),
                request.corpus().apiUrl, BULK_PAGE_SIZE, null);
    }

    private SaveExampleRequest toSaveExampleRequest(CorpusSearchResponse corpusPage, CorpusSearchResponse.Example corpusExample) {
        return new SaveExampleRequest(ExampleSource.CORPUS, corpusPage.corpus(), corpusExample.tokenNumber(),
                corpusPage.query(), corpusExample.citation(), corpusPage.url(), corpusExample.reference(), null,
                corpusExample.left().stripLeading().length(),
                corpusExample.left().stripLeading().length() + corpusExample.match().length());
    }

    public CorpusSearchResponse searchExamples(UUID reviewId, String query, Corpus corpus, int page, boolean exactOnly) {
        CorpusSearchResponse response = searchExamples(query, corpus, page, exactOnly, corpus.apiUrl);
        Map<Long, CorpusSearchResponse.Saved> saved = exampleService.findSavedCorpusExamplesForCurrentEntry(reviewId, corpus,
                response.examples().stream().map(CorpusSearchResponse.Example::tokenNumber).toList());
        List<CorpusSearchResponse.Example> examples = response.examples().stream()
                .map(example -> example.withSaved(saved.get(example.tokenNumber()))).toList();
        return new CorpusSearchResponse(response.corpus(), response.label(), response.query(), response.page(),
                response.pageSize(), response.total(), response.url(), examples);
    }

    CorpusSearchResponse searchExamples(String query, Corpus corpus, int page, boolean exactOnly, String corpusApiUrl) {
        return requestConcordancePage(query, corpus, page, exactOnly, corpusApiUrl, PAGE_SIZE, null);
    }

    public long countMatches(String query, Corpus corpus, boolean exactOnly) {
        return countMatches(query, corpus, exactOnly, corpus.apiUrl);
    }

    public List<CorpusMatchCount> countMatchesInAllCorpora(String query, boolean exactOnly) {
        List<Callable<CorpusMatchCount>> requests = new ArrayList<>();
        for (Corpus corpus : Corpus.values()) {
            requests.add(() -> {
                try {
                    return new CorpusMatchCount(corpus, corpus.label, countMatches(query, corpus, exactOnly), null);
                } catch (CorpusUnavailableException exception) {
                    return new CorpusMatchCount(corpus, corpus.label, null, exception.getMessage());
                }
            });
        }

        try (var executor = Executors.newFixedThreadPool(CONCURRENT_CORPUS_LOOKUPS)) {
            var responses = executor.invokeAll(requests, 90, TimeUnit.SECONDS);
            List<CorpusMatchCount> counts = new ArrayList<>();
            for (int index = 0; index < responses.size(); index++) {
                var response = responses.get(index);
                Corpus corpus = Corpus.values()[index];
                if (response.isCancelled()) {
                    counts.add(new CorpusMatchCount(corpus, corpus.label, null, "Korpusa meklēšanai atvēlētais laiks ir beidzies."));
                } else {
                    counts.add(response.get());
                }
            }
            return counts;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CorpusUnavailableException(exception);
        } catch (ExecutionException exception) {
            throw new CorpusUnavailableException(exception.getCause());
        }
    }

    long countMatches(String query, Corpus corpus, boolean exactOnly, String corpusApiUrl) {
        // NoSketch returns the total even when we ask for a single result. A page size of zero returns all matches.
        return requestConcordancePage(query, corpus, 1, exactOnly, corpusApiUrl, 1, null).total();
    }

    CorpusSearchResponse fetchRandomSamplePage(String query, Corpus corpus, int page, boolean exactOnly,
            String corpusApiUrl, int randomSampleSize) {
        int pageSize = Math.min(randomSampleSize, BULK_PAGE_SIZE);
        return requestConcordancePage(query, corpus, page, exactOnly, corpusApiUrl, pageSize, randomSampleSize);
    }

    private CorpusSearchResponse requestConcordancePage(String query, Corpus corpus, int page, boolean exactOnly,
            String corpusApiUrl, int pageSize, Integer randomSampleSize) {
        String term = query.trim();
        URI requestUrl = buildConcordanceUrl(term, corpus, page, exactOnly, corpusApiUrl, pageSize, randomSampleSize);
        HttpRequest request = HttpRequest.newBuilder(requestUrl)
                .timeout(Duration.ofSeconds(12)).GET().build();

        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException("Corpus returned HTTP " + response.statusCode());
            }

            return parseConcordancePage(response.body(), requestUrl, corpus, term, page, pageSize);

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CorpusUnavailableException(exception);
        } catch (IOException | IllegalArgumentException | JacksonException exception) {
            throw new CorpusUnavailableException(exception);
        }
    }

    private URI buildConcordanceUrl(String term, Corpus corpus, int page, boolean exactOnly,
            String corpusApiUrl, int pageSize, Integer randomSampleSize) {
        UriComponentsBuilder requestUrlBuilder = UriComponentsBuilder.fromUriString(corpusApiUrl + "/view")
                .queryParam("corpname", corpus.corpusId)
                .queryParam("q", buildCorpusQuery(term, corpus, exactOnly))
                .queryParam("format", "json")
                .queryParam("viewmode", "sen") // Ask for sentence context.
                .queryParam("refs", corpus.references)
                .queryParam("pagesize", pageSize)
                .queryParam("fromp", page);
        if (randomSampleSize != null) {
            // NoSketch uses a second q parameter, r<N>, to sample N matches before pagination.
            requestUrlBuilder.queryParam("q", "r" + randomSampleSize);
        }

        return requestUrlBuilder.build().encode().toUri();
    }

    private CorpusSearchResponse parseConcordancePage(String body, URI requestUrl, Corpus corpus, String term,
            int page, int pageSize) throws IOException {
        JsonNode data = json.readTree(body);
        // NoSketch can report a search error in the JSON even when HTTP returned 200.
        String error = data.path("error").asString("");
        // Lines holds this page. concsize counts all results after any sampling.
        JsonNode lines = data.path("Lines");
        JsonNode total = data.path("concsize");
        if (!error.isBlank() || !lines.isArray() || !total.isIntegralNumber()) {
            throw new IOException("Corpus returned an error or an incomplete response");
        }

        List<CorpusSearchResponse.Example> examples = new ArrayList<>();
        for (JsonNode line : lines) {
            examples.add(parseCorpusExample(corpus, line));
        }

        // Without format=json, this URL opens the results in the corpus browser.
        String sourceUrl = UriComponentsBuilder.fromUri(requestUrl)
                .replaceQueryParam("format").build(true).toUriString();
        return new CorpusSearchResponse(corpus, corpus.label, term, page, pageSize,
                total.asLong(), sourceUrl, examples);
    }

    private CorpusSearchResponse.Example parseCorpusExample(Corpus corpus, JsonNode line) throws IOException {
        // The starting token position identifies this occurrence within the corpus.
        JsonNode position = line.path("toknum");
        if (!position.isIntegralNumber() || position.asLong() < 0) {
            throw new IOException("Corpus returned an example without a valid token number");
        }

        String leftContext = readCorpusText(line.path("Left"));
        String matchedText = readCorpusText(line.path("Kwic")); // Keyword in context.
        String rightContext = readCorpusText(line.path("Right"));
        List<String> references = new ArrayList<>();
        for (JsonNode reference : line.path("Refs")) {
            String value = reference.asString("");
            if (!value.isBlank()) references.add(value);
        }
        String reference = String.join("; ", references);
        var source = ExampleSourceFormatter.format(corpus, reference, null);
        String citation = (leftContext + matchedText + rightContext).trim();
        return new CorpusSearchResponse.Example(position.asLong(), leftContext, matchedText, rightContext,
                citation, reference, source.label(), source.url(), null);
    }

    private static String readCorpusText(JsonNode segments) {
        StringBuilder combinedText = new StringBuilder();
        // NoSketch mixes word text with token annotations and structural tags such as <p>.
        for (JsonNode segment : segments) {
            boolean isAnnotation = segment.path("class").asString("").equals("attr");
            boolean isStructure = segment.path("class").asString("").equals("strc");
            if (isAnnotation || isStructure) {
                continue;
            }
            String segmentText = segment.path("str").asString("");
            combinedText.append(segmentText);
        }

        return CorpusTextFormatter.format(combinedText.toString());
    }

    private static String buildCorpusQuery(String term, Corpus corpus, boolean exactOnly) {
        String[] words = term.toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder corpusQuery = new StringBuilder("q");

        // The corpus API expects q[attribute="value"|other="value"], with one bracket pair per word.
        for (String word : words) {
            String escapedWord = escapeQueryLiteral(word);
            List<String> attributeMatches = new ArrayList<>();

            for (String attribute : corpus.searchAttributes) {
                boolean isWrittenForm = attribute.equals("lc") || attribute.equals("word");
                if (exactOnly && !isWrittenForm) {
                    continue;
                }
                String searchValue = escapedWord;
                if (attribute.equals("word")) {
                    // Unlike lc and lemma_lc, the word attribute preserves letter case.
                    searchValue = CASE_INSENSITIVE_PREFIX + escapedWord;
                }
                String attributeMatch = attribute + "=\"" + searchValue + "\"";
                attributeMatches.add(attributeMatch);
            }

            String matchAnyAttribute = String.join("|", attributeMatches);
            corpusQuery.append('[').append(matchAnyAttribute).append(']');
        }

        return corpusQuery.toString();
    }

    private static String escapeQueryLiteral(String word) {
        // NoSketch treats attribute values as regular expressions. Search input should match literally.
        StringBuilder escaped = new StringBuilder();
        for (char character : word.toCharArray()) {
            if ("\\.^$|?*+()[]{}\"".indexOf(character) >= 0) escaped.append('\\');
            escaped.append(character);
        }

        return escaped.toString();
    }
}
