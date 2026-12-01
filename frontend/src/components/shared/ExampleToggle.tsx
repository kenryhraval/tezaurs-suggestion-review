import bookmarkIcon from '../../assets/icons/bookmark.svg'
import bookmarkFilledIcon from '../../assets/icons/bookmark-filled.svg'
import checkIcon from '../../assets/icons/check.svg'
import { Icon } from './Icon'

type Props = {
  selected: boolean
  disabled: boolean
  label: string
  action?: 'save' | 'approve'
  onToggle?: () => void
}

export function ExampleToggle({ selected, disabled, label, action = 'save', onToggle }: Props) {
  const approving = action === 'approve'
  const icon = approving ? checkIcon : selected ? bookmarkFilledIcon : bookmarkIcon

  return <button
    className={approving ? 'example-toggle example-toggle-approval' : 'example-toggle'}
    type="button"
    aria-pressed={selected}
    aria-label={label}
    title={label}
    disabled={disabled || onToggle === undefined}
    onClick={onToggle}
  >
    <Icon src={icon} large />
  </button>
}
