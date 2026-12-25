import { useState } from 'react'
import type { Review, ReviewAction, ReviewStatus } from '../../api/types'
import { reviewStatusLabels } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ReviewMergeSearch } from './ReviewMergeSearch'
import { SuggestionSourcesList } from './SuggestionSourcesList'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import { ReviewSection } from './ReviewSection'
import * as reviewsApi from '../../api/reviews'
import { useRefreshReview } from '../../api/queryClient'

// Each choice and the action that must be allowed for it
const intakeChoices: { status: ReviewStatus, action: ReviewAction }[] = [
  { status: 'READY_FOR_REVIEW', action: 'MARK_READY' },
  { status: 'GARBAGE', action: 'DISCARD' },
]

type Props = {
  review: Review
}

export function ReviewIntake({ review }: Props) {
  const refreshReview = useRefreshReview(review.id)
  const { status } = review
  const [confirmingTrash, setConfirmingTrash] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  // make button selected also in other states after READY_FOR_REVIEW
  const selectedStatus = status === 'NEW' ? null
    : status === 'GARBAGE' ? 'GARBAGE'
    : 'READY_FOR_REVIEW'

  function handleStatusSelection(nextStatus: ReviewStatus) {
    setError('')
    if (nextStatus === 'GARBAGE') {
      setConfirmingTrash(true)
    } else {
      saveReviewStatus(reviewsApi.markReady)
    }
  }

  async function saveReviewStatus(change: (reviewId: string) => Promise<Review>) {
    if (saving) {
      return
    }
    setSaving(true)
    try {
      await change(review.id)
      await refreshReview()
      setConfirmingTrash(false)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās mainīt stāvokli.'))
    } finally {
      setSaving(false)
    }
  }

  async function detachSuggestion(suggestionId: number) {
    await reviewsApi.moveSuggestionToNewReview(review.id, suggestionId)
    await refreshReview()
  }

  async function mergeReviews(sourceIds: string[]) {
    await reviewsApi.mergeIntoReview(review.id, sourceIds)
    await refreshReview()
  }

  const dialogs = <>
    {confirmingTrash && (
      <ConfirmationDialog
        title="Pārvietot uz atkritumiem"
        message="Pārvietojot perēkli uz atkritumiem, viss saglabātais darbs tiks dzēsts."
        error={error}
        busy={saving}
        destructive
        onConfirm={() => saveReviewStatus(reviewsApi.discard)}
        onCancel={() => setConfirmingTrash(false)}
      />
    )}
  </>

  return (
    <ReviewSection className="initial-review" title="1. Ieteikuma pirmapstrāde" dialogs={dialogs}>
      <SuggestionSourcesList sources={review.sources} onDetach={can(review, 'DETACH_SUGGESTION') ? detachSuggestion : undefined} />
      <h4 className="review-subheading">1.1. Pirmais skatiens</h4>
      <p id="intake-question" className="review-subtitle">Vai ieteikumu virzīt izskatīšanai?</p>
      <fieldset className="review-controls" aria-labelledby="intake-question">
        <div className="intake-choices">
          {intakeChoices.map(({ status: value, action }) => (
            <button
              key={value}
              data-tone={value === 'READY_FOR_REVIEW' ? 'positive' : 'negative'}
              type="button"
              aria-pressed={selectedStatus === value}
              disabled={saving || !can(review, action)}
              onClick={() => handleStatusSelection(value)}
            >
              {reviewStatusLabels[value]}
            </button>
          ))}
        </div>
      </fieldset>
      <div className="intake-merge">
        <h4 className="review-subheading">1.2. Pievienot citus perēkļus</h4>
        <ReviewMergeSearch key={review.reviewedTerm} review={review} onMerge={can(review, 'MERGE') ? mergeReviews : undefined} />
      </div>
      {status === 'READY_FOR_REVIEW' && can(review, 'TAKE') && (
        <>
          <h4 className="review-subheading">1.3. Sākt apstrādi</h4>
          <p className="review-subtitle">Lai sāktu apstrādi, nospiediet “Paņemt”.</p>
        </>
      )}
      {error && !confirmingTrash && <p className="error" role="alert">{error}</p>}
    </ReviewSection>
  )
}
