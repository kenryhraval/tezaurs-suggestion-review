import { UsageCheck } from '../usage/UsageCheck'
import { useEffect, useState } from 'react'
import type { Review } from '../../api/types'
import { useReviewData } from '../../review/useReviewData'
import { TezaursCheckForm } from '../tezaurs/TezaursCheckForm'
import { ReviewIntake } from './ReviewIntake'
import { ReviewSummary } from './ReviewSummary'
import { DraftSection } from '../draft/DraftSection'

type Props = {
  initialReview: Review
  onQueueOutdated: () => void
}

export function ReviewDetails({ initialReview, onQueueOutdated }: Props) {
  const [review, setReview] = useState(initialReview)
  const [historyVersion, setHistoryVersion] = useState(0)

  useEffect(() => {
    const previousTitle = document.title
    document.title = `${review.reviewedTerm} | Perēklis`
    return () => { document.title = previousTitle }
  }, [review.reviewedTerm])

  const { status, stage } = review
  const showTezaurs = status !== 'NEW' && status !== 'GARBAGE' && status !== 'READY_FOR_REVIEW'
  const showUsage = showTezaurs && (stage === 'CHECKING_USAGE' || stage === 'DRAFTING')
  const showDraft = showTezaurs && stage === 'DRAFTING'

  // load review resources and keep them up to date
  const data = useReviewData(review)

  // Every review action returns the updated review; this decides what else on the page is now outdated.
  function handleReviewChanged(updatedReview: Review) {
    const queueOutdated = updatedReview.status !== review.status
      || updatedReview.assignee !== review.assignee
      || updatedReview.type !== review.type
      || updatedReview.reviewedTerm !== review.reviewedTerm
      || updatedReview.sources.length !== review.sources.length
    // The history also records stage changes, which the queue does not show
    const historyOutdated = queueOutdated || updatedReview.stage !== review.stage
    // A new dictionary selection deletes the collected examples
    // (the senses reload by themselves when the type, entry or stage changes: useReviewData)
    const examplesOutdated = updatedReview.type !== review.type
      || updatedReview.matchedEntryId !== review.matchedEntryId

    setReview(updatedReview)
    if (queueOutdated) onQueueOutdated()
    if (historyOutdated) setHistoryVersion((version) => version + 1)
    if (examplesOutdated) data.refreshExamples()
  }

  // Moving a sense creates a new perēklis and records it in this one's history
  function handleSenseMovedToNewReview() {
    setHistoryVersion((version) => version + 1)
    onQueueOutdated()
  }

  return (
    <article className="details review-workspace">
      <ReviewSummary
        review={review}
        historyVersion={historyVersion}
        onReviewChanged={handleReviewChanged}
      />

      <div className="review-content">
        {data.sensesError && <p className="error" role="alert">{data.sensesError}</p>}

        <ReviewIntake
          review={review}
          onReviewChanged={handleReviewChanged}
        />

        {showTezaurs && (
          <TezaursCheckForm
            review={review}
            onReviewChanged={handleReviewChanged}
          />
        )}

        {showUsage && (
          <UsageCheck
            review={review}
            senses={data.senses}
            sensesLoading={data.sensesLoading}
            sensesError={data.sensesError}
            examplesVersion={data.examplesVersion}
            onExamplesChanged={data.refreshExamples}
            onReviewChanged={handleReviewChanged}
          />
        )}

        {showDraft && (
          <DraftSection
            review={review}
            senses={data.senses}
            sensesLoading={data.sensesLoading}
            examplesVersion={data.examplesVersion}
            onSensesChanged={data.replaceSenses}
            onExamplesChanged={data.refreshExamples}
            onSenseMovedToNewReview={handleSenseMovedToNewReview}
            onReviewChanged={handleReviewChanged}
          />
        )}
      </div>
    </article>
  )
}
