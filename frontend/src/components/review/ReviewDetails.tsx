import { UsageCheck } from '../usage/UsageCheck'
import { useState } from 'react'
import * as reviewsApi from '../../api/reviews'
import type {
  Review,
  ReviewSource,
  ReviewStatus,
  SaveReviewType,
  UsageDecision,
} from '../../api/types'
import { getReviewWorkflow } from '../../review/workflow'
import { useReviewData } from '../../review/useReviewData'
import { TezaursCheckForm } from '../tezaurs/TezaursCheckForm'
import { ReviewIntake } from './ReviewIntake'
import { EntryForm } from '../draft/EntryForm'
import { ExistingEntryReference } from '../tezaurs/ExistingEntryReference'
import { SenseDraftForm } from '../draft/SenseDraftForm'
import { SuggestionSourcesList } from './SuggestionSourcesList'
import { ReviewCompletion } from './ReviewCompletion'
import { ReviewSummary } from './ReviewSummary'
import { SenseResearchSection } from '../research/SenseResearchSection'

type ReviewSection = 'intake' | 'tezaurs' | 'usage' | 'research' | 'draft' | 'completion'

type Props = {
  initialReview: Review
  username: string | null
  onStatusChange: (status: ReviewStatus) => Promise<Review>
  onReviewUpdated: (review: Review) => void
}

export function ReviewDetails({ initialReview, username, onStatusChange, onReviewUpdated }: Props) {
  const [expandedSections, setExpandedSections] = useState<Partial<Record<ReviewSection, boolean>>>({})
  const [changingAssignment, setChangingAssignment] = useState(false)
  const [review, setReview] = useState(initialReview)

  const workflow = getReviewWorkflow(review)
  const data = useReviewData(review, workflow.research.visible)
  const status = workflow.status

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
      || updatedReview.lastStatusChangedBy !== review.lastStatusChangedBy
      || updatedReview.type !== review.type
      || updatedReview.reviewedTerm !== review.reviewedTerm
      || updatedReview.sources.length !== review.sources.length

    setReview(updatedReview)
    if (queueChanged) onReviewUpdated(updatedReview)
  }

  async function handleStatusChange(status: ReviewStatus) {
    const updatedReview = await onStatusChange(status)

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
  }

  async function handleDetach(suggestionId: number) {
    const updated = await reviewsApi.moveSuggestionToNewReview(review.id, suggestionId)
    applyReviewUpdate(updated)
  }

  async function handleChangeReviewType(selection: SaveReviewType) {
    const updated = await reviewsApi.changeReviewType(review.id, selection)
    applyReviewUpdate(updated)
    if (selection.resetWork) data.handleExamplesChanged()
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
        matchedEntry={data.matchedEntry}
        changingAssignment={changingAssignment}
        onStatusChange={handleAssignmentChange}
        onTitleChange={handleUpdateReviewTitle}
      />

      <div className="review-content">
        {data.matchedEntryError && <p className="error" role="alert">{data.matchedEntryError}</p>}
        {(data.sensesError || data.optionsError) && <p className="error" role="alert">{data.sensesError || data.optionsError}</p>}

        <ReviewIntake
          status={status}
          canStartProcessing={status === 'READY_FOR_REVIEW' && username !== null}
          onStatusChange={handleStatusChange}
          review={review}
          suggestions={sources.length > 0 && (
            <SuggestionSourcesList sources={sources} onDetach={handleDetach} />
          )}
          onMerge={async (sourceIds) => applyReviewUpdate(await reviewsApi.mergeIntoReview(review.id, sourceIds))}
          {...sectionExpansion('intake')}
          readOnly={workflow.intake.readOnly}
        />

        {workflow.tezaurs.visible && (
          <TezaursCheckForm
            reviewedTerm={review.reviewedTerm}
            reviewType={review.type}
            savedMeaningExists={status === 'ALREADY_EXISTS' ? true : review.meaningAlreadyExists ?? null}
            matchedEntryId={review.matchedEntryId}
            matchedEntry={data.matchedEntry}
            entryLoading={data.matchedEntryLoading}
            readOnly={!workflow.editable}
            {...sectionExpansion('tezaurs')}
            onSave={handleChangeReviewType}
          />
        )}

        {workflow.usage.visible && (
          <UsageCheck
            review={review}
            senses={data.senses}
            senseLoadState={data.sensesLoading ? 'loading' : data.sensesError ? 'error' : undefined}
            examplesVersion={data.examplesVersion}
            onExamplesChanged={data.handleExamplesChanged}
            onSaveDecision={handleUsageDecision}
            {...sectionExpansion('usage')}
            readOnly={!workflow.editable}
          />
        )}

        {workflow.research.visible && (
          <SenseResearchSection
            review={review}
            senses={data.senses}
            exampleCounts={data.exampleCounts}
            examplesVersion={data.examplesVersion}
            exampleCountsError={data.exampleCountsError}
            loading={data.sensesLoading}
            readError={data.sensesError}
            editable={workflow.editable}
            {...sectionExpansion('research')}
            onSenseSaved={data.handleSenseSaved}
            onSenseRemoved={data.handleSenseRemoved}
            onSensesReplaced={data.replaceSenses}
            onExamplesChanged={data.handleExamplesChanged}
          />
        )}

        {workflow.draft.visible && workflow.draft.newEntry && (
          <EntryForm
            reviewId={review.id}
            editable={workflow.editable}
            complete={workflow.draft.complete}
            {...sectionExpansion('draft')}
            options={data.formOptions}
          >
            <SenseDraftForm
              reviewId={review.id}
              senses={data.senses}
              loading={data.sensesLoading}
              options={data.formOptions}
              editable={workflow.editable}
              onSenseSaved={data.handleSenseSaved}
            />
          </EntryForm>
        )}
        {workflow.draft.visible && !workflow.draft.newEntry && review.matchedEntryId !== null && (
          <ExistingEntryReference
            entry={data.matchedEntry}
            loading={data.matchedEntryLoading}
            {...sectionExpansion('draft')}
            complete={workflow.draft.complete}
          >
            <SenseDraftForm
              reviewId={review.id}
              senses={data.senses}
              loading={data.sensesLoading}
              options={data.formOptions}
              editable={workflow.editable}
              onSenseSaved={data.handleSenseSaved}
            />
          </ExistingEntryReference>
        )}
        {workflow.completion.visible && (
          <ReviewCompletion
            {...sectionExpansion('completion')}
            busy={changingAssignment}
            onStatusChange={handleStatusChange}
          />
        )}
      </div>
    </article>
  )
}
