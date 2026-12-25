import { useState } from 'react'
import { EditDialog } from '../shared/EditDialog'
import { SenseFields } from './SenseFields'
import { useQuery } from '@tanstack/react-query'
import { queries } from '../../api/queries'
import { errorMessage } from '../../api/request'

type Props = {
  reviewId: string
  onSave: (gloss: string, parentSenseId: string | null) => Promise<void>
  onClose: () => void
}

export function CreateSenseDialog({ reviewId, onSave, onClose }: Props) {
  const { data: senses = [] } = useQuery(queries.senses(reviewId))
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
