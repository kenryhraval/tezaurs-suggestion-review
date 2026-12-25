import { Dialog } from '../shared/Dialog'
import { SenseExamples } from './SenseExamples'

type Props = {
  reviewId: string
  busy: boolean
  editable: boolean
  onClose: () => void
}

export function UnassignedExamplesDialog({ onClose, ...examplesProps }: Props) {
  return <Dialog title="Nepiesaistītie piemēri" size="tall" busy={examplesProps.busy} showCloseButton onCancel={onClose}>
    <SenseExamples {...examplesProps} active />
  </Dialog>
}
