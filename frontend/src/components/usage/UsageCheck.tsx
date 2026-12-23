import { useState, type FormEvent } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import * as examplesApi from '../../api/examples'
import type { Review, SaveExample, SelectCorpusExamples, Sense, UsageDecision } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { CorpusSearch } from './CorpusSearch'
import { EditDialog } from '../shared/EditDialog'

type Props = {
  review: Review
  senses: Sense[]
  senseLoadState?: 'loading' | 'error'
  examplesVersion: number
  onExamplesChanged: () => void
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
  readOnly: boolean
  canDecide: boolean
  onSaveDecision: (decision: UsageDecision) => Promise<void>
}

export function UsageCheck({ review, senses, senseLoadState, examplesVersion, onSaveDecision, onExamplesChanged,
  expanded, onExpandedChange, readOnly, canDecide }: Props) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [addingSource, setAddingSource] = useState(false)
  const [pendingDecision, setPendingDecision] = useState<UsageDecision | null>(null)
  const editable = !readOnly
  const usageDecision = review.usageDecision ?? null

  async function handleSaveExample(request: SaveExample) {
    setSaving(true)
    setError('')
    try {
      await examplesApi.saveExample(review.id, request)
      onExamplesChanged()
    } finally {
      setSaving(false)
    }
  }

  async function handleSaveExternalExample(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setError('')
    try {
      await handleSaveExample({
        source: 'EXTERNAL',
        corpus: null,
        tokenNumber: null,
        query: review.reviewedTerm,
        citation: String(data.get('citation')),
        url: String(data.get('url')),
        reference: null,
      })
      setAddingSource(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās saglabāt avotu.')
    }
  }

  async function handleSaveCorpusExamples(selection: SelectCorpusExamples) {
    setSaving(true)
    setError('')
    try {
      await examplesApi.saveCorpusExamples(review.id, selection)
      onExamplesChanged()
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
      await onSaveDecision(decision)
      setPendingDecision(null)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās saglabāt izvēli.')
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

  async function handleDeleteExample(exampleId: string) {
    setSaving(true)
    setError('')
    try {
      await examplesApi.deleteExample(review.id, exampleId)
      onExamplesChanged()
    } finally {
      setSaving(false)
    }
  }

  async function handleDeleteExamplesBySource(corpus: string | null) {
    setSaving(true)
    setError('')
    try {
      await examplesApi.deleteExamplesBySource(review.id, corpus)
      onExamplesChanged()
    } finally {
      setSaving(false)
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

  return (
    <section className={`usage-check review-section${expanded ? ' is-open' : ''}`}>
      <details open={expanded} onToggle={(event) => onExpandedChange(event.currentTarget.open)}>
        <summary
          className="section-title"
        >
          3. Lietojuma pārbaude <Icon src={chevronDown} />
        </summary>
        <h4 className="review-subheading">3.1. Piemēru meklēšana</h4>
        <CorpusSearch
          key={review.reviewedTerm}
          reviewId={review.id}
          initialQuery={review.reviewedTerm}
          senses={senses}
          senseLoadState={senseLoadState}
          editable={editable}
          examplesVersion={examplesVersion}
          onExamplesChanged={onExamplesChanged}
          saving={saving}
          onSaveExample={handleSaveExample}
          onSaveCorpusExamples={handleSaveCorpusExamples}
          onRemoveExample={handleDeleteExample}
          onRemoveExamplesBySource={handleDeleteExamplesBySource}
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
      </details>
      {pendingDecision && <ConfirmationDialog
        busy={saving}
        error={error}
        message={pendingDecision === 'NOT_CONFIRMED'
          ? 'Perēklis tiks atlikts stāvoklī “Trūkst datu”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'
          : 'Perēklis pāries stāvoklī “Izdoma”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'}
        onConfirm={() => saveUsageDecision(pendingDecision)}
        onCancel={() => {
          setPendingDecision(null)
          setError('')
        }}
      />}
      {addingSource && <EditDialog
        title="Pievienot citu avotu"
        busy={saving}
        error={error}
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
    </section>
  )
}
