package lv.tezaurs.tip.review.service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.auth.service.CurrentUserService;
import lv.tezaurs.tip.review.dto.MeaningDecisionRequest;
import lv.tezaurs.tip.review.dto.ReviewListItemResponse;
import lv.tezaurs.tip.review.dto.ReviewPageResponse;
import lv.tezaurs.tip.review.dto.ReviewResponse;
import lv.tezaurs.tip.review.dto.ReviewSort;
import lv.tezaurs.tip.review.dto.DuplicateReviewCandidateResponse;
import lv.tezaurs.tip.review.dto.UpdateReviewTitleRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTypeRequest;
import lv.tezaurs.tip.review.dto.UpdateStatusRequest;
import lv.tezaurs.tip.review.dto.UsageDecisionRequest;
import lv.tezaurs.tip.review.entity.Review;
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
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.entry.service.EntryService;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.sense.service.SenseService;
import lv.tezaurs.tip.tezaurs.repository.TezaursEntryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewService {
    private static final String PUBLIC_ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int PUBLIC_ID_LENGTH = 6;

    private final ReviewRepository reviewRepository;
    private final ReviewHistoryService reviewHistory;
    private final ReviewSuggestionRepository reviewSuggestionRepository;
    private final TezaursEntryRepository tezaursEntryRepository;
    private final EntryService entryService;
    private final SenseRepository senseRepository;
    private final SenseService senseService;
    private final EntryRepository entryRepository;
    private final ExampleRepository exampleRepository;
    private final SecureRandom random = new SecureRandom();
    private final ReviewEditService reviewEdits;
    private final CurrentUserService currentUser;

    @Transactional
    public Review createFromSuggestion(String submittedTerm, ReviewStatus initialStatus) {
        String publicId = generatePublicId();

        return reviewRepository.save(new Review(submittedTerm, initialStatus, publicId));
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

        Sort reviewSort = switch (sort) {
            case LEMMA_GROUP_SIZE, NEWEST -> Sort.by(Sort.Direction.DESC, "createdAt");
            case OLDEST -> Sort.by(Sort.Direction.ASC, "createdAt");
            case MOST_SUGGESTIONS -> JpaSort.unsafe(Sort.Direction.DESC, "SIZE(review.suggestions)")
                    .and(Sort.by(Sort.Direction.DESC, "createdAt"));
        };
        reviewSort = reviewSort.and(Sort.by("id"));

        return ReviewPageResponse.from(reviewRepository.findForReviewQueue(
                status, includedTypes, assignee, searchQuery, PageRequest.of(page, size, reviewSort))
                .map(ReviewListItemResponse::from));
    }

    @Transactional(readOnly = true)
    public List<String> listAssignees() {
        return reviewRepository.findAssignees();
    }

    @Transactional(readOnly = true)
    public ReviewResponse findById(UUID reviewId, String authorization) {
        return toResponse(reviewEdits.getRequiredReview(reviewId), currentUser.usernameFrom(authorization).orElse(null));
    }

    @Transactional(readOnly = true)
    public ReviewResponse findByPublicId(String publicId, String authorization) {
        Review review = reviewRepository.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + publicId + "” netika atrasts."));

        return toResponse(review, currentUser.usernameFrom(authorization).orElse(null));
    }

    @Transactional
    public ReviewResponse changeStatus(UUID reviewId, UpdateStatusRequest request, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        ReviewStatus nextStatus = request.status();
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireCanEditStatus(review, nextStatus, username);
        ReviewWorkflowState previous = ReviewWorkflowState.from(review);

        boolean releasing = review.getStatus() == ReviewStatus.IN_PROGRESS && nextStatus == ReviewStatus.READY_FOR_REVIEW;
        if (releasing && Boolean.TRUE.equals(review.getMeaningAlreadyExists())) {
            nextStatus = ReviewStatus.ALREADY_EXISTS;
        }

        applyStatusChange(review, nextStatus, username);
        if (nextStatus == ReviewStatus.COMPLETED || nextStatus == ReviewStatus.NEEDS_EXPERT) {
            String note = request.completionNote() == null ? "" : request.completionNote().trim();
            review.setCompletionNote(note.isEmpty() ? null : note);
        }

        reviewHistory.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    // Homonyms: moves a new sense and its examples to a new review with the same term.
    @Transactional
    public List<SenseResponse> moveSenseToNewReview(UUID reviewId, UUID senseId, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireCanDetachSense(review, authorization);

        Review newReview = createFromSuggestion(review.getReviewedTerm(), ReviewStatus.READY_FOR_REVIEW);
        newReview.setType(review.getType());
        newReview.setMatchedEntryId(review.getMatchedEntryId());
        newReview.setMeaningAlreadyExists(review.getMeaningAlreadyExists());
        newReview.setStage(ReviewStage.CHECKING_USAGE);

        String gloss = senseService.moveToReview(reviewId, senseId, newReview.getId());
        reviewHistory.recordSenseDetach(review, newReview, gloss, username);

        return senseService.findAllForReview(reviewId);
    }

    @Transactional
    public ReviewResponse changeLock(UUID reviewId, boolean locked, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireActiveAssignee(review, username);

        review.setEditingLocked(locked);

        return toResponse(review, username);
    }

    @Transactional(readOnly = true)
    public List<DuplicateReviewCandidateResponse> findDuplicateCandidates(String query, UUID excludedReviewId, int page) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        return reviewRepository.findDuplicateCandidates(
                        excludedReviewId, List.of(ReviewStatus.COMPLETED), query.trim(),
                        PageRequest.of(page, 10))
                .stream()
                .map(review -> DuplicateReviewCandidateResponse.from(
                        review, reviewEdits.canBeMergeSource(review.getStatus())))
                .toList();
    }

    @Transactional
    public ReviewResponse mergeIntoReview(UUID targetReviewId, List<UUID> sourceReviewIds, String authorization) {
        if (sourceReviewIds.contains(targetReviewId)) {
            throw new ConflictException("Perēkli nevar apvienot ar sevi.");
        }

        Review targetReview = reviewEdits.lockRequiredReview(targetReviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireCanMergeIntoReview(targetReview, username);
        List<Review> sources = sourceReviewIds.stream().distinct().sorted()
                .map(sourceId -> lockEditableReview(sourceId, username)).toList();
        if (sources.stream().anyMatch(source -> !reviewEdits.canBeMergeSource(source.getStatus()))) {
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
            reviewHistory.recordMerge(targetReview, link.getSourceSuggestion(), username);
        }

        // Persist the moved links before deleting the source review with ON DELETE CASCADE.
        reviewSuggestionRepository.flush();
        reviewRepository.delete(sourceReview);
    }

    @Transactional
    public ReviewResponse moveSuggestionToNewReview(UUID reviewId, Integer suggestionId, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireCanDetachSuggestion(review, username);
        ReviewSuggestion link = review.getSuggestions().stream()
                .filter(item -> item.getSourceSuggestion().getId().equals(suggestionId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Ieteikums nepieder šim perēklim."));

        if (review.getSuggestions().size() == 1) {
            throw new ConflictException("Perēkļa vienīgo ieteikumu nevar atdalīt.");
        }

        Review newReview = createFromSuggestion(link.getSourceSuggestion().getLemma(), ReviewStatus.NEW);
        link.reassignTo(newReview);
        reviewHistory.recordDetach(review, newReview, link.getSourceSuggestion(), username);

        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse updateTitle(UUID reviewId, UpdateReviewTitleRequest request, String authorization) {
        String username = currentUser.requireUsername(authorization);
        Review review = lockEditableReview(reviewId, username);
        reviewEdits.requireInProgress(review);

        String previousTitle = review.getReviewedTerm();
        review.setReviewedTerm(request.reviewedTerm().trim());
        reviewHistory.recordTitleChange(review, previousTitle, username);

        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse changeType(UUID reviewId, UpdateReviewTypeRequest request, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireActiveAssignee(review, username);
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

        reviewHistory.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse recordTezaursMeaningCheck(UUID reviewId, MeaningDecisionRequest request, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireActiveAssignee(review, username);
        if (review.getType() != ReviewType.SENSE || !Objects.equals(review.getMatchedEntryId(), request.matchedEntryId())) {
            throw new ConflictException("Šķirkļa izvēle ir mainījusies. Atkārtojiet pārbaudi Tēzaurā.");
        }
        if (!request.meaningAlreadyExists()) {
            validateMatchingEntry(review.getType(), review.getMatchedEntryId());
        }

        ReviewWorkflowState previous = ReviewWorkflowState.from(review);
        boolean meaningAlreadyExists = request.meaningAlreadyExists();
        if (!Objects.equals(review.getMeaningAlreadyExists(), meaningAlreadyExists)) {
            review.setMeaningAlreadyExists(meaningAlreadyExists);
            resetUsageCheck(review, meaningAlreadyExists ? ReviewStage.CHECKING_TEZAURS : ReviewStage.CHECKING_USAGE);
        }
        if (meaningAlreadyExists) {
            review.setStage(ReviewStage.CHECKING_TEZAURS);
            applyStatusChange(review, ReviewStatus.ALREADY_EXISTS, username);
        }

        reviewHistory.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    @Transactional
    public ReviewResponse recordUsageDecision(UUID reviewId, UsageDecisionRequest request, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        reviewEdits.requireActiveAssignee(review, username);
        ReviewWorkflowState previous = ReviewWorkflowState.from(review);

        if (review.getStage() == null || review.getStage() == ReviewStage.CHECKING_TEZAURS) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }

        if (request.decision() == UsageDecision.NOT_CONFIRMED) {
            applyStatusChange(review, ReviewStatus.INSUFFICIENT_DATA, username);
        } else if (request.decision() == UsageDecision.INVENTED) {
            applyStatusChange(review, ReviewStatus.INVENTED, username);
        }

        review.setUsageDecision(request.decision());

        if (request.decision() == UsageDecision.USED) {
            boolean startingDraft = review.getStage() != ReviewStage.DRAFTING;
            review.setStage(ReviewStage.DRAFTING);
            if (startingDraft) {
                senseService.initializeDraftSenses(reviewId, authorization);
            }
            if (review.getType() == ReviewType.ENTRY) {
                entryService.create(reviewId, authorization);
            }
        } else {
            review.setStage(ReviewStage.CHECKING_USAGE);
        }

        reviewHistory.recordWorkflowChange(review, previous, username);
        return toResponse(review, username);
    }

    private ReviewResponse toResponse(Review review, String username) {
        return ReviewResponse.from(review, reviewEdits.availableStatusActions(review, username),
                reviewEdits.canDetachSuggestion(review, username));
    }

    private void applyStatusChange(Review review, ReviewStatus newStatus, String username) {
        ReviewStatus currentStatus = review.getStatus();

        if (currentStatus == ReviewStatus.IN_PROGRESS && newStatus == ReviewStatus.IN_PROGRESS) {
            if (review.getAssignee() == null) {
                review.setAssignee(username);
            }
            return;
        }
        if (!reviewEdits.canTransitionStatus(currentStatus, newStatus)) {
            throw new ConflictException("Izvēlētā darbība nav atļauta pašreizējā stāvoklī.");
        }
        if (newStatus == ReviewStatus.ALREADY_EXISTS) {
            validateMatchingEntry(review.getType(), review.getMatchedEntryId());
        }
        if (newStatus == ReviewStatus.COMPLETED) {
            validateCompletion(review);
        }

        if (newStatus == ReviewStatus.GARBAGE) {
            deleteReviewWork(review);
            review.setType(ReviewType.UNKNOWN);
            review.setMatchedEntryId(null);
            review.setMeaningAlreadyExists(null);
            resetUsageCheck(review, null);
        }

        review.setStatus(newStatus);
        if (newStatus == ReviewStatus.IN_PROGRESS) {
            if (review.getStage() == null) {
                review.setStage(ReviewStage.CHECKING_TEZAURS);
            }
            review.setAssignee(username);
        } else {
            review.setAssignee(null);
            review.setEditingLocked(false);
        }
    }

    private void deleteReviewWork(Review review) {
        exampleRepository.deleteForReview(review.getId());
        senseRepository.deleteForReview(review.getId());
        entryRepository.deleteForReview(review.getId());
        review.setCompletionNote(null);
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
            throw new ConflictException("Esošu Tēzaura šķirkli var piesaistīt tikai jaunas nozīmes perēklim.");
        }
        if (request.type() == ReviewType.SENSE) {
            validateMatchingEntry(request.type(), request.matchedEntryId());
        }
    }

    private void validateMatchingEntry(ReviewType type, Integer matchedEntryId) {
        if (type != ReviewType.SENSE || matchedEntryId == null) {
            throw new ConflictException("Izvēlieties atbilstošo Tēzaura šķirkli.");
        }
        if (!tezaursEntryRepository.existsById(matchedEntryId)) {
            throw new ConflictException("Izvēlētais Tēzaura šķirklis netika atrasts.");
        }
    }

    private void validateCompletion(Review review) {
        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }
        if (review.getStage() != ReviewStage.DRAFTING) {
            throw new ConflictException("Vispirms apstipriniet vārda lietojumu.");
        }
        if (review.getType() == ReviewType.ENTRY) {
            if (!entryService.isReady(review.getId())) {
                throw new ConflictException("Saglabājiet šķirkļa melnrakstu ar vienu galveno leksēmu.");
            }
        }

        List<Sense> senses = senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(review.getId());
        if (senses.stream().noneMatch(Sense::isApprovedDraft)) {
            throw new ConflictException("Pievienojiet melnrakstam vismaz vienu jaunu nozīmi.");
        }
    }

    private String generatePublicId() {
        StringBuilder code = new StringBuilder(PUBLIC_ID_LENGTH);
        for (int character = 0; character < PUBLIC_ID_LENGTH; character++) {
            code.append(PUBLIC_ID_ALPHABET.charAt(random.nextInt(PUBLIC_ID_ALPHABET.length())));
        }

        return code.toString();
    }

    private Review lockEditableReview(UUID reviewId, String username) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        reviewEdits.requireEditLockAllowsChanges(review, username);
        return review;
    }
}
