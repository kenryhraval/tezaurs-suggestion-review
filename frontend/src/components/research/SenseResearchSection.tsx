import { useEffect, useState } from 'react'
import * as examplesApi from '../../api/examples'
import * as modelsApi from '../../api/models'
import * as senseResearchApi from '../../api/senseResearch'
import * as sensesApi from '../../api/senses'
import type { ModelOptionResponse, Review, SavedExampleCounts, Sense, SenseOrigin } from '../../api/types'
import eyeIcon from '../../assets/icons/eye.svg'
import eyeOffIcon from '../../assets/icons/eye-off.svg'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { Icon } from '../shared/Icon'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { CreateSenseDialog } from './CreateSenseDialog'
import { SenseDialog } from './SenseDialog'
import { UnassignedExamplesDialog } from './UnassignedExamplesDialog'
import { ModelSelector } from '../shared/ModelSelector'

const originLabels: Record<SenseOrigin, { label: string, title: string }> = {
  SUGGESTED: { label: 'Ieteiktā', title: 'Sākotnēji izveidota no iesniegtā skaidrojuma' },
  CLUSTERED: { label: 'Klasterētā', title: 'Sākotnēji izveidota, klasterējot piemērus' },
  MANUAL: { label: 'Manuālā', title: 'Sākotnēji pievienoja redaktors' },
}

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
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
}

type OpenDialog = { kind: 'sense'; senseId: string } | { kind: 'create' } | { kind: 'unassigned' }

export function SenseResearchSection({ review, senses, exampleCounts, exampleCountsError, examplesVersion,
  loading, readError, editable, expanded, onExpandedChange, onSenseSaved, onSenseRemoved, onSensesReplaced, onExamplesChanged }: Props) {
  const [models, setModels] = useState<ModelOptionResponse[]>([])
  const [modelId, setModelId] = useState('')
  const [dialog, setDialog] = useState<OpenDialog | null>(null)
  const [modelRunning, setModelRunning] = useState(false)
  const [savingApproval, setSavingApproval] = useState(false)
  const [confirmingClustering, setConfirmingClustering] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    modelsApi.getClusteringModels(controller.signal).then((loaded) => {
      if (controller.signal.aborted) return
      setModels(loaded)
      setModelId(loaded[0]?.id ?? '')
    }).catch((cause) => {
      if (!controller.signal.aborted) setError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt MI modeļus.')
    })
    return () => controller.abort()
  }, [])

  const selectedSense = dialog?.kind === 'sense'
    ? senses.find((sense) => sense.id === dialog.senseId) ?? null
    : null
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

  function openClusteringConfirmation() {
    setError('')
    setConfirmingClustering(true)
  }

  async function handleClusterExamples() {
    setModelRunning(true)
    setError('')
    try {
      const updatedSenses = await senseResearchApi.clusterExamples(review.id, modelId)
      onSensesReplaced(updatedSenses)
      onExamplesChanged()
      setConfirmingClustering(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'MI darbību neizdevās pabeigt.')
    } finally {
      setModelRunning(false)
    }
  }

  const rootSenses = orderedSenses.filter((sense) => sense.parentSenseId === null)

  function renderSenseRow(sense: Sense, number: string) {
    const stateClass = sense.existingSenseId !== null ? ' sense-row-existing' : ''
    const origin = sense.origin ? originLabels[sense.origin] : null
    const total = countSenseExamples(sense)
    const approved = exampleCounts?.approvedBySense[sense.id] ?? 0
    const countLabel = `Apstiprināti ${approved} no ${total} piemēriem`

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
        onClick={() => setDialog({ kind: 'sense', senseId: sense.id })}
      >
        {sense.approved && <span className="sr-only">Apstiprināta nozīme.</span>}
        {sense.existingSenseId !== null && <span className="sr-only">Esoša nozīme Tēzaurā.</span>}
        <span className="sense-row-number">{number}.</span>
        <span className="sense-row-description">
          {sense.existingSenseId === null ? sense.gloss : <TezaursGloss gloss={sense.gloss} />}
        </span>
        {origin && <small title={origin.title}>{origin.label}</small>}
      </button>
      <span className="sense-row-examples" title={total === null ? undefined : countLabel}>
        {total === null ? '…' : <>
          <span aria-hidden="true">{approved}/{total}</span>
          <span className="sr-only">{countLabel}</span>
        </>}
      </span>
    </div>
  }

  return <section className={`review-section sense-research${expanded ? ' is-open' : ''}`}>
    <details open={expanded} onToggle={(event) => onExpandedChange(event.currentTarget.open)}>
      <summary className="section-title">4. Nozīmju izpēte</summary>
      <h4 className="review-subheading">4.1. Piemēru klasterēšana</h4>
      <div className="sense-research-actions">
        <ModelSelector
          models={models}
          value={modelId}
          disabled={!editable || loading || modelRunning || models.length === 0}
          onChange={setModelId}
        />
        <div className="sense-model-actions">
          <button
            className="text-action"
            type="button"
            disabled={!editable || loading || modelRunning || !modelId}
            onClick={openClusteringConfirmation}
          >Klasterēt piemērus</button>
        </div>
      </div>
      <h4 className="review-subheading">4.2. Nozīmes un piemēri</h4>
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
          className="text-action"
          disabled={!editable || loading || modelRunning}
          onClick={() => setDialog({ kind: 'create' })}
        >Pievienot nozīmi</button>
        {((exampleCounts?.unassigned ?? 0) > 0 || exampleCountsError) && <button
          type="button"
          className="text-action"
          disabled={loading || modelRunning}
          onClick={() => setDialog({ kind: 'unassigned' })}
        >
          Nepiesaistītie piemēri
        </button>}
      </div>
      {error && !confirmingClustering && <p className="error" role="alert">{error}</p>}
    </details>
    {dialog?.kind === 'create' && <CreateSenseDialog
      senses={orderedSenses}
      onSave={(gloss, parentSenseId) => handleSaveSense(gloss, false, parentSenseId)}
      onClose={() => setDialog(null)}
    />}
    {selectedSense && <SenseDialog
      key={selectedSense.id}
      reviewId={review.id}
      examplesVersion={examplesVersion}
      sense={selectedSense}
      senses={orderedSenses}
      initialModelId={modelId}
      exampleCount={countSenseExamples(selectedSense)}
      loading={loading || modelRunning}
      editable={editable}
      onSave={handleSaveSense}
      onDelete={handleDeleteSense}
      onMerge={handleMergeSenses}
      onUpdateExample={handleUpdateExample}
      onDefinitionGenerated={onSenseSaved}
      onClose={() => setDialog(null)}
    />}
    {dialog?.kind === 'unassigned' && <UnassignedExamplesDialog
      reviewId={review.id}
      examplesVersion={examplesVersion}
      senses={orderedSenses}
      busy={loading || modelRunning}
      editable={editable}
      onUpdateExample={handleUpdateExample}
      onClose={() => setDialog(null)}
    />}
    {confirmingClustering && <ConfirmationDialog
      busy={modelRunning}
      progressMessage="Klasterē piemērus…"
      error={error}
      title="Klasterēt piemērus"
      message="MI klasterēs neapstiprinātos piemērus un var piedāvāt jaunas nozīmes. Vispirms apstrādās piemērus, kuriem vēl nav ne nozīmes, ne MI atzīmes."
      onConfirm={handleClusterExamples}
      onCancel={() => { setConfirmingClustering(false); setError('') }}
    />}
  </section>
}
