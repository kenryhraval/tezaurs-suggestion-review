import { useState } from 'react'
import type { Review } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'

type CompletionStatus = 'NEEDS_EXPERT' | 'COMPLETED'

type Props = {
  sectionNumber: string
  completionNote: string | null
  status: Review['status']
  availableStatusActions: Review['availableStatusActions']
  busy: boolean
  onStatusChange: (status: CompletionStatus, completionNote: string) => Promise<Review>
}

export function ReviewCompletion({ sectionNumber, completionNote, status, availableStatusActions, busy, onStatusChange }: Props) {
  const [statusAwaitingConfirmation, setStatusAwaitingConfirmation] = useState<CompletionStatus | null>(null)
  const [note, setNote] = useState(completionNote ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const isBusy = busy || saving
  const selectedStatus = statusAwaitingConfirmation ?? status

  function requestStatusChange(nextStatus: CompletionStatus) {
    setError('')
    setStatusAwaitingConfirmation(nextStatus)
  }

  function handleCancel() {
    setStatusAwaitingConfirmation(null)
    setError('')
  }

  async function handleConfirm() {
    if (!statusAwaitingConfirmation || isBusy) {
      return
    }
    setSaving(true)
    setError('')
    try {
      await onStatusChange(statusAwaitingConfirmation, note)
      setStatusAwaitingConfirmation(null)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt stāvokli.')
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
          disabled={isBusy || availableStatusActions.length === 0}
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
          disabled={isBusy || !availableStatusActions.includes('COMPLETED')}
          onClick={() => requestStatusChange('COMPLETED')}
        >Nē, nevajag</button>
        <button
          data-tone="negative"
          aria-pressed={selectedStatus === 'NEEDS_EXPERT'}
          type="button"
          disabled={isBusy || !availableStatusActions.includes('NEEDS_EXPERT')}
          onClick={() => requestStatusChange('NEEDS_EXPERT')}
        >Jā, vajag</button>
      </div>
      {statusAwaitingConfirmation && <ConfirmationDialog
        message={statusAwaitingConfirmation === 'NEEDS_EXPERT'
          ? 'Perēklis pāries stāvoklī “Vajag ekspertu”. Saglabātais melnraksts paliks pieejams.'
          : 'Perēklis tiks pabeigts un atzīmēts kā “Gatavs”.'}
        busy={isBusy}
        error={error}
        onConfirm={handleConfirm}
        onCancel={handleCancel}
      />}
    </>
  )
}
