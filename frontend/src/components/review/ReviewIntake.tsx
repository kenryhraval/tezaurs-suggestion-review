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
import { useReviewMutation } from '../../api/queryClient'

// Each choice and the action that must be allowed for it
const intakeChoices: { status: ReviewStatus, action: ReviewAction }[] = [
  { status: 'READY_FOR_REVIEW', action: 'MARK_READY' },
  { status: 'GARBAGE', action: 'DISCARD' },
]

type Props = {
  review: Review
}

export function ReviewIntake({ review }: Props) {
  const [confirmingTrash, setConfirmingTrash] = useState(false)

  const markReady = useReviewMutation(review.id, () => reviewsApi.markReady(review.id))
  const discard = useReviewMutation(review.id, () => reviewsApi.discard(review.id))

  const saving = markReady.isPending || discard.isPending
  const { status } = review
  // make button selected also in other states after READY_FOR_REVIEW
  const selectedStatus = status === 'NEW' ? null
    : status === 'GARBAGE' ? 'GARBAGE'
    : 'READY_FOR_REVIEW'

  function handleStatusSelection(nextStatus: ReviewStatus) {
    if (nextStatus === 'GARBAGE') {
      discard.reset()
      setConfirmingTrash(true)
    } else {
      markReady.mutate()
    }
  }

  const dialogs = <>
    {confirmingTrash && (
      <ConfirmationDialog
        title="Pārvietot uz atkritumiem"
        message="Pārvietojot perēkli uz atkritumiem, viss saglabātais darbs tiks dzēsts."
        error={errorMessage(discard.error)}
        busy={discard.isPending}
        destructive
        onConfirm={() => discard.mutate(undefined, { onSuccess: () => setConfirmingTrash(false) })}
        onCancel={() => setConfirmingTrash(false)}
      />
    )}
  </>

  return (
    <ReviewSection className="initial-review" title="1. Ieteikuma pirmapstrāde" dialogs={dialogs}>
      <SuggestionSourcesList review={review} />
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
        <ReviewMergeSearch key={review.reviewedTerm} review={review} />
      </div>
      {status === 'READY_FOR_REVIEW' && can(review, 'TAKE') && (
        <>
          <h4 className="review-subheading">1.3. Sākt apstrādi</h4>
          <p className="review-subtitle">Lai sāktu apstrādi, nospiediet “Paņemt”.</p>
        </>
      )}
      {markReady.error && <p className="error" role="alert">{errorMessage(markReady.error)}</p>}
    </ReviewSection>
  )
}
