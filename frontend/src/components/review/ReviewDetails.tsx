import { UsageCheck } from '../usage/UsageCheck'
import { Fragment, useState } from 'react'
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
import { EntryDraftForm } from '../draft/EntryDraftForm'
import { ExistingEntryReference } from '../tezaurs/ExistingEntryReference'
import { SenseDraftForm } from '../draft/SenseDraftForm'
import { SuggestionSourcesTable } from './SuggestionSourcesTable'
import { ReviewCompletion } from './ReviewCompletion'
import { ReviewSummary } from './ReviewSummary'
import { SenseResearchSection } from '../research/SenseResearchSection'

type Props = {
  initialReview: Review
  username: string | null
  onStatusChange: (status: ReviewStatus) => Promise<Review>
  onDuplicate: (sourceReviewId: string, targetReviewId: string) => Promise<void>
  onReviewUpdated: (review: Review) => void
}

export function ReviewDetails({ initialReview, username, onStatusChange, onDuplicate, onReviewUpdated }: Props) {
  const [intakeOpen, setIntakeOpen] = useState<boolean | null>(null)
  const [changingAssignment, setChangingAssignment] = useState(false)
  const [review, setReview] = useState(initialReview)

  const workflow = getReviewWorkflow(review)
  const data = useReviewData(review, workflow.research.visible || (workflow.usage.visible && review.type === 'SENSE'))
  const status = workflow.status

  function applyReviewUpdate(updatedReview: Review) {
    if (updatedReview.status !== review.status) setIntakeOpen(null)
    setReview(updatedReview)
    onReviewUpdated(updatedReview)
  }

  async function handleStatusChange(status: ReviewStatus) {
    const updatedReview = await onStatusChange(status)

    setIntakeOpen(null)
    setReview(updatedReview)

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
        {sources.length > 0 && (
          <SuggestionSourcesTable sources={sources} onDetach={handleDetach} />
        )}

        {(data.error || data.optionsError) && <p className="error" role="alert">{data.error || data.optionsError}</p>}

        <Fragment key={workflow.sectionResetKey}>
          <ReviewIntake
            status={status}
            onStatusChange={handleStatusChange}
            review={review}
            onDuplicate={onDuplicate}
            expanded={intakeOpen ?? workflow.intake.defaultOpen}
            onExpandedChange={setIntakeOpen}
            readOnly={workflow.intake.readOnly}
            complete={workflow.intake.complete}
          />

          {workflow.tezaurs.visible && (
            <TezaursCheckForm
              reviewedTerm={review.reviewedTerm}
              reviewType={review.type}
              reviewStatus={status}
              matchedEntryId={review.matchedEntryId}
              matchedEntry={data.matchedEntry}
              entryLoading={data.loading}
              readOnly={!workflow.editable}
              defaultOpen={workflow.tezaurs.defaultOpen}
              onSave={handleChangeReviewType}
            />
          )}

          {workflow.usage.visible && (
            <UsageCheck
              review={review}
              hasSavedExamples={(data.exampleCounts?.total ?? 0) > 0}
              examplesVersion={data.examplesVersion}
              onExamplesChanged={data.handleExamplesChanged}
              onSaveDecision={handleUsageDecision}
              defaultOpen={workflow.usage.defaultOpen}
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
              loading={data.loading}
              readError={data.error}
              editable={workflow.editable}
              defaultOpen={workflow.research.defaultOpen}
              onSenseSaved={data.handleSenseSaved}
              onSenseRemoved={data.handleSenseRemoved}
              onSensesReplaced={data.replaceSenses}
              onExamplesChanged={data.handleExamplesChanged}
            />
          )}

          {workflow.draft.visible && workflow.draft.newEntry && (
            <EntryDraftForm
              reviewId={review.id}
              editable={workflow.editable}
              complete={workflow.draft.complete}
              defaultOpen={workflow.draft.defaultOpen}
              options={data.formOptions}
            >
              <SenseDraftForm
                reviewId={review.id}
                senses={data.senses}
                loading={data.loading}
                options={data.formOptions}
                editable={workflow.editable}
                onSenseSaved={data.handleSenseSaved}
              />
            </EntryDraftForm>
          )}
          {workflow.draft.visible && !workflow.draft.newEntry && review.matchedEntryId !== null && (
            <ExistingEntryReference
              entry={data.matchedEntry}
              loading={data.loading}
              defaultOpen={workflow.draft.defaultOpen}
              complete={workflow.draft.complete}
            >
              <SenseDraftForm
                reviewId={review.id}
                senses={data.senses}
                loading={data.loading}
                options={data.formOptions}
                editable={workflow.editable}
                onSenseSaved={data.handleSenseSaved}
              />
            </ExistingEntryReference>
          )}
          {workflow.completion.visible && (
            <ReviewCompletion
              busy={changingAssignment}
              onStatusChange={handleStatusChange}
            />
          )}
        </Fragment>
      </div>
    </article>
  )
}
