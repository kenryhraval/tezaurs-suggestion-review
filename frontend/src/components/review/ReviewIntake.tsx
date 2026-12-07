import { useState, type ReactNode } from 'react'
import type { Review, ReviewStatus } from '../../api/types'
import { reviewStatusLabels } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ReviewMergeSearch } from './ReviewMergeSearch'

const intakeChoices: ReviewStatus[] = ['READY_FOR_REVIEW', 'GARBAGE']

type Props = {
  suggestions: ReactNode
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
  onStatusChange: (status: ReviewStatus) => Promise<Review>
  review: Review
  onMerge?: (sourceIds: string[]) => Promise<void>
}

export function ReviewIntake({ onStatusChange, review, onMerge, suggestions, expanded, onExpandedChange }: Props) {
  const { status, availableStatusActions } = review
  const warnAboutWork = status !== 'NEW' || review.type !== 'UNKNOWN' || review.stage !== 'CHECKING_TEZAURS'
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
        <p id="intake-question" className="review-subtitle">Vai ieteikumu virzīt izskatīšanai?</p>
        <fieldset className="review-controls" aria-labelledby="intake-question">
          <div className="intake-choices">
            {intakeChoices.map((value) => (
              <button
                key={value}
                data-tone={value === 'READY_FOR_REVIEW' ? 'positive' : 'negative'}
                type="button"
                aria-pressed={selectedStatus === value}
                disabled={saving || value === selectedStatus || !availableStatusActions.includes(value)}
                onClick={() => handleStatusSelection(value)}
              >
                {reviewStatusLabels[value]}
              </button>
            ))}
          </div>
        </fieldset>
        <div className="intake-merge">
          <h4 className="review-subheading">1.2. Pievienot citus perēkļus</h4>
          <ReviewMergeSearch key={review.reviewedTerm} review={review} onMerge={status === 'COMPLETED' ? undefined : onMerge} />
        </div>
        {status === 'READY_FOR_REVIEW' && availableStatusActions.includes('IN_PROGRESS') && (
          <>
            <h4 className="review-subheading">1.3. Sākt apstrādi</h4>
            <p className="review-subtitle">Lai sāktu apstrādi, nospiediet “Paņemt”.</p>
          </>
        )}
      </details>
      {error && !confirmingTrash && <p className="error" role="alert">{error}</p>}
      {confirmingTrash && (
        <ConfirmationDialog
          title="Pārvietot uz atkritumiem"
          message={warnAboutWork
            ? 'Saglabātie piemēri, nozīmes un melnraksts tiks neatgriezeniski dzēsti. Iesniegtie ieteikumi paliks. Perēkli vairs nevarēs atjaunot.'
            : 'Perēklis tiks atzīmēts kā “Atkritums”, un to vairs nevarēs atjaunot.'}
          destructive={warnAboutWork}
          busy={saving}
          error={error}
          onConfirm={() => saveReviewStatus('GARBAGE')}
          onCancel={() => setConfirmingTrash(false)}
        />
      )}
    </section>
  )
}
