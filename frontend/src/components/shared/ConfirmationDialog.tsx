import { useEffect, useRef, type FormEvent, type ReactNode } from 'react'
import { Dialog } from './Dialog'

type Props = {
  title?: string
  message: string
  // Shown with a spinner while the confirmed action runs
  progressMessage?: string
  error?: string
  busy: boolean
  destructive?: boolean
  onConfirm: () => void
  onCancel: () => void
  children?: ReactNode
}

export function ConfirmationDialog({ title = 'Apstiprināt izvēli', message, progressMessage, error, busy,
  destructive = false, onConfirm, onCancel, children }: Props) {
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
