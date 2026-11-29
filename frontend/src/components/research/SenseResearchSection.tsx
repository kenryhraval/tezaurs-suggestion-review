import { useEffect, useState } from 'react'
import * as examplesApi from '../../api/examples'
import * as modelsApi from '../../api/models'
import * as senseResearchApi from '../../api/senseResearch'
import * as sensesApi from '../../api/senses'
import type { Review, SavedExampleCounts, Sense, SenseModelOption, ModelOperation } from '../../api/types'
import eyeIcon from '../../assets/icons/eye.svg'
import eyeOffIcon from '../../assets/icons/eye-off.svg'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { Icon } from '../shared/Icon'
import { SenseDialog } from './SenseDialog'
import { ModelPromptEditor } from '../shared/ModelPromptEditor'
import { ModelSelector } from '../shared/ModelSelector'

type Props = {
  review: Review
  senses: Sense[]
  exampleCounts: SavedExampleCounts | null
  exampleCountsError: string
  examplesVersion: number
  loading: boolean
  readError: string
  onSenseSaved: (sense: Sense) => void
  onSenseRemoved: (senseId: string) => void
  onSensesReplaced: (senses: Sense[]) => void
  onExamplesChanged: () => void
  editable: boolean
  defaultOpen: boolean
}

type OpenDialog = {
  tab: 'sense' | 'examples'
  senseId: string | null
}

export function SenseResearchSection({ review, senses, exampleCounts, exampleCountsError, examplesVersion,
  loading, readError, editable, defaultOpen, onSenseSaved, onSenseRemoved, onSensesReplaced, onExamplesChanged }: Props) {
  const [models, setModels] = useState<SenseModelOption[]>([])
  const [modelId, setModelId] = useState('')
  const [clusteringInstructions, setClusteringInstructions] = useState('')
  const [definitionInstructions, setDefinitionInstructions] = useState('')
  const [dialog, setDialog] = useState<OpenDialog | null>(null)
  const [modelRunning, setModelRunning] = useState(false)
  const [savingApproval, setSavingApproval] = useState(false)
  const [modelOperation, setModelOperation] = useState<ModelOperation | null>(null)
  const [error, setError] = useState('')
  const [expanded, setExpanded] = useState(defaultOpen)

  useEffect(() => {
    const controller = new AbortController()
    modelsApi.getSenseModelOptions(controller.signal).then((loaded) => {
      if (controller.signal.aborted) return
      setModels(loaded)
      setModelId(loaded.find((model) => model.defaultModel)?.id ?? loaded[0]?.id ?? '')
    }).catch((cause) => {
      if (!controller.signal.aborted) setError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt MI modeļus.')
    })
    return () => controller.abort()
  }, [])

  const selectedSense = senses.find((sense) => sense.id === dialog?.senseId) ?? null
  const existingSenses = senses.filter((sense) => sense.existingSenseId !== null)
  const newSenses = senses.filter((sense) => sense.existingSenseId === null)
  const orderedSenses = [...existingSenses, ...newSenses]

  function countSenseExamples(sense: Sense | null) {
    if (!exampleCounts) return null
    return sense ? exampleCounts.bySense[sense.id] ?? 0 : exampleCounts.unassigned
  }

  async function handleSaveSense(gloss: string, approved: boolean, parentSenseId: string | null) {
    const saved = await sensesApi.saveSense(review.id, {
      id: selectedSense?.id,
      gloss,
      approved,
      parentSenseId,
    })
    if (!selectedSense) setDialog(null)
    onSenseSaved(saved)
  }

  async function handleToggleSenseApproval(sense: Sense) {
    setSavingApproval(true)
    setError('')
    try {
      const response = await sensesApi.saveSense(review.id, { ...sense, approved: !sense.approved })
      onSenseSaved(response)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt nozīmes apstiprinājumu.')
    } finally {
      setSavingApproval(false)
    }
  }

  async function handleDeleteSense() {
    if (!selectedSense) return
    await sensesApi.deleteSense(review.id, selectedSense.id)
    onSenseRemoved(selectedSense.id)
  }

  async function handleMergeSenses(targetSenseId: string) {
    if (!selectedSense) return
    await sensesApi.mergeSenses(review.id, selectedSense.id, targetSenseId)
    onSensesReplaced(await sensesApi.listSenses(review.id))
    onExamplesChanged()
  }

  async function handleUpdateExample(exampleId: string, senseId: string | null, approved: boolean) {
    await examplesApi.updateExample(review.id, exampleId, senseId, approved)
    onExamplesChanged()
  }

  async function handleRunModel() {
    if (!modelOperation) return
    setModelRunning(true)
    setError('')
    try {
      const updatedSenses = modelOperation === 'clustering'
        ? await senseResearchApi.regroupSenses(review.id, modelId, clusteringInstructions)
        : await senseResearchApi.generateSenseDefinitions(review.id, modelId, definitionInstructions)
      onSensesReplaced(updatedSenses)
      if (modelOperation === 'clustering') onExamplesChanged()
      setModelOperation(null)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'MI darbību neizdevās pabeigt.')
    } finally {
      setModelRunning(false)
    }
  }

  const rootSenses = orderedSenses.filter((sense) => sense.parentSenseId === null)

  function renderSenseRow(sense: Sense, number: string) {
    const stateClass = sense.existingSenseId !== null ? ' sense-row-existing' : ''
    return <div key={sense.id} className={`sense-row${stateClass}`}>
      {sense.existingSenseId === null && <button
        type="button"
        className="sense-visibility icon-button"
        aria-pressed={sense.approved}
        disabled={!editable || loading || modelRunning || savingApproval}
        title={sense.approved ? 'Paslēpt melnrakstā' : 'Rādīt melnrakstā'}
        aria-label={sense.approved ? 'Paslēpt melnrakstā' : 'Rādīt melnrakstā'}
        onClick={() => handleToggleSenseApproval(sense)}
      >
        <Icon src={sense.approved ? eyeIcon : eyeOffIcon} large />
      </button>}
      <button
        type="button"
        className="sense-row-open"
        disabled={loading || modelRunning || savingApproval}
        aria-haspopup="dialog"
        onClick={() => setDialog({ tab: 'sense', senseId: sense.id })}
      >
        {sense.approved && <span className="sr-only">Apstiprināta nozīme.</span>}
        {sense.existingSenseId !== null && <span className="sr-only">Esoša nozīme Tēzaurā.</span>}
        <span className="sense-row-number">{number}.</span>
        <span className="sense-row-description">{sense.gloss}</span>
      </button>
      <span className="sense-row-examples">{countSenseExamples(sense) ?? '…'} piemēri</span>
    </div>
  }

  return <section className={`review-section sense-research${expanded ? ' is-open' : ''}`}>
    <details open={expanded} onToggle={(event) => setExpanded(event.currentTarget.open)}>
      <summary className="section-title">4. Nozīmju izpēte</summary>
      {loading && senses.length === 0 && <p className="muted">Ielādē nozīmes...</p>}
      {!loading && !readError && senses.length === 0 && <p className="muted">Nozīmes vēl nav pievienotas.</p>}
      {exampleCountsError && <p className="error" role="alert">{exampleCountsError}</p>}
      <div className="sense-groups">
        {rootSenses.map((parent, parentIndex) => {
          const children = orderedSenses.filter((sense) => sense.parentSenseId === parent.id)
          return <div className="sense-group" key={parent.id}>
            {renderSenseRow(parent, String(parentIndex + 1))}
            {children.length > 0 && <div className="sense-subsenses">
              {children.map((sense, childIndex) => renderSenseRow(sense, `${parentIndex + 1}.${childIndex + 1}`))}
            </div>}
          </div>
        })}
      </div>
      <div className="sense-workspace-actions">
        <button
          type="button"
          className="sense-text-action"
          disabled={!editable || loading || modelRunning}
          onClick={() => setDialog({ tab: 'sense', senseId: null })}
        >Pievienot nozīmi</button>
        {((exampleCounts?.unassigned ?? 0) > 0 || exampleCountsError) && <button
          type="button"
          className="sense-text-action"
          disabled={loading || modelRunning}
          onClick={() => setDialog({ tab: 'examples', senseId: null })}
        >
          Nepiesaistītie piemēri
        </button>}
      </div>
      <div className="sense-research-actions">
        <ModelSelector
          models={models}
          value={modelId}
          disabled={!editable || loading || modelRunning || models.length === 0}
          onChange={setModelId}
        />
        <div className="sense-model-actions">
          <button
            className="btn btn-sm btn-outline-secondary"
            type="button"
            disabled={!editable || loading || modelRunning || !modelId}
            onClick={() => { setError(''); setModelOperation('clustering') }}
          >Grupēt piemērus</button>
          <button
            className="btn btn-sm btn-outline-secondary"
            type="button"
            disabled={!editable || loading || modelRunning || !modelId}
            onClick={() => { setError(''); setModelOperation('definitions') }}
          >Piedāvāt skaidrojumus</button>
        </div>
      </div>
      {modelRunning && <p className="muted" role="status">
        {modelOperation === 'clustering' ? 'Grupē piemērus...' : 'Ģenerē skaidrojumus...'}
      </p>}
      {error && !modelOperation && <p className="error" role="alert">{error}</p>}
    </details>
    {dialog && <SenseDialog
      key={dialog.senseId ?? (dialog.tab === 'sense' ? 'new' : 'unassigned')}
      reviewId={review.id}
      examplesVersion={examplesVersion}
      initialTab={dialog.tab}
      sense={selectedSense}
      senses={orderedSenses}
      exampleCount={countSenseExamples(selectedSense)}
      loading={loading || modelRunning}
      editable={editable}
      onSave={handleSaveSense}
      onDelete={handleDeleteSense}
      onMerge={handleMergeSenses}
      onUpdateExample={handleUpdateExample}
      onClose={() => setDialog(null)}
    />}
    {modelOperation && <ConfirmationDialog
      busy={modelRunning}
      error={error}
      title={modelOperation === 'clustering' ? 'Grupēt piemērus' : 'Piedāvāt skaidrojumus'}
      message={modelOperation === 'clustering'
        ? 'MI piedāvās jaunas, neapstiprinātas nozīmes un apakšnozīmes un pārgrupēs neapstiprinātos piemērus. Apstiprinātie piemēri un esošās nozīmes saglabāsies.'
        : 'Vispirms grupējiet piemērus, pārbaudiet dalījumu pa nozīmēm un apstipriniet izvēlētos piemērus. MI vienā pieprasījumā izveidos skaidrojumus visām jaunajām nozīmēm ar apstiprinātiem piemēriem un aizstās to pašreizējos skaidrojumus. Nozīmes bez apstiprinātiem piemēriem netiks mainītas. Esošās Tēzaura nozīmes un tām piesaistītie piemēri tiks izmantoti kontekstam.'}
      onConfirm={handleRunModel}
      onCancel={() => { setModelOperation(null); setError('') }}
    >
      <ModelPromptEditor
        key={modelOperation}
        operation={modelOperation}
        additionalInstructions={modelOperation === 'clustering' ? clusteringInstructions : definitionInstructions}
        disabled={modelRunning}
        onChange={modelOperation === 'clustering' ? setClusteringInstructions : setDefinitionInstructions}
      />
    </ConfirmationDialog>}
  </section>
}
