import type { ModelOptionResponse } from '../../api/types'

type Props = {
  models: ModelOptionResponse[]
  value: string
  disabled: boolean
  onChange: (modelId: string) => void
}

export function ModelSelector({ models, value, disabled, onChange }: Props) {
  const selectedModelId = models.find((model) => model.id === value)?.id ?? ''

  return (
    <select
      className="custom-select custom-select-sm sense-model-select"
      aria-label="MI modelis"
      value={selectedModelId}
      disabled={disabled || models.length === 0}
      onChange={(event) => onChange(event.target.value)}
    >
      <option value="" disabled>{models.length ? 'Izvēlieties modeli' : 'MI modeļi nav pieejami'}</option>
      {models.map((model) => <option key={model.id} value={model.id}>{model.label}</option>)}
    </select>
  )
}
