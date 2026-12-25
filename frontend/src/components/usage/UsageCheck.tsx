import { useState, type FormEvent } from 'react'
import * as examplesApi from '../../api/examples'
import type { Review, Sense, UsageDecision } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { CorpusSearch } from './CorpusSearch'
import { EditDialog } from '../shared/EditDialog'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import { ReviewSection } from '../review/ReviewSection'
import * as reviewsApi from '../../api/reviews'

type Props = {
  review: Review
  senses: Sense[]
  sensesLoading: boolean
  sensesError: string
  examplesVersion: number
  onExamplesChanged: () => void
  onReviewChanged: (review: Review) => void
}

export function UsageCheck({ review, senses, sensesLoading, sensesError, examplesVersion, onExamplesChanged,
  onReviewChanged }: Props) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [addingSource, setAddingSource] = useState(false)
  const [pendingDecision, setPendingDecision] = useState<UsageDecision | null>(null)
  const editable = can(review, 'EDIT_EXAMPLES')
  const canDecide = can(review, 'DECIDE_USAGE')
  const usageDecision = review.usageDecision ?? null

  async function handleSaveExternalExample(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    setSaving(true)
    setError('')
    try {
      await examplesApi.saveExample(review.id, {
        source: 'EXTERNAL',
        corpus: null,
        tokenNumber: null,
        query: review.reviewedTerm,
        citation: String(data.get('citation')),
        url: String(data.get('url')),
        reference: null,
      })
      onExamplesChanged()
      setAddingSource(false)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās saglabāt avotu.'))
    } finally {
      setSaving(false)
    }
  }

  async function saveUsageDecision(decision: UsageDecision) {
    if (!canDecide || saving) {
      return
    }
    setSaving(true)
    setError('')
    try {
      onReviewChanged(await reviewsApi.recordUsageDecision(review.id, decision))
      setPendingDecision(null)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās saglabāt izvēli.'))
    } finally {
      setSaving(false)
    }
  }

  function handleDecisionSelection(decision: UsageDecision) {
    setError('')
    if (decision === 'USED') {
      saveUsageDecision(decision)
    } else {
      setPendingDecision(decision)
    }
  }

  function openSourceForm() {
    setError('')
    setAddingSource(true)
  }

  function closeSourceForm() {
    setAddingSource(false)
    setError('')
  }

  const dialogs = <>
    {pendingDecision && <ConfirmationDialog
      message={pendingDecision === 'NOT_CONFIRMED'
        ? 'Perēklis tiks atlikts stāvoklī “Trūkst datu”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'
        : 'Perēklis pāries stāvoklī “Izdoma”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'}
      error={error}
      busy={saving}
      onConfirm={() => saveUsageDecision(pendingDecision)}
      onCancel={() => {
        setPendingDecision(null)
        setError('')
      }}
    />}
    {addingSource && <EditDialog
      title="Pievienot citu avotu"
      error={error}
      busy={saving}
      wide={false}
      onSubmit={(event) => handleSaveExternalExample(event)}
      onCancel={closeSourceForm}
    >
      <label>Avota saite<input
        className="form-control form-control-sm"
        autoFocus
        name="url"
        type="url"
        required
        maxLength={4000}
        disabled={saving}
      /></label>
      <label>Citāts<textarea
        className="form-control form-control-sm"
        name="citation"
        required
        maxLength={10000}
        rows={3}
        disabled={saving}
      /></label>
    </EditDialog>}
  </>

  return (
    <ReviewSection className="usage-check" title="3. Lietojuma pārbaude" dialogs={dialogs}>
      <h4 className="review-subheading">3.1. Piemēru meklēšana</h4>
      <CorpusSearch
        key={review.reviewedTerm}
        reviewId={review.id}
        initialQuery={review.reviewedTerm}
        senses={senses}
        sensesLoading={sensesLoading}
        sensesError={sensesError}
        examplesVersion={examplesVersion}
        editable={editable}
        onExamplesChanged={onExamplesChanged}
      />
      <div className="corpus-footer">
        <button
          type="button"
          className="text-action"
          disabled={saving || !editable}
          onClick={openSourceForm}
        >
          Pievienot citu avotu
        </button>
      </div>
      {error && !addingSource && !pendingDecision && (
        <p className="error" role="alert">{error}</p>
      )}
      <h4 className="review-subheading">3.2. Lietojuma izvērtējums</h4>
      <p className="review-subtitle">{review.type === 'ENTRY'
        ? 'Vai atzīstat, ka vārdu lieto?'
        : 'Vai atzīstat, ka vārdu lieto šajā nozīmē?'}</p>
      <div className="intake-choices usage-decision-choices" role="group" aria-label="Lietojuma izvērtējums">
        <button type="button" data-tone="positive" aria-pressed={usageDecision === 'USED'}
          disabled={!canDecide || saving} onClick={() => handleDecisionSelection('USED')}>
          Atzīstu
        </button>
        <button type="button" data-tone="warning" aria-pressed={usageDecision === 'NOT_CONFIRMED'}
          disabled={!canDecide || saving} onClick={() => handleDecisionSelection('NOT_CONFIRMED')}>
          Trūkst datu
        </button>
        <button type="button" data-tone="negative" aria-pressed={usageDecision === 'INVENTED'}
          disabled={!canDecide || saving} onClick={() => handleDecisionSelection('INVENTED')}>
          Izdoma
        </button>
      </div>
    </ReviewSection>
  )
}
