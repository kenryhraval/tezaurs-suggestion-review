import { useState } from 'react'
import type { Entry, EntryType, SaveEntry } from '../../api/types'
import { EditDialog } from '../shared/EditDialog'
import { errorMessage } from '../../api/request'
import * as entriesApi from '../../api/entries'
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  reviewId: string
  entry: Entry
  editable: boolean
  onClose: () => void
}

export function EntryEditDialog({ reviewId, entry, editable, onClose }: Props) {
  const [form, setForm] = useState<SaveEntry>(entry)

  const save = useReviewMutation(reviewId, (request: SaveEntry) => entriesApi.updateEntry(reviewId, request))

  function handleSave() {
    save.mutate(form, { onSuccess: onClose })
  }

  return <EditDialog
    title={editable ? 'Labot šķirkli' : 'Šķirkļa dati'}
    error={errorMessage(save.error)}
    busy={save.isPending}
    editable={editable}
    onSubmit={handleSave}
    onCancel={onClose}
  >
    <fieldset>
      <legend>Šķirklis</legend>
      <label>Šķirkļa vārds
        <input
          className="form-control form-control-sm"
          autoFocus
          maxLength={255}
          required
          value={form.heading}
          onChange={(event) => setForm({ ...form, heading: event.target.value })}
        />
      </label>
      <label>Šķirkļa tips
        <select
          className="custom-select custom-select-sm"
          value={form.type}
          onChange={(event) => setForm({ ...form, type: event.target.value as EntryType })}
        >
          <option value="WORD">Vārds</option>
          <option value="MULTIWORD_EXPRESSION">Stabils vārdu savienojums</option>
          <option value="WORD_PART">Vārda daļa</option>
        </select>
      </label>
    </fieldset>
    <fieldset>
      <legend>Papildu informācija</legend>
      <label>Cilme<textarea
        className="form-control form-control-sm"
        rows={2}
        value={form.etymology ?? ''}
        onChange={(event) => setForm({ ...form, etymology: event.target.value })}
      /></label>
      <label>Normatīvais komentārs<textarea
        className="form-control form-control-sm"
        rows={2}
        value={form.normativeComment ?? ''}
        onChange={(event) => setForm({ ...form, normativeComment: event.target.value })}
      /></label>
      <label>Zinātniskais nosaukums<input
        className="form-control form-control-sm"
        value={form.scientificName ?? ''}
        onChange={(event) => setForm({ ...form, scientificName: event.target.value })}
      /></label>
      <label>Avots<input
        className="form-control form-control-sm"
        value={form.source ?? ''}
        onChange={(event) => setForm({ ...form, source: event.target.value })}
      /></label>
      <label>Iekšējās piezīmes<textarea
        className="form-control form-control-sm"
        rows={3}
        value={form.notes ?? ''}
        onChange={(event) => setForm({ ...form, notes: event.target.value })}
      /></label>
    </fieldset>
  </EditDialog>
}
