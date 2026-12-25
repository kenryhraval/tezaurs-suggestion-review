import { useState } from 'react'
import type { Example, Sense } from '../../api/types'
import { EditDialog } from './EditDialog'
import { errorMessage } from '../../api/request'

type Props = {
  example: Pick<Example, 'senseId' | 'approved'>
  senses: Sense[]
  // Only where the senses may still be loading
  sensesLoading?: boolean
  sensesError?: string
  onSave: (senseId: string | null, approved: boolean) => Promise<void>
  onClose: () => void
}

export function ExampleEditDialog({ example, senses, sensesLoading = false, sensesError = '', onSave, onClose }: Props) {
  const [senseId, setSenseId] = useState(example.senseId ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  let readOnlyMessage = ''
  if (sensesLoading) {
    readOnlyMessage = 'Ielādē nozīmes…'
  } else if (sensesError) {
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
