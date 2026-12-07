import { useState } from 'react'
import type { Sense } from '../../api/types'
import { EditDialog } from '../shared/EditDialog'
import { SenseFields } from './SenseFields'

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
      setError(cause instanceof Error ? cause.message : 'Darbību neizdevās saglabāt.')
    } finally {
      setSaving(false)
    }
  }

  return <EditDialog title="Pievienot nozīmi" wide={false} busy={saving} error={error} onSubmit={handleSave} onCancel={onClose}>
    <SenseFields
      gloss={gloss}
      parentSenseId={parentSenseId}
      parentOptions={senses.filter((sense) => sense.parentSenseId === null)}
      busy={saving}
      editable
      onGlossChange={setGloss}
      onParentChange={setParentSenseId}
    />
  </EditDialog>
}
