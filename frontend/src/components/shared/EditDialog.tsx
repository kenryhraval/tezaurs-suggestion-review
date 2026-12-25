import type { FormEvent, ReactNode } from 'react'
import { Dialog } from './Dialog'

type Props = {
  title: string
  error: string
  busy: boolean
  wide?: boolean
  editable?: boolean
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
  onCancel: () => void
  children: ReactNode
}

export function EditDialog({ title, error, busy, wide = true, editable = true, onSubmit, onCancel, children }: Props) {
  return (
    <Dialog title={title} size={wide ? 'wide' : undefined} busy={busy} onCancel={onCancel}>
      <form
        className="entry-draft-form"
        onSubmit={(event) => {
        event.preventDefault()
        if (!busy && editable) {
          onSubmit(event)
        }
      }}
      >
        {editable ? children : <fieldset disabled className="read-only-fields">{children}</fieldset>}
        {error && <p className="error" role="alert">{error}</p>}
        <div className="modal-footer">
          <button className="btn btn-sm btn-light border" disabled={busy} onClick={onCancel} type="button">{editable ? 'Atcelt' : 'Aizvērt'}</button>
          {editable && <button
            className="btn btn-sm dialog-primary-action"
            disabled={busy}
            aria-busy={busy}
            type="submit"
          >
            {busy ? 'Saglabā…' : 'Saglabāt'}
          </button>}
        </div>
      </form>
    </Dialog>
  )
}
