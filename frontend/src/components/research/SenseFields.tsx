import type { Sense } from '../../api/types'
import { TezaursGloss } from '../tezaurs/TezaursGloss'

type Props = {
  gloss: string
  parentSenseId: string
  parentOptions: Sense[]
  busy: boolean
  editable: boolean
  glossReadOnly?: boolean
  onGlossChange: (gloss: string) => void
  onParentChange: (parentSenseId: string) => void
}

export function SenseFields({ gloss, parentSenseId, parentOptions, busy, editable, glossReadOnly = false,
  onGlossChange, onParentChange }: Props) {
  return <>
    {glossReadOnly ? <div className="sense-dialog-gloss">
      Skaidrojums
      <p><TezaursGloss gloss={gloss} /></p>
    </div> : <label className="sense-dialog-gloss">
      Skaidrojums
      <textarea
        className="form-control form-control-sm"
        rows={4}
        maxLength={10000}
        autoFocus
        readOnly={!editable}
        disabled={busy}
        value={gloss}
        onChange={(event) => onGlossChange(event.target.value)}
      />
    </label>}
    {!glossReadOnly && (parentOptions.length > 0 || parentSenseId) && <label>
      Virsnozīme
      <select
        className="custom-select custom-select-sm"
        value={parentSenseId}
        disabled={busy || !editable}
        onChange={(event) => onParentChange(event.target.value)}
      >
        <option value="">Nav – patstāvīga nozīme</option>
        {parentOptions.map((parent) => <option key={parent.id} value={parent.id}>
          {parent.existingSenseId !== null ? 'Tēzaurā: ' : ''}{parent.gloss}
        </option>)}
      </select>
    </label>}
  </>
}
