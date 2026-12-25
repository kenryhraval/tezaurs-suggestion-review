import { useState } from 'react'
import type { Sense } from '../../api/types'
import { EditDialog } from '../shared/EditDialog'
import { SenseFields } from './SenseFields'
import { errorMessage } from '../../api/request'

type Props = {
  senses: Sense[]
  onSave: (gloss: string, parentSenseId: string | null) => Promise<void>
  onClose: () => void
}

export function CreateSenseDialog({ senses, onSave, onClose }: Props) {
  const [gloss, setGloss] = useState('')
  const [parentSenseId, setParentSenseId] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function handleSave() {
    const definition = gloss.trim()
    if (!definition) {
      setError('Norādiet skaidrojumu.')
      return
    }

    setSaving(true)
    setError('')
    try {
      await onSave(definition, parentSenseId || null)
      onClose()
    } catch (cause) {
      setError(errorMessage(cause, 'Darbību neizdevās saglabāt.'))
    } finally {
      setSaving(false)
    }
  }

  return <EditDialog title="Pievienot nozīmi" error={error} busy={saving} wide={false} onSubmit={handleSave} onCancel={onClose}>
    <SenseFields
      gloss={gloss}
      parentSenseId={parentSenseId}
      parentOptions={senses.filter((sense) => sense.parentSenseId === null)}
      busy={saving}
      onGlossChange={setGloss}
      onParentChange={setParentSenseId}
    />
  </EditDialog>
}
