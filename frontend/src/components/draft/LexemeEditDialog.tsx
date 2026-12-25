import { useState } from 'react'
import type { Lexeme, SaveLexeme, TezaursFormOptions } from '../../api/types'
import { EditDialog } from '../shared/EditDialog'
import { errorMessage } from '../../api/request'
import * as entriesApi from '../../api/entries'
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  reviewId: string
  initialLexeme: Lexeme
  options: TezaursFormOptions
  editable: boolean
  onClose: () => void
}

const stemFields = [
  { name: 'stem1', label: 'Pamatformas celms' },
  { name: 'stem2', label: 'Tagadnes celms' },
  { name: 'stem3', label: 'Pagātnes celms' },
] as const

export function LexemeEditDialog({ reviewId, initialLexeme, options, editable, onClose }: Props) {
  const [lexeme, setLexeme] = useState(initialLexeme)

  // A lexeme without an id is new
  const save = useReviewMutation(reviewId, (request: SaveLexeme) => initialLexeme.id
    ? entriesApi.updateLexeme(reviewId, initialLexeme.id, request)
    : entriesApi.createLexeme(reviewId, request))

  const paradigm = options.paradigms.find((item) => item.id === lexeme.paradigmId)

  function handleSave() {
    save.mutate(lexeme, { onSuccess: onClose })
  }

  return <EditDialog
    title={editable ? (initialLexeme.id ? 'Labot leksēmu' : 'Pievienot leksēmu') : 'Leksēmas dati'}
    error={errorMessage(save.error)}
    busy={save.isPending}
    editable={editable}
    onSubmit={handleSave}
    onCancel={onClose}
  >
    <label>Pamatforma
      <input
        className="form-control form-control-sm"
        autoFocus
        maxLength={255}
        required
        value={lexeme.lemma}
        onChange={(event) => setLexeme({ ...lexeme, lemma: event.target.value })}
      />
    </label>
    <label>Loma šķirklī
      <select
        className="custom-select custom-select-sm"
        value={lexeme.roleId}
        onChange={(event) => setLexeme({ ...lexeme, roleId: Number(event.target.value) })}
      >
        {options.lexemeRoles.map((role) => <option key={role.id} value={role.id}>{role.label || role.code}</option>)}
      </select>
    </label>
    <label>Paradigma
      <select
        className="custom-select custom-select-sm"
        value={lexeme.paradigmId ?? ''}
        onChange={(event) => setLexeme({ ...lexeme, paradigmId: event.target.value ? Number(event.target.value) : null })}
      >
        <option value="">Nav izvēlēta</option>
        {options.paradigms.map((item) => <option key={item.id} value={item.id}>{item.code}: {item.label}</option>)}
      </select>
    </label>
    {paradigm && <div className="stem-fields">
      {stemFields.slice(0, Math.max(1, paradigm.stems)).map((field) => <label key={field.name}>{field.label}
        <input
          className="form-control form-control-sm"
          value={lexeme[field.name] ?? ''}
          onChange={(event) => setLexeme({ ...lexeme, [field.name]: event.target.value || null })}
        />
      </label>)}
    </div>}
  </EditDialog>
}
