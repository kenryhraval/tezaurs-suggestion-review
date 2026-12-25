import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import * as senseModelsApi from '../../api/senseModels'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { errorMessage } from '../../api/request'
import { useRefreshReview } from '../../api/queryClient'
import { queries } from '../../api/queries'

type Props = {
  reviewId: string
  disabled: boolean
  onRunningChange: (running: boolean) => void
}

// Lets the editor pick a model that groups unapproved examples into senses.
export function ExampleClustering({ reviewId, disabled, onRunningChange }: Props) {
  const modelsQuery = useQuery(queries.clusteringModels)
  const models = modelsQuery.data ?? []
  const loadError = modelsQuery.error ? errorMessage(modelsQuery.error, 'Neizdevās ielādēt modeļus.') : ''
  const [chosenModelId, setModelId] = useState('')
  // The first model is chosen until the editor picks another
  const modelId = chosenModelId || (models[0]?.id ?? '')
  const refreshReview = useRefreshReview(reviewId)
  const [confirming, setConfirming] = useState(false)
  const [running, setRunning] = useState(false)
  const [error, setError] = useState('')

  function updateRunning(value: boolean) {
    setRunning(value)
    onRunningChange(value)
  }

  async function handleCluster() {
    updateRunning(true)
    setError('')
    try {
      await senseModelsApi.clusterExamples(reviewId, modelId)
      await refreshReview()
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
