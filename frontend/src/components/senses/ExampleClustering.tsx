import { useEffect, useState } from 'react'
import * as modelsApi from '../../api/models'
import * as senseModelsApi from '../../api/senseModels'
import type { ModelOptionResponse, Sense } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { errorMessage } from '../../api/request'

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

    async function loadModels() {
      try {
        const loaded = await modelsApi.getClusteringModels(controller.signal)
        if (controller.signal.aborted) return
        setModels(loaded)
        setModelId(loaded[0]?.id ?? '')
      } catch (cause) {
        if (!controller.signal.aborted) setLoadError(errorMessage(cause, 'Neizdevās ielādēt modeļus.'))
      }
    }

    void loadModels()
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
      setError(errorMessage(cause, 'Neizdevās pabeigt klāsterēšanu.'))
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
        >Klāsterēt piemērus</button>
      </div>
      {loadError && <p className="error" role="alert">{loadError}</p>}
    </div>
    {confirming && <ConfirmationDialog
      title="Klāsterēt piemērus"
      message="Modelis klāsterēs līdz 200 neapstiprinātiem piemēriem un var piedāvāt jaunas nozīmes. Vispirms apstrādās piemērus, kuriem vēl nav ne nozīmes, ne modeļa atzīmes. Modelim nosūta tikai piemērus, kuros var atzīmēt meklēto vārdu."
      progressMessage="Klāsterē piemērus…"
      error={error}
      busy={running}
      onConfirm={handleCluster}
      onCancel={() => { setConfirming(false); setError('') }}
    />}
  </>
}
