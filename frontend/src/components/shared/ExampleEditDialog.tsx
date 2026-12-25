import { useState } from 'react'
import type { Example } from '../../api/types'
import { useQuery } from '@tanstack/react-query'
import { queries } from '../../api/queries'
import { EditDialog } from './EditDialog'
import { errorMessage } from '../../api/request'
import * as examplesApi from '../../api/examples'
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  example: Pick<Example, 'id' | 'senseId' | 'approved'>
  reviewId: string
  onClose: () => void
}

export function ExampleEditDialog({ example, reviewId, onClose }: Props) {
  const [senseId, setSenseId] = useState(example.senseId ?? '')

  const { data: senses = [], isLoading: sensesLoading, isError: sensesFailed } = useQuery(queries.senses(reviewId))

  const save = useReviewMutation(reviewId, (targetSenseId: string | null) =>
    // Moving an example to another sense removes its approval
    examplesApi.updateExample(reviewId, example.id, targetSenseId, targetSenseId === example.senseId && example.approved))

  let readOnlyMessage = ''

  if (sensesLoading) {
    readOnlyMessage = 'Ielādē nozīmes…'
  } else if (sensesFailed) {
    readOnlyMessage = 'Neizdevās ielādēt nozīmes.'
  } else if (senses.length === 0) {
    readOnlyMessage = 'Vispirms pievienojiet nozīmi sadaļā “Nozīmju izpēte”. Tā pieejama pēc lietojuma atzīšanas.'
  }

  function handleSave() {
    save.mutate(senseId || null, { onSuccess: onClose })
  }

  return <EditDialog
    title="Piemēra nozīme"
    error={errorMessage(save.error)}
    busy={save.isPending}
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
        disabled={save.isPending}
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
