import { UsageCheck } from '../usage/UsageCheck'
import { useEffect, useState } from 'react'
import * as reviewsApi from '../../api/reviews'
import type {
  Review,
  ReviewSource,
  ReviewStatus,
  SaveMeaningDecision,
  SaveReviewType,
  UsageDecision,
} from '../../api/types'
import { useReviewData } from '../../review/useReviewData'
import { TezaursCheckForm } from '../tezaurs/TezaursCheckForm'
import { ReviewIntake } from './ReviewIntake'
import { EntryForm } from '../draft/EntryForm'
import { SuggestionSourcesList } from './SuggestionSourcesList'
import { ReviewCompletion } from './ReviewCompletion'
import { ReviewSummary } from './ReviewSummary'
import { DraftSection } from '../draft/DraftSection'

type ReviewSection = 'intake' | 'tezaurs' | 'usage' | 'draft'

type Props = {
  initialReview: Review
  username: string | null
  onStatusChange: (status: ReviewStatus, completionNote?: string) => Promise<Review>
  onReviewUpdated: (review: Review) => void
}

export function ReviewDetails({ initialReview, username, onStatusChange, onReviewUpdated }: Props) {
  const [expandedSections, setExpandedSections] = useState<Partial<Record<ReviewSection, boolean>>>({})
  const [changingAssignment, setChangingAssignment] = useState(false)
  const [review, setReview] = useState(initialReview)
  const [historyRevision, setHistoryRevision] = useState(0)

  useEffect(() => {
    const previousTitle = document.title
    document.title = `${review.reviewedTerm} | Perēklis`
    return () => { document.title = previousTitle }
  }, [review.reviewedTerm])

  const { status, stage, assignee } = review

  // visibility and control rules for workflow
  const lockedForCurrentUser = review.editingLocked && assignee !== username
  const editable = status === 'IN_PROGRESS' && !lockedForCurrentUser
  const canDecide = status === 'IN_PROGRESS' && username !== null && assignee === username
  const showTezaurs = status !== 'NEW' && status !== 'GARBAGE' && status !== 'READY_FOR_REVIEW'
  const showUsage = showTezaurs && (stage === 'CHECKING_USAGE' || stage === 'DRAFTING')
  const showDraft = showTezaurs && stage === 'DRAFTING'

  // load review resources and keep them up to date
  const data = useReviewData(review, showDraft)

  function sectionExpansion(section: ReviewSection) {
    return {
      expanded: expandedSections[section] ?? true,
      onExpandedChange: (expanded: boolean) => {
        setExpandedSections((sections) => ({ ...sections, [section]: expanded }))
      },
    }
  }

  function applyReviewUpdate(updatedReview: Review) {
    const queueChanged = updatedReview.status !== review.status
      || updatedReview.assignee !== review.assignee
      || updatedReview.type !== review.type
      || updatedReview.reviewedTerm !== review.reviewedTerm
      || updatedReview.sources.length !== review.sources.length

    setReview(updatedReview)
    if (queueChanged) onReviewUpdated(updatedReview)
  }

  async function handleStatusChange(status: ReviewStatus, completionNote?: string) {
    const updatedReview = await onStatusChange(status, completionNote)

    applyReviewUpdate(updatedReview)

    return updatedReview
  }

  async function handleAssignmentChange(nextStatus: 'IN_PROGRESS' | 'READY_FOR_REVIEW') {
    setChangingAssignment(true)

    try {
      return await handleStatusChange(nextStatus)
    } finally {
      setChangingAssignment(false)
    }
  }

  async function handleUpdateReviewTitle(title: string) {
    const updated = await reviewsApi.updateReviewTitle(review.id, title)
    applyReviewUpdate(updated)
    setHistoryRevision((revision) => revision + 1)
  }

  async function handleChangeLock(locked: boolean) {
    const updated = await reviewsApi.changeReviewLock(review.id, locked)
    applyReviewUpdate(updated)
  }

  async function handleDetach(suggestionId: number) {
    const updated = await reviewsApi.moveSuggestionToNewReview(review.id, suggestionId)
    applyReviewUpdate(updated)
    setHistoryRevision((revision) => revision + 1)
  }

  async function handleChangeReviewType(selection: SaveReviewType) {
    const updated = await reviewsApi.changeReviewType(review.id, selection)
    applyReviewUpdate(updated)
    if (updated.type !== review.type || updated.matchedEntryId !== review.matchedEntryId) {
      data.handleExamplesChanged()
    }
  }

  async function handleTezaursMeaningCheck(decision: SaveMeaningDecision) {
    applyReviewUpdate(await reviewsApi.recordTezaursMeaningCheck(review.id, decision))
  }

  async function handleUsageDecision(decision: UsageDecision) {
    const updated = await reviewsApi.recordUsageDecision(review.id, decision)
    applyReviewUpdate(updated)
  }

  const sources: ReviewSource[] = review.sources

  return (
    <article className="details review-workspace">
      <ReviewSummary
        review={review}
        username={username}
        historyRevision={historyRevision}
        changingAssignment={changingAssignment}
        editable={editable}
        onStatusChange={handleAssignmentChange}
        onTitleChange={handleUpdateReviewTitle}
        onLockChange={handleChangeLock}
      />

      <div className="review-content">
        {data.matchedEntryError && <p className="error" role="alert">{data.matchedEntryError}</p>}
        {(data.sensesError || data.optionsError) && <p className="error" role="alert">{data.sensesError || data.optionsError}</p>}

        <ReviewIntake
          onStatusChange={handleStatusChange}
          review={review}
          suggestions={sources.length > 0 && (
            <SuggestionSourcesList sources={sources} onDetach={review.canDetachSuggestion ? handleDetach : undefined} />
          )}
          onMerge={lockedForCurrentUser ? undefined : async (sourceIds) => {
            applyReviewUpdate(await reviewsApi.mergeIntoReview(review.id, sourceIds))
            setHistoryRevision((revision) => revision + 1)
          }}
          {...sectionExpansion('intake')}
        />

        {showTezaurs && (
          <TezaursCheckForm
            reviewedTerm={review.reviewedTerm}
            reviewType={review.type}
            savedMeaningExists={status === 'ALREADY_EXISTS' ? true : review.meaningAlreadyExists ?? null}
            matchedEntryId={review.matchedEntryId}
            matchedEntry={data.matchedEntry}
            entryLoading={data.matchedEntryLoading}
            readOnly={!canDecide}
            {...sectionExpansion('tezaurs')}
            onSaveSelection={handleChangeReviewType}
            onSaveMeaningDecision={handleTezaursMeaningCheck}
          />
        )}

        {showUsage && (
          <UsageCheck
            review={review}
            senses={data.senses}
            senseLoadState={data.sensesLoading ? 'loading' : data.sensesError ? 'error' : undefined}
            examplesVersion={data.examplesVersion}
            onExamplesChanged={data.handleExamplesChanged}
            onSaveDecision={handleUsageDecision}
            canDecide={canDecide}
            {...sectionExpansion('usage')}
            readOnly={!editable}
          />
        )}

        {showDraft && (
          <DraftSection
            review={review}
            senses={data.senses}
            exampleCounts={data.exampleCounts}
            examplesVersion={data.examplesVersion}
            exampleCountsError={data.exampleCountsError}
            options={data.formOptions}
            loading={data.sensesLoading}
            readError={data.sensesError}
            editable={editable}
            {...sectionExpansion('draft')}
            onSenseUpdated={data.handleSenseUpdated}
            onSensesReplaced={data.replaceSenses}
            onExamplesChanged={data.handleExamplesChanged}
            onHistoryChanged={() => setHistoryRevision((revision) => revision + 1)}
          >
            {review.type === 'ENTRY' && <>
              <h4 className="review-subheading">4.3. Šķirkļa sagatavošana</h4>
              <p className="review-subtitle">Norādiet šķirkļa datus un leksēmas.</p>
              <EntryForm reviewId={review.id} editable={editable} options={data.formOptions} />
            </>}
            <ReviewCompletion
              sectionNumber={review.type === 'ENTRY' ? '4.4.' : '4.3.'}
              completionNote={review.completionNote}
              status={status}
              availableStatusActions={review.availableStatusActions}
              busy={changingAssignment}
              onStatusChange={handleStatusChange}
            />
          </DraftSection>
        )}
      </div>
    </article>
  )
}
