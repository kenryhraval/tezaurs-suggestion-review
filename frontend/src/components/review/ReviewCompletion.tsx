import { useState } from 'react'
import type { CompletionStatus, Review } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import * as reviewsApi from '../../api/reviews'
import { useRefreshReview } from '../../api/queryClient'

type Props = {
  review: Review
  sectionNumber: string
}

export function ReviewCompletion({ review, sectionNumber }: Props) {
  const refreshReview = useRefreshReview(review.id)
  const [statusAwaitingConfirmation, setStatusAwaitingConfirmation] = useState<CompletionStatus | null>(null)
  const [note, setNote] = useState(review.completionNote ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const selectedStatus = statusAwaitingConfirmation ?? review.status

  function requestStatusChange(nextStatus: CompletionStatus) {
    setError('')
    setStatusAwaitingConfirmation(nextStatus)
  }

  function handleCancel() {
    setStatusAwaitingConfirmation(null)
    setError('')
  }

  async function handleConfirm() {
    if (!statusAwaitingConfirmation || saving) {
      return
    }
    setSaving(true)
    setError('')
    try {
      await reviewsApi.completeReview(review.id, statusAwaitingConfirmation, note)
      await refreshReview()
      setStatusAwaitingConfirmation(null)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās mainīt stāvokli.'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <h4 className="review-subheading">{sectionNumber} Darba pabeigšana</h4>
      <label className="completion-note">Pamatojums (nav obligāts)
        <textarea
          className="form-control form-control-sm"
          rows={2}
          maxLength={10000}
          disabled={saving || !can(review, 'COMPLETE')}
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
          disabled={saving || !can(review, 'COMPLETE')}
          onClick={() => requestStatusChange('COMPLETED')}
        >Nē, nevajag</button>
        <button
          data-tone="negative"
          aria-pressed={selectedStatus === 'NEEDS_EXPERT'}
          type="button"
          disabled={saving || !can(review, 'COMPLETE')}
          onClick={() => requestStatusChange('NEEDS_EXPERT')}
        >Jā, vajag</button>
      </div>
      {statusAwaitingConfirmation && <ConfirmationDialog
        message={statusAwaitingConfirmation === 'NEEDS_EXPERT'
          ? 'Perēklis pāries stāvoklī “Vajag ekspertu”. Saglabātais melnraksts paliks pieejams.'
          : 'Perēklis tiks pabeigts un atzīmēts kā “Gatavs”.'}
        error={error}
        busy={saving}
        onConfirm={handleConfirm}
        onCancel={handleCancel}
      />}
    </>
  )
}
