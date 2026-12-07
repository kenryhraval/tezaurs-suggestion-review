import { useEffect, useState } from 'react'
import * as modelsApi from '../../api/models'
import * as senseModelsApi from '../../api/senseModels'
import type { ModelOptionResponse, Sense } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'

type Props = {
  reviewId: string
  disabled: boolean
  onRunningChange: (running: boolean) => void
  onClustered: (senses: Sense[]) => void
}

// Lets the editor pick a model that groups unapproved examples into senses.
export function ExampleClustering({ reviewId, disabled, onRunningChange, onClustered }: Props) {
  const [models, setModels] = useState<ModelOptionResponse[]>([])
  const [modelId, setModelId] = useState('')
  const [loadError, setLoadError] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [running, setRunning] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    modelsApi.getClusteringModels(controller.signal).then((loaded) => {
      if (controller.signal.aborted) return
      setModels(loaded)
      setModelId(loaded[0]?.id ?? '')
    }).catch((cause) => {
      if (!controller.signal.aborted) setLoadError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt modeļus.')
    })
    return () => controller.abort()
  }, [])

  function updateRunning(value: boolean) {
    setRunning(value)
    onRunningChange(value)
  }

  async function handleCluster() {
    updateRunning(true)
    setError('')
    try {
      onClustered(await senseModelsApi.clusterExamples(reviewId, modelId))
      setConfirming(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās pabeigt klasterēšanu.')
    } finally {
      updateRunning(false)
    }
  }

  return <>
    <div className="model-controls">
      <ModelSelector
        models={models}
        value={modelId}
        disabled={disabled || running || models.length === 0}
        onChange={setModelId}
      />
      <div className="model-buttons">
        <button
          className="text-action"
          type="button"
          disabled={disabled || running || !modelId}
          onClick={() => { setError(''); setConfirming(true) }}
        >Klasterēt piemērus</button>
      </div>
      {loadError && <p className="error" role="alert">{loadError}</p>}
    </div>
    {confirming && <ConfirmationDialog
      busy={running}
      progressMessage="Klasterē piemērus…"
      error={error}
      title="Klasterēt piemērus"
      message="Modelis klasterēs līdz 200 neapstiprinātiem piemēriem un var piedāvāt jaunas nozīmes. Vispirms apstrādās piemērus, kuriem vēl nav ne nozīmes, ne modeļa atzīmes. Artūra modeļiem nosūta tikai piemērus ar skaidri atzīmētu meklēto vārdu."
      onConfirm={handleCluster}
      onCancel={() => { setConfirming(false); setError('') }}
    />}
  </>
}
