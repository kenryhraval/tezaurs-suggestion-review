import { useState, type FormEvent } from 'react'
import { deleteExamplesBySource, deleteExample, saveExample, selectCorpusExamples } from '../../api/client'
import type { Review, SaveExample, SelectCorpusExamples, UsageDecision } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { CorpusSearch } from './CorpusSearch'
import { EditDialog } from '../shared/EditDialog'

type Props = {
  review: Review
  hasSavedExamples: boolean
  examplesVersion: number
  onExamplesChanged: () => void
  defaultOpen: boolean
  readOnly: boolean
  onSaveDecision: (decision: UsageDecision) => Promise<void>
}

const decisionLabels: Record<UsageDecision, string> = {
  USED: 'Lietojums atzīts',
  NOT_CONFIRMED: 'Trūkst datu',
  INVENTED: 'Izdomāts vārds',
}

export function UsageCheck({ review, hasSavedExamples, examplesVersion, onSaveDecision, onExamplesChanged,
  defaultOpen, readOnly }: Props) {
  const [expandedByUser, setExpanded] = useState(defaultOpen)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [addingSource, setAddingSource] = useState(false)
  const [decisionDropdownOpen, setDecisionDropdownOpen] = useState(false)
  const [pendingDecision, setPendingDecision] = useState<UsageDecision | null>(null)
  const editable = !readOnly
  const needsUsageDecision = review.type === 'ENTRY'
  const usageDecision = review.usageDecision ?? null
  const canCollapse = readOnly || !needsUsageDecision || usageDecision !== null
  const expanded = expandedByUser || !canCollapse
  const decided = needsUsageDecision ? usageDecision !== null : hasSavedExamples

  async function addExample(request: SaveExample) {
    setSaving(true)
    setError('')
    try {
      await saveExample(review.id, request)
      onExamplesChanged()
    } finally {
      setSaving(false)
    }
  }

  async function addExternalExample(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setError('')
    try {
      await addExample({
        source: 'EXTERNAL',
        corpus: null,
        tokenNumber: null,
        query: review.reviewedTerm,
        citation: String(data.get('citation')),
        url: String(data.get('url')),
        reference: null,
        note: null,
      })
      setAddingSource(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās saglabāt avotu.')
    }
  }

  async function saveCorpusExamples(selection: SelectCorpusExamples) {
    setSaving(true)
    setError('')
    try {
      await selectCorpusExamples(review.id, selection)
      onExamplesChanged()
    } finally {
      setSaving(false)
    }
  }

  async function saveDecision(decision: UsageDecision) {
    if (readOnly || saving) {
      return
    }
    setSaving(true)
    setError('')
    try {
      await onSaveDecision(decision)
      setPendingDecision(null)
      setExpanded(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās saglabāt izvēli.')
    } finally {
      setSaving(false)
    }
  }

  function chooseDecision(decision: UsageDecision) {
    setDecisionDropdownOpen(false)
    setError('')
    if (decision === 'USED') {
      saveDecision(decision)
    } else {
      setPendingDecision(decision)
    }
  }

  async function removeExample(exampleId: string) {
    setSaving(true)
    setError('')
    try {
      await deleteExample(review.id, exampleId)
      onExamplesChanged()
    } finally {
      setSaving(false)
    }
  }

  async function removeExamplesBySource(corpus: string | null) {
    setSaving(true)
    setError('')
    try {
      await deleteExamplesBySource(review.id, corpus)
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
      <details open={expanded} onToggle={(event) => setExpanded(event.currentTarget.open)}>
        <summary className={!expanded && decided ? 'section-title confirmed' : 'section-title'}
          aria-disabled={!canCollapse} onClick={(event) => {
            if (!canCollapse) event.preventDefault()
          }}>
          3. {needsUsageDecision ? 'Lietojuma pārbaude' : 'Piemēru atlase'}
        </summary>
        <CorpusSearch reviewId={review.id} editable={editable}
          examplesVersion={examplesVersion} saving={saving}
          onSaveExample={addExample} onSaveCorpusExamples={saveCorpusExamples}
          onRemoveExample={removeExample} onRemoveExamplesBySource={removeExamplesBySource}
          onAddSource={openSourceForm} />
        {error && !addingSource && !pendingDecision && (
          <p className="error" role="alert">{error}</p>
        )}
        {review.usageNote && <p>{review.usageNote}</p>}
        {needsUsageDecision && <>
        <p><strong>Vai atzīstat, ka vārdu lieto?</strong></p>
        <div className="tezaurs-dropdown" onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget)) {
            setDecisionDropdownOpen(false)
          }
        }} onKeyDown={(event) => {
          if (event.key === 'Escape') setDecisionDropdownOpen(false)
        }}>
          <div className="tezaurs-dropdown-control">
            <button className="tezaurs-dropdown-toggle" type="button" aria-expanded={decisionDropdownOpen}
              aria-label="Lietojuma izvērtējums" disabled={readOnly || saving}
              onClick={() => setDecisionDropdownOpen(!decisionDropdownOpen)}>
              <span className="tezaurs-option-label">{usageDecision === null ? 'Nav izvēlēts' : decisionLabels[usageDecision]}</span>
              <span aria-hidden="true">▾</span>
            </button>
          </div>
          {decisionDropdownOpen && <div className="tezaurs-dropdown-menu">
            <div className="tezaurs-dropdown-options">
              <button type="button" disabled>Nav izvēlēts</button>
              <button type="button" onClick={() => chooseDecision('USED')}>{decisionLabels.USED}</button>
              <button type="button" onClick={() => chooseDecision('NOT_CONFIRMED')}>{decisionLabels.NOT_CONFIRMED}</button>
              <button type="button" onClick={() => chooseDecision('INVENTED')}>{decisionLabels.INVENTED}</button>
            </div>
          </div>}
        </div>
        </>}
      </details>
      {pendingDecision && <ConfirmationDialog busy={saving} error={error}
        message={pendingDecision === 'NOT_CONFIRMED'
          ? 'Perēklis tiks atlikts stāvoklī “Trūkst datu”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'
          : 'Vārds tiks atzīmēts kā izdomāts, un perēklis pāries stāvoklī “Izdoma”. Lai turpinātu darbu, tas būs jāpaņem apstrādē.'}
        onConfirm={() => saveDecision(pendingDecision)}
        onCancel={() => {
          setPendingDecision(null)
          setError('')
        }} />}
      {addingSource && <EditDialog title="Pievienot citu avotu" busy={saving} error={error} wide={false}
        onSubmit={(event) => addExternalExample(event)}
        onCancel={closeSourceForm}>
        <label>Avota saite<input className="form-control form-control-sm" autoFocus name="url" type="url" required maxLength={4000} disabled={saving} /></label>
        <label>Citāts<textarea className="form-control form-control-sm" name="citation" required maxLength={10000} rows={3} disabled={saving} /></label>
      </EditDialog>}
    </section>
  )
}
