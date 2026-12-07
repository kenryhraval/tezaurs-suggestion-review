import { useState } from 'react'
import type { Review, TezaursEntryCandidate } from '../../api/types'
import { tezaursEntryUrl } from '../../config/tezaurs'
import { reviewStatusLabels, reviewTypeLabels } from '../../review/statuses'
import lockedIcon from '../../assets/icons/lock.svg'
import unlockedIcon from '../../assets/icons/lock-open.svg'
import { Icon } from '../shared/Icon'
import { ReviewHistory } from './ReviewHistory'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { EditButton } from '../shared/EditButton'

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
  const [lockConfirmation, setLockConfirmation] = useState<boolean | null>(null)
  const [lockError, setLockError] = useState('')
  const [editingTitle, setEditingTitle] = useState(false)
  const [editedTitle, setEditedTitle] = useState('')
  const [savingTitle, setSavingTitle] = useState(false)
  const [titleError, setTitleError] = useState('')
  const status = review.status
  const reviewInProgress = status === 'IN_PROGRESS'
  const canTakeForReview = review.availableStatusActions.includes('IN_PROGRESS')
  const canRelease = reviewInProgress && review.availableStatusActions.includes('READY_FOR_REVIEW')

  const isAssignee = reviewInProgress && username !== null && review.assignee === username
  const lockLabel = review.editingLocked ? 'Atslēgt perēkli' : 'Aizslēgt perēkli'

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

  async function handleLockChange() {
    if (lockConfirmation === null || changingLock) return

    setLockError('')
    setChangingLock(true)
    try {
      await onLockChange(lockConfirmation)
      setLockConfirmation(null)
    } catch (cause) {
      setLockError(cause instanceof Error ? cause.message : 'Neizdevās mainīt piekļuvi perēklim.')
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
        {isAssignee && <button
          type="button"
          className="icon-button review-lock-control"
          aria-pressed={review.editingLocked}
          aria-haspopup="dialog"
          aria-label={lockLabel}
          title={lockLabel}
          disabled={changingAssignment || changingLock}
          onClick={() => {
            setLockError('')
            setLockConfirmation(!review.editingLocked)
          }}
        >
          <Icon src={review.editingLocked ? lockedIcon : unlockedIcon} />
        </button>}
      </div>
      {review.type !== 'UNKNOWN' && <div className="review-summary-type">
        {review.type === 'SENSE' && matchedEntry
          ? <a href={tezaursEntryUrl(matchedEntry.humanKey)} target="_blank" rel="noreferrer"
              aria-label={`Nozīme. Atvērt šķirkli “${matchedEntry.heading}” Tēzaurā jaunā cilnē`}>
              {reviewTypeLabels.SENSE}
            </a>
          : reviewTypeLabels[review.type]}
      </div>}
      {(reviewInProgress || canTakeForReview) && (
        <div className="review-assignment">
          {reviewInProgress && <div>{review.assignee
            ? <>Perēkli paņēma apstrādē <strong>{review.assignee}</strong></>
            : 'Perēkli neviens nav paņēmis apstrādē'}</div>}
          {canRelease ? (
            <button
              className="text-action"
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
              className="text-action"
              type="button"
              disabled={changingAssignment}
              title="Paņemt apstrādē"
              aria-label="Paņemt apstrādē"
              onClick={() => handleAssignmentChange('IN_PROGRESS')}
            >
              Paņemt
            </button>
          )}
          {review.editingLocked && !isAssignee && <p className="muted">Labot var tikai atbildīgais.</p>}
        </div>
      )}
      {assignmentError && <p className="error" role="alert">{assignmentError}</p>}
      <ReviewHistory review={review} revision={historyRevision} />
      {lockConfirmation !== null && (
        <ConfirmationDialog
          title={lockConfirmation ? 'Aizslēgt perēkli' : 'Atslēgt perēkli'}
          message={lockConfirmation
            ? 'Perēkli varēsiet labot tikai jūs.'
            : 'Perēkli varēs labot arī citi redaktori.'}
          busy={changingLock}
          error={lockError}
          onConfirm={handleLockChange}
          onCancel={() => setLockConfirmation(null)}
        />
      )}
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
