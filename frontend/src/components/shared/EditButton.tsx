import editIcon from '../../assets/icons/edit.svg'
import infoIcon from '../../assets/icons/info.svg'
import { Icon } from './Icon'

type Props = {
  label: string
  disabled?: boolean
  onClick: () => void
  className?: string
  icon?: 'edit' | 'info'
}

export function EditButton({ label, disabled, onClick, className = 'icon-button', icon = 'edit' }: Props) {
  return (
    <button
      type="button"
      className={`${className} edit-button`}
      title={label}
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
    >
      <Icon src={icon === 'info' ? infoIcon : editIcon} />
    </button>
  )
}
