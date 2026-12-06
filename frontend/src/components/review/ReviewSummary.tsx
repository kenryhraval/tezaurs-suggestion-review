import { useState, type ReactNode } from 'react'
import type { Review, TezaursEntryCandidate } from '../../api/types'
import { reviewTypeLabels, reviewStatusLabels } from '../../review/statuses'
import { ReviewHistory } from './ReviewHistory'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { EditButton } from '../shared/EditButton'
import { TezaursEntryLink } from '../tezaurs/TezaursEntryLink'

type Props = {
  review: Review
  matchedEntry: TezaursEntryCandidate | null
  historyRevision: number
  username: string | null
  changingAssignment: boolean
  editable: boolean
  onStatusChange: (status: 'IN_PROGRESS' | 'READY_FOR_REVIEW') => Promise<Review>
  onTitleChange: (title: string) => Promise<void>
  onLockChange: (locked: boolean) => Promise<void>
}

export function ReviewSummary({
  review, matchedEntry, historyRevision, username, changingAssignment, editable, onStatusChange, onTitleChange, onLockChange,
}: Props) {
  const [assignmentError, setAssignmentError] = useState('')
  const [changingLock, setChangingLock] = useState(false)
  const [editingTitle, setEditingTitle] = useState(false)
  const [editedTitle, setEditedTitle] = useState('')
  const [savingTitle, setSavingTitle] = useState(false)
  const [titleError, setTitleError] = useState('')
  const status = review.status
  const reviewInProgress = status === 'IN_PROGRESS'
  const canTakeForReview = review.availableStatusActions.includes('IN_PROGRESS')
  const canRelease = reviewInProgress && review.availableStatusActions.includes('READY_FOR_REVIEW')

  const isAssignee = reviewInProgress && username !== null && review.assignee === username

  async function handleAssignmentChange(nextStatus: 'IN_PROGRESS' | 'READY_FOR_REVIEW') {
    if (changingAssignment || changingLock) {
      return
    }
    setAssignmentError('')
    try {
      await onStatusChange(nextStatus)
    } catch (cause) {
      setAssignmentError(cause instanceof Error ? cause.message : 'Neizdevās mainīt apstrādi.')
    }
  }

  async function handleLockChange(locked: boolean) {
    setAssignmentError('')
    setChangingLock(true)
    try {
      await onLockChange(locked)
    } catch (cause) {
      setAssignmentError(cause instanceof Error ? cause.message : 'Neizdevās mainīt piekļuvi perēklim.')
    } finally {
      setChangingLock(false)
    }
  }

  async function handleSaveTitle() {
    if (savingTitle) {
      return
    }
    const correctedTitle = editedTitle.trim()
    if (!correctedTitle) {
      setTitleError('Ievadiet nosaukumu.')
      return
    }
    setSavingTitle(true)
    setTitleError('')
    try {
      await onTitleChange(correctedTitle)
      setEditingTitle(false)
    } catch (cause) {
      setTitleError(cause instanceof Error ? cause.message : 'Neizdevās labot nosaukumu.')
    } finally {
      setSavingTitle(false)
    }
  }

  function openTitleEditor() {
    setEditedTitle(review.reviewedTerm)
    setTitleError('')
    setEditingTitle(true)
  }

  let statusInfo: ReactNode = null
  if (status !== 'NEW') {
    if (status === 'READY_FOR_REVIEW' || (reviewInProgress && !review.assignee)) {
      statusInfo = 'Perēkli neviens nav paņēmis apstrādē'
    } else if (reviewInProgress) {
      statusInfo = <>Perēkli paņēma apstrādē <strong>{review.assignee}</strong></>
    } else if (review.assignee) {
      statusInfo = <>Atbildīgais redaktors <strong>{review.assignee}</strong></>
    } else if (review.lastStatusChangedBy) {
      statusInfo = <>Stāvokļa maiņu veica lietotājs <strong>{review.lastStatusChangedBy}</strong></>
    }
  }

  return (
    <aside id="review-summary" className="review-summary" aria-label="Perēkļa informācija" tabIndex={-1}>
      <div className="review-summary-meta">
        <span className="muted">{reviewStatusLabels[status]}</span>
      </div>
      <div className="review-heading">
        <h2 className="suggestion-title">{review.reviewedTerm}</h2>
        {editable && (
          <EditButton label="Labot perēkļa nosaukumu" onClick={openTitleEditor} />
        )}
      </div>
      {(statusInfo || canTakeForReview) && (
        <div className="review-assignment">
          {statusInfo && <div>{statusInfo}</div>}
          {canRelease ? (
            <button
              className="review-assignment-action"
              type="button"
              disabled={changingAssignment || changingLock}
              title="Atteikties no apstrādes"
              aria-label="Atteikties no apstrādes"
              onClick={() => handleAssignmentChange('READY_FOR_REVIEW')}
            >
              Atteikties
            </button>
          ) : canTakeForReview && (
            <button
              className="review-assignment-action"
              type="button"
              disabled={changingAssignment}
              title="Paņemt apstrādē"
              aria-label="Paņemt apstrādē"
              onClick={() => handleAssignmentChange('IN_PROGRESS')}
            >
              Paņemt
            </button>
          )}
          {isAssignee && (
            <label>
              <input
                type="checkbox"
                checked={review.editingLocked}
                disabled={changingAssignment || changingLock}
                onChange={(event) => void handleLockChange(event.target.checked)}
              />
              {' '}Atļaut labot tikai man
            </label>
          )}
          {review.editingLocked && !isAssignee && <p className="muted">Labot var tikai atbildīgais.</p>}
        </div>
      )}
      {assignmentError && <p className="error" role="alert">{assignmentError}</p>}
      {review.type !== 'UNKNOWN' && <div className="review-summary-type">
        {reviewTypeLabels[review.type]}
        {matchedEntry && matchedEntry.id === review.matchedEntryId && <div>
          {matchedEntry.heading} <TezaursEntryLink humanKey={matchedEntry.humanKey} />
        </div>}
      </div>}
      <ReviewHistory review={review} revision={historyRevision} />
      {editingTitle && (
        <ConfirmationDialog
          title="Labot perēkļa nosaukumu"
          message="Mainīsies tikai perēkļa nosaukums."
          busy={savingTitle}
          error={titleError}
          onConfirm={() => handleSaveTitle()}
          onCancel={() => setEditingTitle(false)}
        >
          <label>
            Nosaukums
            <input
              className="form-control form-control-sm"
              value={editedTitle}
              onChange={(event) => setEditedTitle(event.target.value)}
              disabled={savingTitle}
              required
            />
          </label>
        </ConfirmationDialog>
      )}
    </aside>
  )
}
