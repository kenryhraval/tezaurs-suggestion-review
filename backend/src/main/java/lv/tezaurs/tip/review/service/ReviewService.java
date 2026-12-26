package lv.tezaurs.tip.review.service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.dto.MeaningDecisionRequest;
import lv.tezaurs.tip.review.dto.ReviewListItemResponse;
import lv.tezaurs.tip.review.dto.ReviewPageResponse;
import lv.tezaurs.tip.review.dto.ReviewResponse;
import lv.tezaurs.tip.review.dto.ReviewSort;
import lv.tezaurs.tip.review.dto.DuplicateReviewCandidateResponse;
import lv.tezaurs.tip.review.dto.UpdateReviewTitleRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTypeRequest;
import lv.tezaurs.tip.review.dto.UsageDecisionRequest;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.entity.ReviewWorkflowState;
import lv.tezaurs.tip.review.entity.UsageDecision;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.repository.ReviewSuggestionRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.web.SliceResponse;
import lv.tezaurs.tip.entry.service.EntryService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.service.SenseService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewService {
    private static final String PUBLIC_ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int PUBLIC_ID_LENGTH = 6;
    private static final int DUPLICATE_PAGE_SIZE = 10;

    private final ReviewRepository reviewRepository;
    private final ReviewHistoryService reviewHistoryService;
    private final ReviewSuggestionRepository reviewSuggestionRepository;
    private final TezaursService tezaursService;
    private final EntryService entryService;
    private final SenseService senseService;
    private final ExampleService exampleService;
    private final SecureRandom random = new SecureRandom();
    private final ReviewAccessService reviewAccessService;

    // ---- Import and queue ----

    @Transactional(propagation = Propagation.MANDATORY)
    public void createFromSuggestion(String submittedTerm, ReviewStatus initialStatus, IncubatorSuggestion suggestion) {
        Review review = createReview(submittedTerm, initialStatus);
        reviewSuggestionRepository.save(new ReviewSuggestion(suggestion, review));
    }

    private Review createReview(String submittedTerm, ReviewStatus initialStatus) {
        String publicId = generatePublicId();

        return reviewRepository.save(new Review(submittedTerm, initialStatus, publicId));
    }

    private String generatePublicId() {
        StringBuilder code = new StringBuilder(PUBLIC_ID_LENGTH);
        for (int character = 0; character < PUBLIC_ID_LENGTH; character++) {
            code.append(PUBLIC_ID_ALPHABET.charAt(random.nextInt(PUBLIC_ID_ALPHABET.length())));
        }

        return code.toString();
    }

    public long countProcessedReviews() {
        return reviewRepository.countByStatusNotIn(List.of(ReviewStatus.NEW, ReviewStatus.GARBAGE));
    }

    @Transactional(readOnly = true)
    public ReviewPageResponse list(
            ReviewStatus status, List<ReviewType> types, String assignee, String query, int page, int size, ReviewSort sort) {
        String searchQuery = query == null ? "" : query.trim();
        List<ReviewType> includedTypes = types == null || types.isEmpty()
                ? List.of(ReviewType.values()) : types;

        if (sort == ReviewSort.LEMMA_GROUP_SIZE) {
            return ReviewPageResponse.from(reviewRepository.findQueueByLemmaGroupSize(
                    status, includedTypes, assignee, searchQuery, List.of(ReviewStatus.GARBAGE, ReviewStatus.COMPLETED),
                    PageRequest.of(page, size)).map(ReviewListItemResponse::from));
        }

        Sort reviewSort = Sort.by(sort == ReviewSort.OLDEST ? Sort.Direction.ASC : Sort.Direction.DESC, "createdAt")
                .and(Sort.by("id"));

        return ReviewPageResponse.from(reviewRepository.findForReviewQueue(
                status, includedTypes, assignee, searchQuery, PageRequest.of(page, size, reviewSort))
                .map(ReviewListItemResponse::from));
    }

    @Transactional(readOnly = true)
    public List<String> listAssignees() {
        return reviewRepository.findAssignees();
    }

    @Transactional(readOnly = true)
    public ReviewResponse findByPublicId(String publicId, String username) {
        Review review = reviewRepository.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + publicId + "” netika atrasts."));

        return toResponse(review, username);
    }

    @Transactional(readOnly = true)
    public SliceResponse<DuplicateReviewCandidateResponse> findDuplicateCandidates(
            String query, UUID excludedReviewId, int page) {
        if (query == null || query.isBlank()) {
            return SliceResponse.empty();
        }

        return SliceResponse.from(reviewRepository.findDuplicateCandidates(
                        excludedReviewId, List.of(ReviewStatus.COMPLETED), query.trim(),
                        PageRequest.of(page, DUPLICATE_PAGE_SIZE))
                .map(review -> DuplicateReviewCandidateResponse.from(
                        review, isMergeSource(review.getStatus()))));
    }

    // ---- Status, lock and title ----

    // Status changes. The status entered brings its entry and exit behaviour (enterStatus).

    @Transactional
    public ReviewResponse markReady(UUID reviewId, String username) {
        Review review = startStatusChange(reviewId, username, ReviewAction.MARK_READY);
        return finishStatusChange(review, ReviewStatus.READY_FOR_REVIEW, username);
    }

    @Transactional
    public ReviewResponse discard(UUID reviewId, String username) {
        Review review = startStatusChange(reviewId, username, ReviewAction.DISCARD);
        return finishStatusChange(review, ReviewStatus.GARBAGE, username);
    }

    @Transactional
    public ReviewResponse take(UUID reviewId, String username) {
        Review review = startStatusChange(reviewId, username, ReviewAction.TAKE);
        return finishStatusChange(review, ReviewStatus.IN_PROGRESS, username);
    }

    @Transactional
    public ReviewResponse release(UUID reviewId, String username) {
        Review review = startStatusChange(reviewId, username, ReviewAction.RELEASE);
        return finishStatusChange(review, statusAfterRelease(review), username);
    }

    @Transactional
    public ReviewResponse completeReview(UUID reviewId, ReviewStatus status, String completionNote, String username) {
        if (status != ReviewStatus.COMPLETED && status != ReviewStatus.NEEDS_EXPERT) {
            throw transitionNotAllowed();
        }
        Review review = startStatusChange(reviewId, username, ReviewAction.COMPLETE);
        if (status == ReviewStatus.COMPLETED) {
            validateCompletion(review);
        }
        review.setCompletionNote(trimToNull(completionNote));
        return finishStatusChange(review, status, username);
    }

    private Review startStatusChange(UUID reviewId, String username, ReviewAction action) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, action);
        return review;
    }

    private ReviewResponse finishStatusChange(Review review, ReviewStatus status, String username) {
        ReviewWorkflowState previous = ReviewWorkflowState.from(review);
        enterStatus(review, status, username);
        reviewHistoryService.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse changeLock(UUID reviewId, boolean locked, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.CHANGE_LOCK);

        review.setEditingLocked(locked);

        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse updateTitle(UUID reviewId, UpdateReviewTitleRequest request, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.RENAME);

        String previousTitle = review.getReviewedTerm();
        review.setReviewedTerm(request.reviewedTerm().trim());
        reviewHistoryService.recordTitleChange(review, previousTitle, username);

        return toResponse(review, username);
    }

    // Entry and exit behaviour of the statuses, whichever action leads there.
    private void enterStatus(Review review, ReviewStatus status, String username) {
        if (status == ReviewStatus.GARBAGE) {
            deleteReviewWork(review);
            review.setType(ReviewType.UNKNOWN);
            review.setMatchedEntryId(null);
            review.setMeaningAlreadyExists(null);
            resetUsageCheck(review, null);
        }

        review.setStatus(status);
        if (status == ReviewStatus.IN_PROGRESS) {
            if (review.getStage() == null) {
                review.setStage(ReviewStage.CHECKING_TEZAURS);
            }
            review.setAssignee(username);
        } else {
            review.setAssignee(null);
            review.setEditingLocked(false);
        }
    }

    private void validateCompletion(Review review) {
        if (review.getType() == ReviewType.ENTRY) {
            if (!entryService.isReady(review.getId())) {
                throw new ConflictException("Saglabājiet šķirkļa melnrakstu ar vienu galveno leksēmu.");
            }
        }

        if (!senseService.hasApprovedDraft(review.getId())) {
            throw new ConflictException("Pievienojiet melnrakstam vismaz vienu jaunu nozīmi.");
        }
    }

    private void deleteReviewWork(Review review) {
        exampleService.deleteExamplesForReview(review.getId());
        senseService.deleteSensesForReview(review.getId());
        entryService.deleteDraftForReview(review.getId());
        review.setCompletionNote(null);
    }

    // ---- Merging and splitting ----

    @Transactional
    public ReviewResponse mergeIntoReview(UUID targetReviewId, List<UUID> sourceReviewIds, String username) {
        if (sourceReviewIds.contains(targetReviewId)) {
            throw new ConflictException("Perēkli nevar apvienot ar sevi.");
        }

        // Sources must have status NEW, READY_FOR_REVIEW or GARBAGE; reviews outside IN_PROGRESS are never edit-locked.
        Review targetReview = reviewAccessService.getAndLockReview(targetReviewId);
        reviewAccessService.require(targetReview, username, ReviewAction.MERGE);
        List<Review> sources = sourceReviewIds.stream().distinct().sorted()
                .map(reviewAccessService::getAndLockReview).toList();
        if (sources.stream().anyMatch(source -> !isMergeSource(source.getStatus()))) {
            throw new ConflictException("Var pievienot tikai perēkļus stāvoklī “Jauns”, “Skatāms” vai “Atkritums”.");
        }

        for (Review source : sources) {
            moveSuggestions(source, targetReview, username);
        }
        return toResponse(targetReview, username);
    }

    private void moveSuggestions(Review sourceReview, Review targetReview, String username) {
        for (ReviewSuggestion link : List.copyOf(sourceReview.getSuggestions())) {
            link.reassignTo(targetReview);
            reviewHistoryService.recordMerge(targetReview, link.getSourceSuggestion(), username);
        }

        // Persist the moved links before deleting the source review with ON DELETE CASCADE.
        reviewSuggestionRepository.flush();
        reviewRepository.delete(sourceReview);
    }

    @Transactional
    public ReviewResponse moveSuggestionToNewReview(UUID reviewId, Integer suggestionId, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.DETACH_SUGGESTION);

        ReviewSuggestion link = review.getSuggestions().stream()
                .filter(item -> item.getSourceSuggestion().getId().equals(suggestionId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Ieteikums nepieder šim perēklim."));

        if (review.getSuggestions().size() == 1) {
            throw new ConflictException("Perēkļa vienīgo ieteikumu nevar atdalīt.");
        }

        Review newReview = createReview(link.getSourceSuggestion().getLemma(), ReviewStatus.NEW);
        link.reassignTo(newReview);
        reviewHistoryService.recordDetach(review, newReview, link.getSourceSuggestion(), username);

        return toResponse(review, username);
    }

    // Homonyms: moves a new sense and its examples to a new review with the same term.
    @Transactional
    public List<SenseResponse> moveSenseToNewReview(UUID reviewId, UUID senseId, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.EDIT_DRAFT);

        Review newReview = createReview(review.getReviewedTerm(), ReviewStatus.READY_FOR_REVIEW);
        newReview.setType(review.getType());
        newReview.setMatchedEntryId(review.getMatchedEntryId());
        newReview.setMeaningAlreadyExists(review.getMeaningAlreadyExists());
        newReview.setStage(ReviewStage.CHECKING_USAGE);

        String gloss = senseService.moveToReview(reviewId, senseId, newReview.getId());
        reviewHistoryService.recordSenseDetach(review, newReview, gloss, username);

        return senseService.findAllForReview(reviewId);
    }

    // ---- Dictionary and usage decisions ----

    @Transactional
    public ReviewResponse changeType(UUID reviewId, UpdateReviewTypeRequest request, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.DECIDE_DICTIONARY);

        ReviewWorkflowState previous = ReviewWorkflowState.from(review);

        validateTypeChange(request);
        boolean selectionChanged = review.getType() != request.type()
                || !Objects.equals(review.getMatchedEntryId(), request.matchedEntryId());

        if (selectionChanged && review.getType() != ReviewType.UNKNOWN) {
            deleteReviewWork(review);
        }

        if (selectionChanged) {
            review.setType(request.type());
            review.setMatchedEntryId(request.matchedEntryId());
            review.setMeaningAlreadyExists(null);
            resetUsageCheck(review, request.type() == ReviewType.ENTRY
                    ? ReviewStage.CHECKING_USAGE : ReviewStage.CHECKING_TEZAURS);
        }

        reviewHistoryService.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse recordTezaursMeaningCheck(UUID reviewId, MeaningDecisionRequest request, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.DECIDE_DICTIONARY);

        if (review.getType() != ReviewType.SENSE || !Objects.equals(review.getMatchedEntryId(), request.matchedEntryId())) {
            throw new ConflictException("Šķirkļa izvēle ir mainījusies. Atkārtojiet pārbaudi vārdnīcā.");
        }
        validateMatchingEntry(review.getType(), review.getMatchedEntryId());

        ReviewWorkflowState previous = ReviewWorkflowState.from(review);
        boolean meaningAlreadyExists = request.meaningAlreadyExists();
        if (!Objects.equals(review.getMeaningAlreadyExists(), meaningAlreadyExists)) {
            review.setMeaningAlreadyExists(meaningAlreadyExists);
            resetUsageCheck(review, meaningAlreadyExists ? ReviewStage.CHECKING_TEZAURS : ReviewStage.CHECKING_USAGE);
        }
        if (meaningAlreadyExists) {
            review.setStage(ReviewStage.CHECKING_TEZAURS);
            enterStatus(review, ReviewStatus.ALREADY_EXISTS, username);
        }

        reviewHistoryService.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse recordUsageDecision(UUID reviewId, UsageDecisionRequest request, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.DECIDE_USAGE);

        ReviewWorkflowState previous = ReviewWorkflowState.from(review);

        Optional<ReviewStatus> outcome = usageOutcome(request.decision());
        outcome.ifPresent(reviewStatus -> enterStatus(review, reviewStatus, username));

        review.setUsageDecision(request.decision());

        if (request.decision() == UsageDecision.USED) {
            boolean startingDraft = review.getStage() != ReviewStage.DRAFTING;
            review.setStage(ReviewStage.DRAFTING);
            if (startingDraft) {
                senseService.initializeDraftSenses(reviewId, username);
                if (review.getType() == ReviewType.ENTRY) {
                    entryService.ensureDraftExists(reviewId, username);
                }
            }
        } else {
            review.setStage(ReviewStage.CHECKING_USAGE);
        }

        reviewHistoryService.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    // Releasing returns the review to the outcome of its saved decisions; without one it awaits review.
    private static ReviewStatus statusAfterRelease(Review review) {
        if (Boolean.TRUE.equals(review.getMeaningAlreadyExists())) {
            return ReviewStatus.ALREADY_EXISTS;
        }
        if (review.getUsageDecision() == null) {
            return ReviewStatus.READY_FOR_REVIEW;
        }
        return usageOutcome(review.getUsageDecision()).orElse(ReviewStatus.READY_FOR_REVIEW);
    }

    // The status a usage decision ends the evaluation with; USED continues to drafting instead.
    private static Optional<ReviewStatus> usageOutcome(UsageDecision decision) {
        return switch (decision) {
            case NOT_CONFIRMED -> Optional.of(ReviewStatus.INSUFFICIENT_DATA);
            case INVENTED -> Optional.of(ReviewStatus.INVENTED);
            case USED -> Optional.empty();
        };
    }

    private void resetUsageCheck(Review review, ReviewStage stage) {
        review.setStage(stage);
        review.setUsageDecision(null);
    }

    private void validateTypeChange(UpdateReviewTypeRequest request) {
        if (request.type() == null) {
            throw new ConflictException("Norādiet, vai jāveido jauns šķirklis vai nozīme.");
        }
        if (request.type() != ReviewType.SENSE && request.matchedEntryId() != null) {
            throw new ConflictException("Vārdnīcas šķirkli var piesaistīt tikai jaunas nozīmes perēklim.");
        }
        if (request.type() == ReviewType.SENSE) {
            validateMatchingEntry(request.type(), request.matchedEntryId());
        }
    }

    private void validateMatchingEntry(ReviewType type, Integer matchedEntryId) {
        if (type != ReviewType.SENSE || matchedEntryId == null) {
            throw new ConflictException("Izvēlieties atbilstošo vārdnīcas šķirkli.");
        }
        if (!tezaursService.entryExists(matchedEntryId)) {
            throw new ConflictException("Izvēlētais vārdnīcas šķirklis netika atrasts.");
        }
    }

    // ---- Shared helpers ----

    private static ConflictException transitionNotAllowed() {
        return new ConflictException("Pāreja nav atļauta.");
    }

    private static String trimToNull(String text) {
        String trimmed = text == null ? "" : text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isMergeSource(ReviewStatus status) {
        return status == ReviewStatus.NEW || status == ReviewStatus.READY_FOR_REVIEW || status == ReviewStatus.GARBAGE;
    }

    private ReviewResponse toResponse(Review review, String username) {
        return ReviewResponse.from(review, reviewAccessService.allowedActions(review, username));
    }

}
