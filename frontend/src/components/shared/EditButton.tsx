import editIcon from '../../assets/icons/edit.svg'
import { Icon } from './Icon'

type Props = {
  label: string
  disabled?: boolean
  onClick: () => void
}

export function EditButton({ label, disabled, onClick }: Props) {
  return (
    <button
      type="button"
      className="icon-button edit-button"
      title={label}
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
    >
      <Icon src={editIcon} />
    </button>
  )
}
