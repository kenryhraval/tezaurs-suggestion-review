import { useState } from 'react'
import type { Example } from '../../api/types'
import { useQuery } from '@tanstack/react-query'
import { queries } from '../../api/queries'
import { EditDialog } from './EditDialog'
import { errorMessage } from '../../api/request'

type Props = {
  example: Pick<Example, 'senseId' | 'approved'>
  reviewId: string
  onSave: (senseId: string | null, approved: boolean) => Promise<void>
  onClose: () => void
}

export function ExampleEditDialog({ example, reviewId, onSave, onClose }: Props) {
  const { data: senses = [], isLoading: sensesLoading, isError: sensesFailed } = useQuery(queries.senses(reviewId))
  const [senseId, setSenseId] = useState(example.senseId ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  let readOnlyMessage = ''
  if (sensesLoading) {
    readOnlyMessage = 'Ielādē nozīmes…'
  } else if (sensesFailed) {
    readOnlyMessage = 'Neizdevās ielādēt nozīmes.'
  } else if (senses.length === 0) {
    readOnlyMessage = 'Vispirms pievienojiet nozīmi sadaļā “Nozīmju izpēte”. Tā pieejama pēc lietojuma atzīšanas.'
  }

  async function handleSave() {
    setSaving(true)
    setError('')
    try {
      const targetSenseId = senseId || null
      const approved = targetSenseId === example.senseId && example.approved
      await onSave(targetSenseId, approved)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās pārvietot piemēru.'))
    } finally {
      setSaving(false)
    }
  }

  return <EditDialog
    title="Piemēra nozīme"
    error={error}
    busy={saving}
    wide={false}
    editable={!readOnlyMessage}
    onSubmit={handleSave}
    onCancel={onClose}
  >
    {readOnlyMessage ? <p>{readOnlyMessage}</p> : <label>
      Nozīme
      <select
        className="custom-select custom-select-sm"
        value={senseId}
        disabled={saving}
        onChange={(event) => setSenseId(event.target.value)}
      >
        <option value="">Nav piesaistīts</option>
        {senses.map((sense) => <option key={sense.id} value={sense.id}>
          {sense.existingSenseId !== null ? 'Vārdnīcā: ' : ''}{sense.gloss}
        </option>)}
      </select>
    </label>}
    {!readOnlyMessage && example.approved && <p className="muted">Mainot nozīmi, piemērs būs jāapstiprina no jauna.</p>}
  </EditDialog>
}
