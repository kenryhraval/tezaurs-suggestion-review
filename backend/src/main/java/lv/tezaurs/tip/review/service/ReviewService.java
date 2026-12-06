package lv.tezaurs.tip.review.service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
import lv.tezaurs.tip.review.entity.UsageDecision;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.repository.ReviewSuggestionRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.entry.service.EntryService;
import lv.tezaurs.tip.example.repository.ExampleRepository;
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
    private final ReviewSuggestionRepository reviewSuggestionRepository;
    private final TezaursEntryRepository tezaursEntryRepository;
    private final EntryService entryService;
    private final SenseRepository senseRepository;
    private final SenseService senseService;
    private final EntryRepository entryRepository;
    private final ExampleRepository exampleRepository;
    private final SecureRandom random = new SecureRandom();
    private final ReviewEditService reviewEdits;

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
        return toResponse(reviewEdits.getReview(reviewId), authorization);
    }

    @Transactional(readOnly = true)
    public ReviewResponse findByPublicId(String publicId, String authorization) {
        Review review = reviewRepository.findByPublicId(publicId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + publicId + "” netika atrasts."));

        return toResponse(review, authorization);
    }

    @Transactional
    public ReviewResponse changeStatus(UUID reviewId, UpdateStatusRequest request, String authorization) {
        Review review = reviewEdits.getReviewForUpdate(reviewId);
        ReviewStatus nextStatus = request.status();
        String username = reviewEdits.requireCanChangeStatus(review, nextStatus, authorization);

        boolean releasing = review.getStatus() == ReviewStatus.IN_PROGRESS && nextStatus == ReviewStatus.READY_FOR_REVIEW;
        if (releasing && Boolean.TRUE.equals(review.getMeaningAlreadyExists())) {
            nextStatus = ReviewStatus.ALREADY_EXISTS;
        }

        applyStatusChange(review, nextStatus, username);

        return toResponse(review, authorization);
    }

    @Transactional
    public ReviewResponse changeLock(UUID reviewId, boolean locked, String authorization) {
        Review review = reviewEdits.getReviewForUpdate(reviewId);
        reviewEdits.requireActiveAssignee(review, authorization);

        review.setEditingLocked(locked);

        return toResponse(review, authorization);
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
                        review, reviewSuggestionRepository.countByReviewId(review.getId())))
                .toList();
    }

    @Transactional
    public ReviewResponse mergeIntoReview(UUID targetReviewId, List<UUID> sourceReviewIds, String authorization) {
        if (sourceReviewIds.contains(targetReviewId)) {
            throw new ConflictException("Perēkli nevar apvienot ar sevi.");
        }

        Review targetReview = lockEditableReview(targetReviewId, authorization);
        List<Review> sources = sourceReviewIds.stream().distinct().sorted()
                .map(sourceId -> lockEditableReview(sourceId, authorization)).toList();
        if (targetReview.getStatus() == ReviewStatus.COMPLETED
                || sources.stream().anyMatch(source -> source.getStatus() == ReviewStatus.COMPLETED)) {
            throw new ConflictException("Gatavu perēkli nevar apvienot ar citu perēkli vai tam pievienot ieteikumus.");
        }

        for (Review source : sources) {
            moveSuggestions(source, targetReview);
        }
        return toResponse(targetReview, authorization);
    }

    private void moveSuggestions(Review sourceReview, Review targetReview) {
        for (ReviewSuggestion link : List.copyOf(sourceReview.getSuggestions())) {
            link.reassignTo(targetReview);
        }

        // Persist the moved links before deleting the source review with ON DELETE CASCADE.
        reviewSuggestionRepository.flush();
        reviewRepository.delete(sourceReview);
    }

    @Transactional
    public ReviewResponse moveSuggestionToNewReview(UUID reviewId, Integer suggestionId, String authorization) {
        Review review = lockEditableReview(reviewId, authorization);
        ReviewSuggestion link = review.getSuggestions().stream()
                .filter(item -> item.getSourceSuggestion().getId().equals(suggestionId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Ieteikums nepieder šim perēklim."));

        if (review.getSuggestions().size() == 1) {
            throw new ConflictException("Perēkļa vienīgo ieteikumu nevar atdalīt.");
        }

        Review newReview = createFromSuggestion(link.getSourceSuggestion().getLemma(), ReviewStatus.NEW);
        link.reassignTo(newReview);

        return toResponse(review, authorization);
    }

    @Transactional
    public ReviewResponse updateTitle(UUID reviewId, UpdateReviewTitleRequest request, String authorization) {
        Review review = lockEditableReview(reviewId, authorization);
        reviewEdits.requireInProgress(review);

        review.setReviewedTerm(request.reviewedTerm().trim());

        return toResponse(review, authorization);
    }

    @Transactional
    public ReviewResponse changeType(UUID reviewId, UpdateReviewTypeRequest request, String authorization) {
        Review review = reviewEdits.getReviewForUpdate(reviewId);
        String username = reviewEdits.requireActiveAssignee(review, authorization);

        validateTypeChange(review, request);
        boolean selectionChanged = review.getType() != request.type()
                || !Objects.equals(review.getMatchedEntryId(), request.matchedEntryId());
        if (selectionChanged && review.getType() != ReviewType.UNKNOWN) {
            if (!Boolean.TRUE.equals(request.resetWork())) {
                throw new ConflictException("Apstipriniet saglabātā darba dzēšanu.");
            }
            exampleRepository.deleteForReview(reviewId);
            senseRepository.deleteForReview(reviewId);
            entryRepository.deleteForReview(reviewId);
        }

        Boolean meaningAlreadyExists = request.type() == ReviewType.SENSE
                ? Boolean.TRUE.equals(request.meaningAlreadyExists()) : null;
        boolean meaningDecisionChanged = !Objects.equals(review.getMeaningAlreadyExists(), meaningAlreadyExists);

        review.setType(request.type());
        review.setMatchedEntryId(request.matchedEntryId());
        review.setMeaningAlreadyExists(meaningAlreadyExists);

        if (selectionChanged || meaningDecisionChanged) {
            review.setStage(request.type() == ReviewType.UNKNOWN
                    ? ReviewStage.CHECKING_TEZAURS : ReviewStage.CHECKING_USAGE);
            review.setUsageDecision(null);
            review.setUsageNote(null);
        }
        if (Boolean.TRUE.equals(meaningAlreadyExists)) {
            review.setStage(ReviewStage.CHECKING_TEZAURS);
            applyStatusChange(review, ReviewStatus.ALREADY_EXISTS, username);
        }

        return toResponse(review, authorization);
    }

    @Transactional
    public ReviewResponse recordUsageDecision(UUID reviewId, UsageDecisionRequest request, String authorization) {
        Review review = reviewEdits.getReviewForUpdate(reviewId);
        String username = reviewEdits.requireActiveAssignee(review, authorization);

        if (review.getStage() == ReviewStage.CHECKING_TEZAURS) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }

        if (request.decision() == UsageDecision.NOT_CONFIRMED) {
            applyStatusChange(review, ReviewStatus.INSUFFICIENT_DATA, username);
        } else if (request.decision() == UsageDecision.INVENTED) {
            applyStatusChange(review, ReviewStatus.INVENTED, username);
        }

        review.setUsageDecision(request.decision());
        review.setUsageNote(request.note());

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

        return toResponse(review, authorization);
    }

    private ReviewResponse toResponse(Review review, String authorization) {
        return ReviewResponse.from(review, reviewEdits.availableStatusActions(review, authorization));
    }

    private void applyStatusChange(Review review, ReviewStatus newStatus, String username) {
        ReviewStatus currentStatus = review.getStatus();

        if (currentStatus == ReviewStatus.IN_PROGRESS && newStatus == ReviewStatus.IN_PROGRESS) {
            if (review.getAssignee() == null) {
                review.setAssignee(username);
            }
            if (review.getLastStatusChangedBy() == null) {
                review.setLastStatusChangedBy(username);
            }
            return;
        }
        if (!currentStatus.canTransitionTo(newStatus)) {
            throw new ConflictException("Izvēlētā darbība nav atļauta pašreizējā stāvoklī.");
        }
        if (newStatus == ReviewStatus.ALREADY_EXISTS) {
            validateMatchingEntry(review.getType(), review.getMatchedEntryId());
        }
        if (newStatus == ReviewStatus.COMPLETED) {
            validateCompletion(review);
        }

        review.setStatus(newStatus);
        review.setLastStatusChangedBy(username);
        if (newStatus == ReviewStatus.IN_PROGRESS) {
            review.setAssignee(username);
        } else {
            review.setAssignee(null);
            review.setEditingLocked(false);
        }
    }

    private void validateTypeChange(Review review, UpdateReviewTypeRequest request) {
        if (request.type() == null) {
            throw new ConflictException("Norādiet, vai jāveido jauns šķirklis vai nozīme.");
        }
        if (request.type() != ReviewType.SENSE && request.matchedEntryId() != null) {
            throw new ConflictException("Esošu Tēzaura šķirkli var piesaistīt tikai jaunas nozīmes perēklim.");
        }
        if (Boolean.TRUE.equals(request.meaningAlreadyExists()) && request.type() != ReviewType.SENSE) {
            throw new ConflictException("Lai atzīmētu nozīmi kā jau esošu, izvēlieties atbilstošo Tēzaura šķirkli.");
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

        List<Sense> senses = senseRepository.findAllByReviewIdOrderByOrderNoAscIdAsc(review.getId());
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

    private Review lockEditableReview(UUID reviewId, String authorization) {
        Review review = reviewEdits.getReviewForUpdate(reviewId);
        reviewEdits.requireEditLockAllowsChanges(review, authorization);
        return review;
    }
}
