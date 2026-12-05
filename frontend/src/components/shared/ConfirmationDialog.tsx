import { useEffect, useRef, type FormEvent, type ReactNode } from 'react'
import { Dialog } from './Dialog'

type Props = {
  message: string
  title?: string
  children?: ReactNode
  busy: boolean
  destructive?: boolean
  progressMessage?: string
  error?: string
  onConfirm: () => void
  onCancel: () => void
}

export function ConfirmationDialog({
  message, title = 'Apstiprināt izvēli', children, busy, destructive = false, progressMessage, error, onConfirm, onCancel,
}: Props) {
  const confirmButtonRef = useRef<HTMLButtonElement>(null)
  const cancelButtonRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!busy) {
      const button = destructive ? cancelButtonRef : confirmButtonRef
      button.current?.focus({ focusVisible: true })
    }
  }, [busy, destructive])

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!busy) {
      onConfirm()
    }
  }

  return (
    <Dialog title={title} busy={busy} onCancel={onCancel}>
      <form onSubmit={handleSubmit}>
        {message && <p className={destructive ? 'destructive-confirmation-message' : undefined}>{message}</p>}
        {children}
        {progressMessage && (
          <div role="status">
            {busy && (
              <p className="muted d-flex align-items-center">
                <span className="spinner-border spinner-border-sm mr-2" aria-hidden="true" />
                {progressMessage}
              </p>
            )}
          </div>
        )}
        {error && <p className="error" role="alert">{error}</p>}
        <div className="modal-footer">
          <button ref={cancelButtonRef} className="btn btn-sm btn-light border" disabled={busy}
            onClick={onCancel} type="button">Atcelt</button>
          <button
            ref={confirmButtonRef}
            className={`btn btn-sm ${destructive ? 'dialog-destructive-action' : 'dialog-primary-action'}`}
            aria-busy={busy}
            disabled={busy}
            type="submit"
          >{destructive ? 'APSTIPRINĀT' : 'Apstiprināt'}</button>
        </div>
      </form>
    </Dialog>
  )
}
