import { useEffect, useId, useState, type KeyboardEvent } from 'react'
import * as modelsApi from '../../api/models'
import * as senseModelsApi from '../../api/senseModels'
import type { Example, ModelOptionResponse, Sense, FlagMap, TezaursFormOptions } from '../../api/types'
import { Dialog } from '../shared/Dialog'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { FlagEditor } from '../draft/FlagEditor'
import { normalizeFlagValues } from '../draft/formValues'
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
  options: TezaursFormOptions | null
  senses: Sense[]
  loading: boolean
  editable: boolean
  onSave: (gloss: string, approved: boolean, parentSenseId: string | null, flags?: FlagMap) => Promise<void>
  onDelete: () => Promise<void>
  onMerge: (targetSenseId: string) => Promise<void>
  onUpdateExample: (exampleId: string, senseId: string | null, approved: boolean) => Promise<void>
  onDefinitionGenerated: (sense: Sense) => void
  onClose: () => void
}

export function SenseDialog({
  reviewId, examplesVersion, exampleCount, sense, options, senses, loading, editable: reviewEditable,
  onSave, onDelete, onMerge, onUpdateExample, onDefinitionGenerated, onClose,
}: Props) {
  const [selectedTab, setTab] = useState<'sense' | 'examples'>('sense')
  const tabsId = useId()
  const [gloss, setGloss] = useState(sense.gloss)
  const [flags, setFlags] = useState(sense.flags)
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
  const hasClusteringResult = Boolean(sense.modelReason || sense.modelSenseType || sense.modelConfidence !== null)
  const showSenseTab = !existing || reviewEditable || Boolean(generatedDefinition) || hasClusteringResult
  const tab = showSenseTab ? selectedTab : 'examples'
  const definitionModels = definitionCatalog?.models
  const selectedModel = definitionModels?.find((model) => model.id === definitionModelId)
    ?? definitionModels?.[0]
  const busy = saving || loading
  const mergeTargets = senses.filter((item) => item.id !== sense.id)
  const hasSubsenses = senses.some((item) => item.parentSenseId === sense.id)
  const mergeTarget = hasSubsenses ? undefined : mergeTargets.find((item) => item.id === mergeTargetId)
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
        error: cause instanceof Error ? cause.message : 'Neizdevās ielādēt modeļus.',
      })
    })

    return () => controller.abort()
  }, [reviewEditable])

  function handleTabKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    if (!showSenseTab) return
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
    const updatedFlags = options && flags !== sense.flags ? normalizeFlagValues(flags, options.flags) : undefined
    await onSave(gloss.trim(), sense.approved, parentSenseId || null, updatedFlags)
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
      const updated = await senseModelsApi.generateSenseDefinition(reviewId, sense.id, selectedModel.id)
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
      {showSenseTab && <button
        type="button"
        role="tab"
        id={`${tabsId}-sense`}
        aria-controls={`${tabsId}-sense-panel`}
        aria-selected={tab === 'sense'}
        tabIndex={tab === 'sense' ? 0 : -1}
        disabled={busy}
        onClick={() => setTab('sense')}
        onKeyDown={handleTabKeyDown}
      >Nozīme</button>}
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
      {!existing && <section className="sense-dialog-section" aria-labelledby={`${tabsId}-details`}>
        <h4 className="review-subheading" id={`${tabsId}-details`}>Nozīmes dati</h4>
        <p className="review-subtitle">Precizējiet skaidrojumu un, ja vajadzīgs, izvēlieties virsnozīmi.</p>
        <SenseFields
          gloss={gloss}
          parentSenseId={parentSenseId}
          parentOptions={parentOptions}
          busy={busy}
          editable={reviewEditable}
          onGlossChange={setGloss}
          onParentChange={setParentSenseId}
        />
      </section>}
      {sense.approved && !existing && options && <section className="sense-dialog-section" aria-labelledby={`${tabsId}-flags`}>
        <h4 className="review-subheading" id={`${tabsId}-flags`}>Pazīmes</h4>
        <p className="review-subtitle">Norādiet nozīmes pazīmes melnrakstam.</p>
        <fieldset disabled={busy || !reviewEditable}>
          <FlagEditor definitions={options.flags} flags={flags} onChange={setFlags} scope="S" />
        </fieldset>
      </section>}
      {hasClusteringResult && (
        <section className="sense-dialog-section" aria-labelledby={`${tabsId}-clustering`}>
          <h4 className="review-subheading" id={`${tabsId}-clustering`}>Klasterēšanas rezultāts</h4>
          <p className="review-subtitle">Modeļa vērtējums, grupējot piemērus šai nozīmei.</p>
          {sense.modelReason && <p>Modeļa pamatojums: {sense.modelReason}</p>}
          {sense.modelSenseType && <p>Modeļa ieteiktais nozīmes veids: {sense.modelSenseType}</p>}
          {sense.modelConfidence !== null && <p>Modeļa pārliecība: {Math.round(sense.modelConfidence * 100)} %</p>}
        </section>
      )}
      {(reviewEditable || generatedDefinition) && <section className="sense-dialog-section" aria-labelledby={`${tabsId}-definition`}>
        <h4 className="review-subheading" id={`${tabsId}-definition`}>Skaidrojuma ieteikums</h4>
        <p className="review-subtitle">Piedāvātais skaidrojums tiek saglabāts atsevišķi.</p>
        {reviewEditable && <div className="model-controls">
          <ModelSelector
            models={definitionModels ?? []}
            value={selectedModel?.id ?? ''}
            disabled={busy || !selectedModel}
            onChange={setDefinitionModelId}
          />
          {definitionCatalog?.error && <span className="error" role="alert">{definitionCatalog.error}</span>}
          <div className="model-buttons">
            <button
              className="text-action"
              type="button"
              disabled={busy || !selectedModel}
              aria-haspopup="dialog"
              onClick={openDefinitionConfirmation}
            >Piedāvāt skaidrojumu</button>
          </div>
        </div>}
        {generatedDefinition && (
          <div className="sense-generated-definition">
            <label>
              Modeļa ieteiktais skaidrojums
              <textarea
                className="form-control form-control-sm"
                rows={4}
                readOnly
                value={generatedDefinition}
              />
            </label>
            {reviewEditable && !existing && <button
              type="button"
              className="text-action"
              disabled={busy}
              onClick={() => setGloss(generatedDefinition)}
            >Ievietot skaidrojuma laukā</button>}
          </div>
        )}
      </section>}
      {!existing && <section className="sense-dialog-section" aria-labelledby={`${tabsId}-merge`}>
        <h4 className="review-subheading" id={`${tabsId}-merge`}>Nozīmju apvienošana</h4>
        {hasSubsenses ? (
          <p className="review-subtitle">Pirms apvienošanas pārvietojiet vai dzēsiet apakšnozīmes.</p>
        ) : (
          <>
            <p className="review-subtitle">Izvēlieties nozīmi, kurai pievienot šīs nozīmes piemērus.</p>
            <select
              className="custom-select custom-select-sm"
              aria-label="Mērķa nozīme"
              value={mergeTargetId ?? ''}
              disabled={busy || !reviewEditable || mergeTargets.length === 0}
              onChange={(event) => { setError(''); setMergeTargetId(event.target.value) }}
            >
              <option value="" disabled>Izvēlieties nozīmi</option>
              {mergeTargets.map((target) => <option key={target.id} value={target.id}>
                {target.existingSenseId !== null ? 'Tēzaurā: ' : ''}{target.gloss}
              </option>)}
            </select>
          </>
        )}
      </section>}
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
      message="Modelis izmantos līdz 10 šīs nozīmes apstiprinātajiem piemēriem un citu nozīmju skaidrojumus. Artūra modeļiem nosūta tikai piemērus ar skaidri atzīmētu meklēto vārdu."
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
      message={`Šī nozīme tiks apvienota ar nozīmi “${mergeTarget.gloss}” un dzēsta. Piemēri tiks pārvietoti, un tie būs jāapstiprina no jauna. Mērķa skaidrojums, pazīmes un apstiprinājums paliks nemainīti.`}
      onConfirm={handleMerge}
      onCancel={() => { setMergeTargetId(null); setError('') }}
    />}
  </Dialog>
}
