import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import * as entriesApi from '../../api/entries'
import type { EntryType, Lexeme, SaveEntry, SaveLexeme } from '../../api/types'
import trashIcon from '../../assets/icons/trash.svg'
import starIcon from '../../assets/icons/star.svg'
import starFilledIcon from '../../assets/icons/star-filled.svg'
import { EntryHeading } from '../tezaurs/EntryHeading'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { Icon } from '../shared/Icon'
import { EntryEditDialog } from './EntryEditDialog'
import { LexemeEditDialog } from './LexemeEditDialog'
import { buildLexemeSaveRequest } from './formValues'
import { errorMessage } from '../../api/request'
import { useRefreshReview } from '../../api/queryClient'
import { queries } from '../../api/queries'

const ENTRY_TYPE_LABELS: Record<EntryType, string> = {
  WORD: 'Vārds',
  MULTIWORD_EXPRESSION: 'Stabils vārdu savienojums',
  WORD_PART: 'Vārda daļa',
}

type Props = {
  reviewId: string
  editable: boolean
}

export function EntryForm({ reviewId, editable }: Props) {
  const entryQuery = useQuery(queries.entryDraft(reviewId))
  const optionsQuery = useQuery(queries.formOptions)
  const entry = entryQuery.data ?? null
  const loading = entryQuery.isLoading
  const options = optionsQuery.data ?? null
  const optionsError = optionsQuery.error ? errorMessage(optionsQuery.error, 'Neizdevās ielādēt formas izvēlnes.') : ''
  const refreshReview = useRefreshReview(reviewId)

  const [editingEntry, setEditingEntry] = useState(false)
  const [editingLexeme, setEditingLexeme] = useState<Lexeme | null>(null)
  const [deletingLexeme, setDeletingLexeme] = useState<Lexeme | null>(null)
  const [saving, setSaving] = useState(false)
  const [actionError, setError] = useState('')
  const error = actionError || (entryQuery.error ? errorMessage(entryQuery.error, 'Neizdevās ielādēt šķirkli.') : '')

  async function handleSaveEntry(request: SaveEntry) {
    await entriesApi.updateEntry(reviewId, request)
    await refreshReview()
  }

  async function handleSaveLexeme(request: SaveLexeme) {
    if (!editingLexeme) return
    if (editingLexeme.id) {
      await entriesApi.updateLexeme(reviewId, editingLexeme.id, request)
    } else {
      await entriesApi.createLexeme(reviewId, request)
    }
    await refreshReview()
  }

  async function handleSetPrimaryLexeme(id: string) {
    const lexeme = entry?.lexemes.find((item) => item.id === id)
    if (!lexeme || lexeme.primary) return
    setSaving(true)
    setError('')
    try {
      await entriesApi.updateLexeme(reviewId, id, buildLexemeSaveRequest({ ...lexeme, primary: true }))
      await refreshReview()
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās mainīt galveno leksēmu.'))
    } finally {
      setSaving(false)
    }
  }

  // Short grammar summary, e.g. "verbs · 15: …"; empty when nothing is set.
  function describeLexeme(lexeme: Lexeme) {
    const role = options?.lexemeRoles.find((item) => item.id === lexeme.roleId)?.label
    const paradigm = options?.paradigms.find((item) => item.id === lexeme.paradigmId)
    return [role, paradigm && `${paradigm.code}: ${paradigm.label}`].filter(Boolean).join(' · ')
  }

  function openNewLexemeForm() {
    if (!options) return
    setEditingLexeme({ id: null, lemma: '', primary: false, roleId: options.lexemeRoles[0]?.id ?? 1,
      paradigmId: null, stem1: null, stem2: null, stem3: null })
  }

  async function handleDeleteLexeme() {
    if (!deletingLexeme?.id) return
    setSaving(true)
    setError('')
    try {
      await entriesApi.deleteLexeme(reviewId, deletingLexeme.id)
      await refreshReview()
      setDeletingLexeme(null)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās dzēst leksēmu.'))
    } finally {
      setSaving(false)
    }
  }

  return <>
    {loading && <p className="muted" role="status">Ielādē šķirkli…</p>}
    {!loading && !entry && !error && <p className="muted">Šķirkļa melnraksts vēl nav izveidots.</p>}
    {error && !deletingLexeme && <p className="error" role="alert">{error}</p>}
    {optionsError && <p className="error" role="alert">{optionsError}</p>}
    {/* Same rows as the sense list in 4.2: the entry, with its lexemes nested below like subsenses. */}
    {entry && <div className="sense-groups">
      <div className="sense-group">
        <div className="sense-row">
          <button type="button" className="sense-row-content" aria-haspopup="dialog"
            title={editable ? 'Labot šķirkli' : 'Skatīt šķirkli'} disabled={saving}
            onClick={() => setEditingEntry(true)}>
            <span className="sense-row-description">
              <EntryHeading heading={entry.heading} humanKey={entry.humanKey} />
              <span className="sense-row-label">{ENTRY_TYPE_LABELS[entry.type]}</span>
            </span>
          </button>
        </div>

        <div className="sense-subsenses">
          {entry.lexemes.map((lexeme) => <div className="sense-row" key={lexeme.id}>
            <button type="button" className="sense-row-content" aria-haspopup="dialog"
              title={`${editable ? 'Labot' : 'Skatīt'} leksēmu`} disabled={!options || saving}
              onClick={() => setEditingLexeme(lexeme)}>
              <span className="sense-row-description">
                {lexeme.lemma}
                {lexeme.primary && <span className="sense-row-label sense-row-label-approved">galvenā</span>}
                {describeLexeme(lexeme) && <span className="sense-row-label">{describeLexeme(lexeme)}</span>}
              </span>
            </button>
            <button
              type="button"
              className="icon-button sense-row-action"
              title="Padarīt par galveno leksēmu"
              aria-label={`Padarīt “${lexeme.lemma}” par galveno leksēmu`}
              aria-pressed={lexeme.primary}
              disabled={!editable || saving || lexeme.primary}
              onClick={() => lexeme.id && handleSetPrimaryLexeme(lexeme.id)}
            ><Icon src={lexeme.primary ? starFilledIcon : starIcon} /></button>
            {/* The main lexeme can't be deleted; make another one main first. */}
            <button
              type="button"
              className="icon-button sense-row-action"
              title={lexeme.primary ? 'Galveno leksēmu nevar dzēst' : 'Dzēst leksēmu'}
              aria-label={`Dzēst leksēmu “${lexeme.lemma}”`}
              aria-haspopup="dialog"
              disabled={!editable || saving || lexeme.primary}
              onClick={() => { setError(''); setDeletingLexeme(lexeme) }}
            ><Icon src={trashIcon} /></button>
          </div>)}
        </div>
      </div>
    </div>}
    {entry && editable && <div className="sense-workspace-actions">
      <button type="button" className="text-action" disabled={!options || saving}
        onClick={openNewLexemeForm}>Pievienot leksēmu</button>
    </div>}
    {editingEntry && entry && <EntryEditDialog
      entry={entry}
      editable={editable}
      onSave={handleSaveEntry}
      onClose={() => setEditingEntry(false)}
    />}
    {editingLexeme && options && <LexemeEditDialog
      initialLexeme={editingLexeme}
      options={options}
      editable={editable}
      onSave={handleSaveLexeme}
      onClose={() => setEditingLexeme(null)}
    />}
    {deletingLexeme && <ConfirmationDialog
      message={`Dzēst leksēmu “${deletingLexeme.lemma}” no melnraksta?`}
      error={error}
      busy={saving}
      onConfirm={handleDeleteLexeme}
      onCancel={() => setDeletingLexeme(null)}
    />}
  </>
}
