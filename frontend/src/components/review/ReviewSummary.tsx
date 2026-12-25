import { useState } from 'react'
import type { Review } from '../../api/types'
import { reviewStatusLabels, reviewTypeLabels } from '../../review/statuses'
import lockedIcon from '../../assets/icons/lock.svg'
import unlockedIcon from '../../assets/icons/lock-open.svg'
import { Icon } from '../shared/Icon'
import { ReviewHistory } from './ReviewHistory'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { EditButton } from '../shared/EditButton'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import * as reviewsApi from '../../api/reviews'
import { useRefreshReview } from '../../api/queryClient'

type Props = {
  review: Review
}

export function ReviewSummary({ review }: Props) {
  const refreshReview = useRefreshReview(review.id)
  const [changingAssignment, setChangingAssignment] = useState(false)
  const [assignmentError, setAssignmentError] = useState('')
  const [changingLock, setChangingLock] = useState(false)
  const [lockConfirmation, setLockConfirmation] = useState<boolean | null>(null)
  const [lockError, setLockError] = useState('')
  const [editingTitle, setEditingTitle] = useState(false)
  const [editedTitle, setEditedTitle] = useState('')
  const [savingTitle, setSavingTitle] = useState(false)
  const [titleError, setTitleError] = useState('')
  const reviewInProgress = review.status === 'IN_PROGRESS'

  const lockLabel = review.editingLocked ? 'Atslēgt perēkli' : 'Aizslēgt perēkli'

  async function handleAssignmentChange(change: (reviewId: string) => Promise<Review>) {
    if (changingAssignment || changingLock) {
      return
    }
    setAssignmentError('')
    setChangingAssignment(true)
    try {
      await change(review.id)
      await refreshReview()
    } catch (cause) {
      setAssignmentError(errorMessage(cause, 'Neizdevās mainīt apstrādi.'))
    } finally {
      setChangingAssignment(false)
    }
  }

  async function handleLockChange() {
    if (lockConfirmation === null || changingLock) return

    setLockError('')
    setChangingLock(true)
    try {
      await reviewsApi.changeReviewLock(review.id, lockConfirmation)
      await refreshReview()
      setLockConfirmation(null)
    } catch (cause) {
      setLockError(errorMessage(cause, 'Neizdevās mainīt piekļuvi perēklim.'))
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
      await reviewsApi.updateReviewTitle(review.id, correctedTitle)
      await refreshReview()
      setEditingTitle(false)
    } catch (cause) {
      setTitleError(errorMessage(cause, 'Neizdevās labot nosaukumu.'))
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
        <span className="muted">{reviewStatusLabels[review.status]}</span>
      </div>
      <div className="review-heading">
        <h2 className="suggestion-title">{review.reviewedTerm}</h2>
        {can(review, 'RENAME') && (
          <EditButton label="Labot perēkļa nosaukumu" onClick={openTitleEditor} />
        )}
        {can(review, 'CHANGE_LOCK') && <button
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
      {(reviewInProgress || can(review, 'TAKE')) && (
        <div className="review-assignment">
          {reviewInProgress && <div>{review.assignee
            ? <>Perēkli paņēma apstrādē <strong>{review.assignee}</strong></>
            : 'Perēkli neviens nav paņēmis apstrādē'}</div>}
          {can(review, 'RELEASE') ? (
            <button
              className="text-action"
              type="button"
              disabled={changingAssignment || changingLock}
              title="Atteikties no apstrādes"
              aria-label="Atteikties no apstrādes"
              onClick={() => handleAssignmentChange(reviewsApi.release)}
            >
              Atteikties
            </button>
          ) : can(review, 'TAKE') && (
            <button
              className="text-action"
              type="button"
              disabled={changingAssignment}
              title="Paņemt apstrādē"
              aria-label="Paņemt apstrādē"
              onClick={() => handleAssignmentChange(reviewsApi.take)}
            >
              Paņemt
            </button>
          )}
          {review.editingLocked && !can(review, 'CHANGE_LOCK') && <p className="muted">Labot var tikai atbildīgais.</p>}
        </div>
      )}
      {review.type !== 'UNKNOWN' && <div className="review-summary-type">{reviewTypeLabels[review.type]}</div>}
      {assignmentError && <p className="error" role="alert">{assignmentError}</p>}
      <ReviewHistory review={review} />
      {lockConfirmation !== null && (
        <ConfirmationDialog
          title={lockConfirmation ? 'Aizslēgt perēkli' : 'Atslēgt perēkli'}
          message={lockConfirmation
            ? 'Perēkli varēsiet labot tikai jūs.'
            : 'Perēkli varēs labot arī citi valodnieki.'}
          error={lockError}
          busy={changingLock}
          onConfirm={handleLockChange}
          onCancel={() => setLockConfirmation(null)}
        />
      )}
      {editingTitle && (
        <ConfirmationDialog
          title="Labot perēkļa nosaukumu"
          message="Mainīsies tikai perēkļa nosaukums."
          error={titleError}
          busy={savingTitle}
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
