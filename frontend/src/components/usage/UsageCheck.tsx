import { useState, type FormEvent } from 'react'
import * as examplesApi from '../../api/examples'
import type { Review, UsageDecision } from '../../api/types'
import { useReviewMutation } from '../../api/queryClient'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { CorpusSearch } from './CorpusSearch'
import { EditDialog } from '../shared/EditDialog'
import { can } from '../../review/permissions'
import { errorMessage } from '../../api/request'
import { ReviewSection } from '../review/ReviewSection'
import * as reviewsApi from '../../api/reviews'

type Props = {
  review: Review
}

export function UsageCheck({ review }: Props) {
  const [addingSource, setAddingSource] = useState(false)
  const [pendingDecision, setPendingDecision] = useState<UsageDecision | null>(null)

  const saveSource = useReviewMutation(review.id, (source: { citation: string, url: string }) =>
    examplesApi.saveExternalExample(review.id, { ...source, query: review.reviewedTerm }))
  const saveDecision = useReviewMutation(review.id, (decision: UsageDecision) =>
    reviewsApi.recordUsageDecision(review.id, decision))

  const editable = can(review, 'EDIT_EXAMPLES')
  const canDecide = can(review, 'DECIDE_USAGE')
  const usageDecision = review.usageDecision ?? null
  const saving = saveSource.isPending || saveDecision.isPending

  function handleSaveExternalExample(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    saveSource.mutate({ citation: String(data.get('citation')), url: String(data.get('url')) },
      { onSuccess: () => setAddingSource(false) })
  }

  function saveUsageDecision(decision: UsageDecision) {
    if (!canDecide || saving) return
    saveDecision.mutate(decision, { onSuccess: () => setPendingDecision(null) })
  }

  function handleDecisionSelection(decision: UsageDecision) {
    saveDecision.reset()
    if (decision === 'USED') {
      saveUsageDecision(decision)
    } else {
      setPendingDecision(decision)
    }
  }

  function openSourceForm() {
    saveSource.reset()
    setAddingSource(true)
  }

  const dialogs = <>
    {pendingDecision && <ConfirmationDialog
      message={pendingDecision === 'NOT_CONFIRMED'
        ? 'Perēklis tiks atlikts stāvoklī “Trūkst datu”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'
        : 'Perēklis pāries stāvoklī “Izdoma”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'}
      error={errorMessage(saveDecision.error)}
      busy={saving}
      onConfirm={() => saveUsageDecision(pendingDecision)}
      onCancel={() => { setPendingDecision(null); saveDecision.reset() }}
    />}
    {addingSource && <EditDialog
      title="Pievienot citu avotu"
      error={errorMessage(saveSource.error)}
      busy={saving}
      wide={false}
      onSubmit={(event) => handleSaveExternalExample(event)}
      onCancel={() => setAddingSource(false)}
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
        editable={editable}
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
      {saveDecision.error && !pendingDecision && (
        <p className="error" role="alert">{errorMessage(saveDecision.error)}</p>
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
