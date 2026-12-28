import { useId, useState, type KeyboardEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import * as senseModelsApi from '../../api/senseModels'
import * as sensesApi from '../../api/senses'
import type { SaveSense, Sense } from '../../api/types'
import { Dialog } from '../shared/Dialog'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { SenseFields } from './SenseFields'
import { SenseExamples } from './SenseExamples'
import { errorMessage } from '../../api/request'
import { useReviewMutation } from '../../api/queryClient'
import { queries } from '../../api/queries'

type Props = {
  reviewId: string
  sense: Sense
  // The sense list is busy (loading, moving, clustering); the dialog waits meanwhile
  busy: boolean
  editable: boolean
  onClose: () => void
}

export function SenseDialog({ reviewId, sense, busy: listBusy,
  editable: reviewEditable, onClose }: Props) {
  const [selectedTab, setTab] = useState<'sense' | 'examples'>('sense')
  const tabsId = useId()
  const [gloss, setGloss] = useState(sense.gloss)
  const [parentSenseId, setParentSenseId] = useState(sense.parentSenseId ?? '')
  const [inputError, setInputError] = useState('')
  const [confirmingDeletion, setConfirmingDeletion] = useState(false)
  const [confirmingDefinition, setConfirmingDefinition] = useState(false)
  const [definitionModelId, setDefinitionModelId] = useState('')
  const [mergeTargetId, setMergeTargetId] = useState<string | null>(null)

  const { data: senses = [] } = useQuery(queries.senses(reviewId))
  const modelsQuery = useQuery({ ...queries.definitionModels, enabled: reviewEditable })
  const { data: exampleCounts } = useQuery(queries.exampleCountsBySense(reviewId))

  const save = useReviewMutation(reviewId, (fields: Omit<SaveSense, 'approved'>) =>
    sensesApi.updateSense(reviewId, sense.id, { ...fields, approved: sense.approved }))
  const remove = useReviewMutation(reviewId, () => sensesApi.deleteSense(reviewId, sense.id))
  const merge = useReviewMutation(reviewId, (targetId: string) => sensesApi.mergeSenses(reviewId, sense.id, targetId))
  const generateDefinition = useReviewMutation(reviewId, (modelId: string) =>
    senseModelsApi.generateSenseDefinition(reviewId, sense.id, modelId))

  // The sense; a sense from the dictionary has no editable fields, so its first tab may be hidden
  const existing = sense.existingSenseId !== null
  const title = existing ? <TezaursGloss gloss={sense.gloss} /> : sense.gloss
  const generatedDefinition = sense.generatedDefinition
  const hasClusteringResult = Boolean(sense.modelReason || sense.modelSenseType || sense.modelConfidence !== null)
  const showSenseTab = !existing || reviewEditable || Boolean(generatedDefinition) || hasClusteringResult
  const tab = showSenseTab ? selectedTab : 'examples'
  const exampleCount = exampleCounts ? exampleCounts.bySense[sense.id] ?? 0 : null

  // Saving; only one change runs at a time
  const busy = save.isPending || remove.isPending || merge.isPending || generateDefinition.isPending || listBusy
  const saveError = inputError || errorMessage(save.error)

  // Choices in the form; a sense with subsenses cannot be merged
  const definitionModels = modelsQuery.data
  const selectedModel = definitionModels?.find((model) => model.id === definitionModelId) ?? definitionModels?.[0]
  const parentOptions = senses.filter((item) => item.id !== sense.id && item.parentSenseId === null)
  const mergeTargets = senses.filter((item) => item.id !== sense.id)
  const hasSubsenses = senses.some((item) => item.parentSenseId === sense.id)
  const mergeTarget = hasSubsenses ? undefined : mergeTargets.find((item) => item.id === mergeTargetId)

  // Arrow, Home and End keys move between the tabs, as in other tab lists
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

  function handleSave() {
    if (!gloss.trim()) {
      setInputError('Norādiet skaidrojumu.')
      return
    }
    setInputError('')
    save.mutate({ gloss: gloss.trim(), parentSenseId: parentSenseId || null }, { onSuccess: onClose })
  }

  function handleMerge() {
    if (!mergeTarget) return
    merge.mutate(mergeTarget.id, { onSuccess: onClose })
  }

  function handleGenerateDefinition() {
    if (!selectedModel) return
    generateDefinition.mutate(selectedModel.id, { onSuccess: () => setConfirmingDefinition(false) })
  }

  return <Dialog
    title={title}
    size="wide"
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
    busy={busy}
    scrollContent
    showCloseButton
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
        <p className="review-subtitle">Precizējiet skaidrojumu un, ja vajadzīgs, izvēlieties pamatnozīmi.</p>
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
      {hasClusteringResult && (
        <section className="sense-dialog-section" aria-labelledby={`${tabsId}-clustering`}>
          <h4 className="review-subheading" id={`${tabsId}-clustering`}>Klāsterēšanas rezultāts</h4>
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
          {modelsQuery.error && <span className="error" role="alert">{errorMessage(modelsQuery.error)}</span>}
          <div className="model-buttons">
            <button
              className="text-action"
              type="button"
              disabled={busy || !selectedModel}
              aria-haspopup="dialog"
              onClick={() => { generateDefinition.reset(); setConfirmingDefinition(true) }}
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
              onChange={(event) => { merge.reset(); setMergeTargetId(event.target.value) }}
            >
              <option value="" disabled>Izvēlieties nozīmi</option>
              {mergeTargets.map((target) => <option key={target.id} value={target.id}>
                {target.existingSenseId !== null ? 'Vārdnīcā: ' : ''}{target.gloss}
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
        senseId={sense.id}
        active={tab === 'examples'}
        busy={busy}
        editable={reviewEditable}
      />
    </div>

    {saveError && <p className="error" role="alert">{saveError}</p>}
    {tab === 'sense' && !existing && <div className="modal-footer">
      <button
        className="btn btn-sm dialog-destructive-action"
        type="button"
        disabled={busy || !reviewEditable}
        onClick={() => { remove.reset(); setConfirmingDeletion(true) }}
      >Dzēst</button>
      <button
        type="button"
        className="btn btn-sm dialog-primary-action"
        disabled={busy || !reviewEditable}
        onClick={handleSave}
      >Saglabāt</button>
    </div>}

    {confirmingDeletion && <ConfirmationDialog
      message="Nozīme tiks dzēsta. Tās piemēri saglabāsies kā nepiesaistīti, un to apstiprinājumi tiks atcelti."
      error={errorMessage(remove.error)}
      busy={remove.isPending}
      onConfirm={() => remove.mutate(undefined, { onSuccess: onClose })}
      onCancel={() => setConfirmingDeletion(false)}
    />}
    {confirmingDefinition && selectedModel && <ConfirmationDialog
      title="Piedāvāt skaidrojumu"
      message="Modelis izmantos līdz 10 šīs nozīmes apstiprinātajiem piemēriem un citu nozīmju skaidrojumus. Modelim nosūta tikai piemērus, kuros var atzīmēt meklēto vārdu."
      progressMessage="Veido skaidrojumu…"
      error={errorMessage(generateDefinition.error)}
      busy={generateDefinition.isPending}
      onConfirm={handleGenerateDefinition}
      onCancel={() => setConfirmingDefinition(false)}
    />}
    {mergeTarget && <ConfirmationDialog
      title="Apvienot nozīmes"
      message={`Šī nozīme tiks apvienota ar nozīmi “${mergeTarget.gloss}” un dzēsta. Piemēri tiks pārvietoti, un tie būs jāapstiprina no jauna. Mērķa skaidrojums un apstiprinājums paliks nemainīti.`}
      error={errorMessage(merge.error)}
      busy={merge.isPending}
      onConfirm={handleMerge}
      onCancel={() => setMergeTargetId(null)}
    />}
  </Dialog>
}
