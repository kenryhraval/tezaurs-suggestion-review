import { useEffect, useId, useState, type KeyboardEvent } from 'react'
import * as modelsApi from '../../api/models'
import * as senseResearchApi from '../../api/senseResearch'
import type { Example, ModelOptionResponse, Sense } from '../../api/types'
import { Dialog } from '../shared/Dialog'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { SenseFields } from './SenseFields'
import { SenseExamples } from './SenseExamples'

type DefinitionCatalog = {
  models: ModelOptionResponse[]
  error?: string
}

type Props = {
  reviewId: string
  examplesVersion: number
  exampleCount: number | null
  sense: Sense
  senses: Sense[]
  initialModelId: string
  loading: boolean
  editable: boolean
  onSave: (gloss: string, approved: boolean, parentSenseId: string | null) => Promise<void>
  onDelete: () => Promise<void>
  onMerge: (targetSenseId: string) => Promise<void>
  onUpdateExample: (exampleId: string, senseId: string | null, approved: boolean) => Promise<void>
  onDefinitionGenerated: (sense: Sense) => void
  onClose: () => void
}

export function SenseDialog({
  reviewId, examplesVersion, exampleCount, sense, senses, initialModelId, loading, editable: reviewEditable,
  onSave, onDelete, onMerge, onUpdateExample, onDefinitionGenerated, onClose,
}: Props) {
  const [tab, setTab] = useState<'sense' | 'examples'>('sense')
  const tabsId = useId()
  const [gloss, setGloss] = useState(sense.gloss)
  const generatedDefinition = sense.generatedDefinition
  const [parentSenseId, setParentSenseId] = useState(sense.parentSenseId ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [confirmingDeletion, setConfirmingDeletion] = useState(false)
  const [confirmingDefinition, setConfirmingDefinition] = useState(false)
  const [definitionCatalog, setDefinitionCatalog] = useState<DefinitionCatalog | null>(null)
  const [definitionModelId, setDefinitionModelId] = useState('')
  const [mergeTargetId, setMergeTargetId] = useState<string | null>(null)
  const existing = sense.existingSenseId !== null
  const definitionModels = definitionCatalog?.models
  const selectedModel = definitionModels?.find((model) => model.id === (definitionModelId || initialModelId))
    ?? definitionModels?.[0]
  const busy = saving || loading
  const mergeTargets = senses.filter((item) => item.id !== sense.id)
  const mergeTarget = mergeTargets.find((item) => item.id === mergeTargetId)
  const parentOptions = senses.filter((item) => item.id !== sense.id
    && item.parentSenseId === null)
  const title = existing ? <TezaursGloss gloss={sense.gloss} /> : sense.gloss

  useEffect(() => {
    if (!reviewEditable) return

    const controller = new AbortController()
    modelsApi.getDefinitionModels(controller.signal).then((models) => {
      if (!controller.signal.aborted) setDefinitionCatalog({ models })
    }).catch((cause) => {
      if (controller.signal.aborted) return
      setDefinitionCatalog({
        models: [],
        error: cause instanceof Error ? cause.message : 'Neizdevās ielādēt MI modeļus.',
      })
    })

    return () => controller.abort()
  }, [reviewEditable])

  function handleTabKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    let nextTab: 'sense' | 'examples'
    if (event.key === 'ArrowLeft' || event.key === 'Home') {
      nextTab = 'sense'
    } else if (event.key === 'ArrowRight' || event.key === 'End') {
      nextTab = 'examples'
    } else {
      return
    }
    event.preventDefault()
    setTab(nextTab)
    document.getElementById(`${tabsId}-${nextTab}`)?.focus()
  }

  async function runAction(action: () => Promise<void>) {
    if (busy) return
    setSaving(true)
    setError('')
    try {
      await action()
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Darbību neizdevās saglabāt.')
    } finally {
      setSaving(false)
    }
  }

  async function saveSense() {
    if (!gloss.trim()) {
      setError('Norādiet skaidrojumu.')
      return
    }
    await onSave(gloss.trim(), sense.approved, parentSenseId || null)
    onClose()
  }

  function handleApprovalChange(example: Example, approved: boolean) {
    return runAction(() => onUpdateExample(example.id, example.senseId, approved))
  }

  function handleDelete() {
    return runAction(async () => {
      await onDelete()
      onClose()
    })
  }

  function handleMerge() {
    if (!mergeTarget) return
    return runAction(async () => {
      await onMerge(mergeTarget.id)
      onClose()
    })
  }

  function handleGenerateDefinition() {
    if (!selectedModel) return

    return runAction(async () => {
      const updated = await senseResearchApi.generateSenseDefinition(reviewId, sense.id, selectedModel.id)
      onDefinitionGenerated(updated)
      setConfirmingDefinition(false)
    })
  }

  function openDefinitionConfirmation() {
    setError('')
    setConfirmingDefinition(true)
  }

  return <Dialog
    title={title}
    busy={busy}
    size="wide"
    showCloseButton
    headerActions={<div className="sense-dialog-tabs" role="tablist" aria-label="Nozīmes dati">
      <button
        type="button"
        role="tab"
        id={`${tabsId}-sense`}
        aria-controls={`${tabsId}-sense-panel`}
        aria-selected={tab === 'sense'}
        tabIndex={tab === 'sense' ? 0 : -1}
        disabled={busy}
        onClick={() => setTab('sense')}
        onKeyDown={handleTabKeyDown}
      >Nozīme</button>
      <button
        type="button"
        role="tab"
        id={`${tabsId}-examples`}
        aria-controls={`${tabsId}-examples-panel`}
        aria-selected={tab === 'examples'}
        tabIndex={tab === 'examples' ? 0 : -1}
        disabled={busy}
        onClick={() => setTab('examples')}
        onKeyDown={handleTabKeyDown}
      >Piemēri ({exampleCount ?? '…'})</button>
    </div>}
    onCancel={onClose}
  >
    <div
      className="sense-dialog-fields"
      id={`${tabsId}-sense-panel`}
      role="tabpanel"
      aria-labelledby={`${tabsId}-sense`}
      hidden={tab !== 'sense'}
    >
      <SenseFields
        gloss={gloss}
        parentSenseId={parentSenseId}
        parentOptions={parentOptions}
        busy={busy}
        editable={reviewEditable}
        glossReadOnly={existing}
        onGlossChange={setGloss}
        onParentChange={setParentSenseId}
      />
      {(sense.modelReason || sense.modelSenseType || sense.modelConfidence !== null) && (
        <div className="muted">
          {sense.modelReason && <p>MI pamatojums: {sense.modelReason}</p>}
          {sense.modelSenseType && <p>MI ieteiktais nozīmes veids: {sense.modelSenseType}</p>}
          {sense.modelConfidence !== null && <p>MI pārliecība: {Math.round(sense.modelConfidence * 100)} %</p>}
        </div>
      )}
      {reviewEditable && <section aria-labelledby={`${tabsId}-definition`}>
        <h4 className="h6" id={`${tabsId}-definition`}>Definēšana</h4>
        <details>
          <summary>Kā tiek atlasīti piemēri?</summary>
          <p>MI izmanto šīs nozīmes apstiprinātos piemērus. Artūra modeļiem var nosūtīt līdz 10
            piemēriem, kuros var skaidri atzīmēts meklētais vārds. Pārējiem modeļiem nosūta visus
            šīs nozīmes apstiprinātos piemērus.</p>
        </details>
        <div className="sense-research-actions">
          <ModelSelector
            models={definitionModels ?? []}
            value={selectedModel?.id ?? ''}
            disabled={busy || !selectedModel}
            onChange={setDefinitionModelId}
          />
          {definitionCatalog?.error && <span className="error" role="alert">{definitionCatalog.error}</span>}
          <div className="sense-model-actions">
            <button
              className="btn btn-sm btn-outline-secondary"
              type="button"
              disabled={busy || !selectedModel}
              aria-haspopup="dialog"
              onClick={openDefinitionConfirmation}
            >Piedāvāt skaidrojumu</button>
          </div>
        </div>
      </section>}
      {generatedDefinition && (
        <div className="sense-generated-definition">
          <label>
            MI ieteiktais skaidrojums
            <textarea
              className="form-control form-control-sm"
              rows={4}
              readOnly
              value={generatedDefinition}
            />
          </label>
          {reviewEditable && !existing && <button
            type="button"
            className="sense-text-action"
            disabled={busy}
            onClick={() => setGloss(generatedDefinition)}
          >Ievietot skaidrojuma laukā</button>}
        </div>
      )}
      {!existing && <div className="sense-additional-fields">
        <label>
          Apvienot ar citu nozīmi
          <select
            className="custom-select custom-select-sm"
            value={mergeTargetId ?? ''}
            disabled={busy || !reviewEditable || mergeTargets.length === 0}
            onChange={(event) => { setError(''); setMergeTargetId(event.target.value) }}
          >
            <option value="" disabled>Izvēlieties nozīmi</option>
            {mergeTargets.map((target) => <option key={target.id} value={target.id}>
              {target.existingSenseId !== null ? 'Tēzaurā: ' : ''}{target.gloss}
            </option>)}
          </select>
        </label>
      </div>}
    </div>
    <div
      className="sense-dialog-example-panel"
      id={`${tabsId}-examples-panel`}
      role="tabpanel"
      aria-labelledby={`${tabsId}-examples`}
      hidden={tab !== 'examples'}
    >
      <SenseExamples
        reviewId={reviewId}
        examplesVersion={examplesVersion}
        senseId={sense.id}
        active={tab === 'examples'}
        busy={busy}
        editable={reviewEditable}
        senses={senses}
        onApprovalChange={handleApprovalChange}
        onUpdateExample={onUpdateExample}
      />
    </div>
    {error && !confirmingDeletion && !confirmingDefinition && !mergeTarget && <p className="error" role="alert">{error}</p>}
    {tab === 'sense' && !existing && <div className="modal-footer">
      <button
        className="btn btn-sm dialog-destructive-action"
        type="button"
        disabled={busy || !reviewEditable}
        onClick={() => { setError(''); setConfirmingDeletion(true) }}
      >Dzēst</button>
      <button
        type="button"
        className="btn btn-sm dialog-primary-action"
        disabled={busy || !reviewEditable}
        onClick={() => runAction(saveSense)}
      >Saglabāt</button>
    </div>}
    {confirmingDeletion && <ConfirmationDialog
      busy={saving}
      error={error}
      message="Nozīme tiks dzēsta. Tās piemēri saglabāsies kā nepiesaistīti, un to apstiprinājumi tiks atcelti."
      onConfirm={handleDelete}
      onCancel={() => { setConfirmingDeletion(false); setError('') }}
    />}
    {confirmingDefinition && selectedModel && <ConfirmationDialog
      title="Piedāvāt skaidrojumu"
      message="MI izmantos šīs nozīmes apstiprinātos piemērus. Ieteiktais skaidrojums tiks saglabāts atsevišķi."
      busy={saving}
      progressMessage="Veido skaidrojumu…"
      error={error}
      onConfirm={handleGenerateDefinition}
      onCancel={() => { setConfirmingDefinition(false); setError('') }}
    />}
    {mergeTarget && <ConfirmationDialog
      title="Apvienot nozīmes"
      busy={saving}
      error={error}
      message={`Šī nozīme tiks apvienota ar nozīmi “${mergeTarget.gloss}” un dzēsta. Piemēri un apakšnozīmes tiks pārvietoti; pārvietotie piemēri būs jāapstiprina no jauna. Mērķa skaidrojums, pazīmes un apstiprinājums paliks nemainīti.`}
      onConfirm={handleMerge}
      onCancel={() => { setMergeTargetId(null); setError('') }}
    />}
  </Dialog>
}
