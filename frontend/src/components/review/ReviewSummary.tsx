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
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  review: Review
}

export function ReviewSummary({ review }: Props) {
  const [lockConfirmation, setLockConfirmation] = useState<boolean | null>(null)
  const [editingTitle, setEditingTitle] = useState(false)
  const [editedTitle, setEditedTitle] = useState('')
  const [titleInputError, setTitleInputError] = useState('')

  const take = useReviewMutation(review.id, () => reviewsApi.take(review.id))
  const release = useReviewMutation(review.id, () => reviewsApi.release(review.id))
  const changeLock = useReviewMutation(review.id, (locked: boolean) => reviewsApi.changeReviewLock(review.id, locked))
  const saveTitle = useReviewMutation(review.id, (title: string) => reviewsApi.updateReviewTitle(review.id, title))

  // Taking, releasing and locking change the same buttons; only one runs at a time
  const changingAccess = take.isPending || release.isPending || changeLock.isPending
  const reviewInProgress = review.status === 'IN_PROGRESS'
  const lockLabel = review.editingLocked ? 'Atslēgt perēkli' : 'Aizslēgt perēkli'

  function handleLockChange() {
    if (lockConfirmation === null) return
    changeLock.mutate(lockConfirmation, { onSuccess: () => setLockConfirmation(null) })
  }

  function handleSaveTitle() {
    const correctedTitle = editedTitle.trim()
    if (!correctedTitle) {
      setTitleInputError('Ievadiet nosaukumu.')
      return
    }
    setTitleInputError('')
    saveTitle.mutate(correctedTitle, { onSuccess: () => setEditingTitle(false) })
  }

  function openTitleEditor() {
    setEditedTitle(review.reviewedTerm)
    setTitleInputError('')
    saveTitle.reset()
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
          disabled={changingAccess}
          onClick={() => {
            changeLock.reset()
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
              disabled={changingAccess}
              title="Atteikties no apstrādes"
              aria-label="Atteikties no apstrādes"
              onClick={() => release.mutate()}
            >
              Atteikties
            </button>
          ) : can(review, 'TAKE') && (
            <button
              className="text-action"
              type="button"
              disabled={changingAccess}
              title="Paņemt apstrādē"
              aria-label="Paņemt apstrādē"
              onClick={() => take.mutate()}
            >
              Paņemt
            </button>
          )}
          {review.editingLocked && !can(review, 'CHANGE_LOCK') && <p className="muted">Labot var tikai atbildīgais.</p>}
        </div>
      )}
      {review.type !== 'UNKNOWN' && <div className="review-summary-type">{reviewTypeLabels[review.type]}</div>}
      {(take.error || release.error) && <p className="error" role="alert">{errorMessage(take.error ?? release.error)}</p>}
      <ReviewHistory review={review} />
      {lockConfirmation !== null && (
        <ConfirmationDialog
          title={lockConfirmation ? 'Aizslēgt perēkli' : 'Atslēgt perēkli'}
          message={lockConfirmation
            ? 'Perēkli varēsiet labot tikai jūs.'
            : 'Perēkli varēs labot arī citi valodnieki.'}
          error={errorMessage(changeLock.error)}
          busy={changeLock.isPending}
          onConfirm={handleLockChange}
          onCancel={() => setLockConfirmation(null)}
        />
      )}
      {editingTitle && (
        <ConfirmationDialog
          title="Labot perēkļa nosaukumu"
          message="Mainīsies tikai perēkļa nosaukums."
          error={titleInputError || errorMessage(saveTitle.error)}
          busy={saveTitle.isPending}
          onConfirm={() => handleSaveTitle()}
          onCancel={() => setEditingTitle(false)}
        >
          <label>
            Nosaukums
            <input
              className="form-control form-control-sm"
              value={editedTitle}
              onChange={(event) => setEditedTitle(event.target.value)}
              disabled={saveTitle.isPending}
              required
            />
          </label>
        </ConfirmationDialog>
      )}
    </aside>
  )
}
