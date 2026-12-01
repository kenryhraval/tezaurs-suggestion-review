import { useState, type ReactNode } from 'react'
import type { Review, ReviewStatus } from '../../api/types'
import { reviewStatusLabels, reviewStatusTransitions } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ReviewMergeSearch } from './ReviewMergeSearch'

const intakeChoices: ReviewStatus[] = ['READY_FOR_REVIEW', 'GARBAGE']

type Props = {
  status: ReviewStatus
  suggestions: ReactNode
  canStartProcessing: boolean
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
  readOnly: boolean
  onStatusChange: (status: ReviewStatus) => Promise<Review>
  review: Review | null
  onMerge: (sourceIds: string[]) => Promise<void>
}

export function ReviewIntake({ status, onStatusChange, review, onMerge, suggestions, canStartProcessing,
  expanded, onExpandedChange, readOnly }: Props) {
  const [confirmingTrash, setConfirmingTrash] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  let selectedStatus: ReviewStatus | null = null
  if (status === 'GARBAGE') {
    selectedStatus = 'GARBAGE'
  } else if (status !== 'NEW') {
    selectedStatus = 'READY_FOR_REVIEW'
  }

  function handleStatusSelection(nextStatus: ReviewStatus) {
    if (nextStatus === selectedStatus) {
      return
    }
    setError('')
    if (nextStatus === 'GARBAGE') {
      setConfirmingTrash(true)
    } else {
      saveReviewStatus(nextStatus)
    }
  }

  async function saveReviewStatus(nextStatus: ReviewStatus) {
    if (saving) {
      return
    }
    setSaving(true)
    try {
      await onStatusChange(nextStatus)
      setConfirmingTrash(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt stāvokli.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className={`initial-review review-section${expanded ? ' is-open' : ''}`}>
      <details open={expanded} onToggle={(event) => onExpandedChange(event.currentTarget.open)}>
        <summary
          className="section-title"
        >
          1. Ieteikuma pirmapstrāde
        </summary>
        {suggestions}
        <h4 className="review-subheading">1.1. Pirmais skatiens</h4>
        <p id="intake-question" className="muted">Vai ieteikumu virzīt tālākai izskatīšanai?</p>
        <fieldset className="review-controls" aria-labelledby="intake-question" disabled={readOnly}>
          <div className="intake-choices">
            {intakeChoices.map((value) => (
              <button
                key={value}
                data-tone={value === 'READY_FOR_REVIEW' ? 'positive' : 'negative'}
                type="button"
                aria-pressed={selectedStatus === value}
                disabled={saving || (value !== selectedStatus && !reviewStatusTransitions[status].includes(value))}
                onClick={() => handleStatusSelection(value)}
              >
                {reviewStatusLabels[value]}
              </button>
            ))}
          </div>
        </fieldset>
        {review && status !== 'COMPLETED' && (
          <div className="intake-merge">
            <h4 className="review-subheading">1.2. Pievienot citus perēkļus</h4>
            <ReviewMergeSearch review={review} onMerge={onMerge} />
          </div>
        )}
        {canStartProcessing && (
          <>
            <h4 className="review-subheading">1.3. Sākt apstrādi</h4>
            <p className="muted">Lai sāktu apstrādi, nospiediet "Paņemt"</p>
          </>
        )}
      </details>
      {error && !confirmingTrash && <p className="error" role="alert">{error}</p>}
      {confirmingTrash && (
        <ConfirmationDialog
          message="Ieteikums tiks atzīmēts kā “Atkritums”"
          busy={saving}
          error={error}
          onConfirm={() => saveReviewStatus('GARBAGE')}
          onCancel={() => setConfirmingTrash(false)}
        />
      )}
    </section>
  )
}
