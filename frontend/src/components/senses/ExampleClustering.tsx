import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import * as senseModelsApi from '../../api/senseModels'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ModelSelector } from '../shared/ModelSelector'
import { errorMessage } from '../../api/request'
import { useReviewMutation } from '../../api/queryClient'
import { queries } from '../../api/queries'

type Props = {
  reviewId: string
  disabled: boolean
}

// Lets the editor pick a model that groups unapproved examples into senses.
export function ExampleClustering({ reviewId, disabled }: Props) {
  const [chosenModelId, setModelId] = useState('')
  const [confirming, setConfirming] = useState(false)

  const modelsQuery = useQuery(queries.clusteringModels)

  const cluster = useReviewMutation(reviewId, (model: string) => senseModelsApi.clusterExamples(reviewId, model))

  const models = modelsQuery.data ?? []
  // The first model is chosen until the editor picks another
  const modelId = chosenModelId || (models[0]?.id ?? '')

  function handleCluster() {
    cluster.mutate(modelId, { onSuccess: () => setConfirming(false) })
  }

  return <>
    <div className="model-controls">
      <ModelSelector
        models={models}
        value={modelId}
        disabled={disabled || cluster.isPending || models.length === 0}
        onChange={setModelId}
      />
      <div className="model-buttons">
        <button
          className="text-action"
          type="button"
          disabled={disabled || cluster.isPending || !modelId}
          onClick={() => { cluster.reset(); setConfirming(true) }}
        >Klāsterēt piemērus</button>
      </div>
      {modelsQuery.error && <p className="error" role="alert">{errorMessage(modelsQuery.error)}</p>}
    </div>
    {confirming && <ConfirmationDialog
      title="Klāsterēt piemērus"
      message="Modelis klāsterēs līdz 200 neapstiprinātiem piemēriem un var piedāvāt jaunas nozīmes. Vispirms apstrādās piemērus, kuriem vēl nav ne nozīmes, ne modeļa atzīmes. Modelim nosūta tikai piemērus, kuros var atzīmēt meklēto vārdu."
      progressMessage="Klāsterē piemērus…"
      error={errorMessage(cluster.error)}
      busy={cluster.isPending}
      onConfirm={handleCluster}
      onCancel={() => setConfirming(false)}
    />}
  </>
}
