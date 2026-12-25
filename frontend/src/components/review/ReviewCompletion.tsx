import { useState } from 'react'
import type { CompletionStatus, Review } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import * as reviewsApi from '../../api/reviews'
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  review: Review
  sectionNumber: string
}

export function ReviewCompletion({ review, sectionNumber }: Props) {
  const [statusAwaitingConfirmation, setStatusAwaitingConfirmation] = useState<CompletionStatus | null>(null)
  const [note, setNote] = useState(review.completionNote ?? '')

  const complete = useReviewMutation(review.id, (status: CompletionStatus) =>
    reviewsApi.completeReview(review.id, status, note))

  const selectedStatus = statusAwaitingConfirmation ?? review.status

  function requestStatusChange(nextStatus: CompletionStatus) {
    complete.reset()
    setStatusAwaitingConfirmation(nextStatus)
  }

  function handleConfirm() {
    if (!statusAwaitingConfirmation) return
    complete.mutate(statusAwaitingConfirmation, { onSuccess: () => setStatusAwaitingConfirmation(null) })
  }

  return (
    <>
      <h4 className="review-subheading">{sectionNumber} Darba pabeigšana</h4>
      <label className="completion-note">Pamatojums (nav obligāts)
        <textarea
          className="form-control form-control-sm"
          rows={2}
          maxLength={10000}
          disabled={complete.isPending || !can(review, 'COMPLETE')}
          value={note}
          onChange={(event) => setNote(event.target.value)}
        />
      </label>
      <p className="review-subtitle">Vai nepieciešams eksperta apstiprinājums?</p>
      <div className="intake-choices" role="group" aria-label="Vai nepieciešams eksperta apstiprinājums?">
        <button
          data-tone="positive"
          aria-pressed={selectedStatus === 'COMPLETED'}
          type="button"
          disabled={complete.isPending || !can(review, 'COMPLETE')}
          onClick={() => requestStatusChange('COMPLETED')}
        >Nē, nevajag</button>
        <button
          data-tone="negative"
          aria-pressed={selectedStatus === 'NEEDS_EXPERT'}
          type="button"
          disabled={complete.isPending || !can(review, 'COMPLETE')}
          onClick={() => requestStatusChange('NEEDS_EXPERT')}
        >Jā, vajag</button>
      </div>
      {statusAwaitingConfirmation && <ConfirmationDialog
        message={statusAwaitingConfirmation === 'NEEDS_EXPERT'
          ? 'Perēklis pāries stāvoklī “Vajag ekspertu”. Saglabātais melnraksts paliks pieejams.'
          : 'Perēklis tiks pabeigts un atzīmēts kā “Gatavs”.'}
        error={errorMessage(complete.error)}
        busy={complete.isPending}
        onConfirm={handleConfirm}
        onCancel={() => setStatusAwaitingConfirmation(null)}
      />}
    </>
  )
}
