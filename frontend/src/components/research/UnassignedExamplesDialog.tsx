import type { Sense } from '../../api/types'
import { Dialog } from '../shared/Dialog'
import { SenseExamples } from './SenseExamples'

type Props = {
  reviewId: string
  examplesVersion: number
  senses: Sense[]
  busy: boolean
  editable: boolean
  onUpdateExample: (exampleId: string, senseId: string | null, approved: boolean) => Promise<void>
  onClose: () => void
}

export function UnassignedExamplesDialog({ onClose, ...examplesProps }: Props) {
  return <Dialog title="Nepiesaistītie piemēri" size="wide" busy={examplesProps.busy} onCancel={onClose}>
    <SenseExamples {...examplesProps} active />
    <div className="modal-footer">
      <button type="button" className="btn btn-sm btn-light border" disabled={examplesProps.busy} onClick={onClose}>
        Aizvērt
      </button>
    </div>
  </Dialog>
}
