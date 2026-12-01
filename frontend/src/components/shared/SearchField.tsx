import { useRef } from 'react'
import closeIcon from '../../assets/icons/close.svg'
import searchIcon from '../../assets/icons/search.svg'
import { Icon } from './Icon'

type Props = {
  id?: string
  required?: boolean
  minLength?: number
  maxLength?: number
  disabled?: boolean
  label: string
  value: string
  searching?: boolean
  onChange: (value: string) => void
}

export function SearchField({ label, value, searching, onChange, ...inputProps }: Props) {
  const inputRef = useRef<HTMLInputElement>(null)

  function handleClear() {
    onChange('')
    inputRef.current?.focus()
  }

  return (
    <div className="search-field">
      <input
        {...inputProps}
        ref={inputRef}
        className="form-control form-control-sm"
        type="search"
        aria-label={inputProps.id ? undefined : label}
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
      {value && (
        <button className="icon-button search-field-clear" type="button" aria-label="Notīrīt meklējumu"
          disabled={inputProps.disabled} onClick={handleClear}>
          <Icon src={closeIcon} />
        </button>
      )}
      <button className="icon-button search-field-submit" type="submit" aria-label={label}
        disabled={inputProps.disabled || searching}>
        <Icon src={searchIcon} />
      </button>
    </div>
  )
}
