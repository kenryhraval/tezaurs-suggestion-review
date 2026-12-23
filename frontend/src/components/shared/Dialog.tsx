import { useEffect, useId, useRef, type ReactNode, type SyntheticEvent } from 'react'

type Props = {
  title: ReactNode
  busy: boolean
  size?: 'wide' | 'tall'
  scrollContent?: boolean
  showCloseButton?: boolean
  headerActions?: ReactNode
  onCancel: () => void
  children: ReactNode
}

export function Dialog({ title, busy, size, scrollContent = false, showCloseButton = false, headerActions, onCancel, children }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  const sizeClass = size ? ` ${size}-dialog` : ''
  const scrollClass = scrollContent || size === 'tall' ? ' scroll-content-dialog' : ''

  useEffect(() => {
    const dialog = dialogRef.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])

  function handleCancel(event: SyntheticEvent<HTMLDialogElement>) {
    event.preventDefault()
    if (!busy) {
      onCancel()
    }
  }

  return (
    <dialog
      className={`confirmation-dialog${sizeClass}${scrollClass}`}
      ref={dialogRef}
      aria-labelledby={titleId}
      onCancel={handleCancel}
    >
      <div className="modal-content">
        <div className="modal-header">
          <h3 className="modal-title h5" id={titleId} title={size === 'tall' && typeof title === 'string' ? title : undefined}>
            {title}
          </h3>
          {showCloseButton && <button
            className="icon-button dialog-close-button"
            type="button"
            aria-label="Aizvērt"
            disabled={busy}
            onClick={onCancel}
          >×</button>}
          {headerActions && <div className="dialog-header-actions">{headerActions}</div>}
        </div>
        <div className="modal-body">{children}</div>
      </div>
    </dialog>
  )
}
