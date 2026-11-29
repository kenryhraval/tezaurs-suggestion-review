import { useEffect, useState, type ReactNode } from 'react'
import * as entriesApi from '../../api/entries'
import type { EntryDraft, LexemeDraft, SaveEntryDraft, SaveLexemeDraft, TezaursFormOptions } from '../../api/types'
import { EntryHeading } from '../tezaurs/EntryHeading'
import { EntryActions, LexemeActions } from '../tezaurs/TezaursActions'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { EntryEditDialog } from './EntryEditDialog'
import { LexemeEditDialog } from './LexemeEditDialog'
import { buildLexemeSaveRequest } from './formValues'

type Props = {
  reviewId: string
  options: TezaursFormOptions | null
  children?: ReactNode
  defaultOpen: boolean
  complete: boolean
  editable: boolean
}

export function EntryDraftForm({ reviewId, options, children, editable, defaultOpen, complete }: Props) {
  const [expanded, setExpanded] = useState(defaultOpen)
  const [entry, setEntry] = useState<EntryDraft | null>(null)
  const [loading, setLoading] = useState(true)
  const [editingEntry, setEditingEntry] = useState(false)
  const [editingLexeme, setEditingLexeme] = useState<LexemeDraft | null>(null)
  const [deletingLexeme, setDeletingLexeme] = useState<LexemeDraft | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()

    async function loadEntry() {
      let savedEntry: EntryDraft | null = null
      let loadError: string | null = null

      try {
        savedEntry = await entriesApi.getEntry(reviewId, controller.signal)
      } catch (cause) {
        loadError = cause instanceof Error ? cause.message : 'Neizdevās ielādēt šķirkli.'
      }

      if (controller.signal.aborted) return

      if (loadError === null) {
        setEntry(savedEntry)
      } else {
        setError(loadError)
      }
      setLoading(false)
    }

    loadEntry()
    return () => controller.abort()
  }, [reviewId])

  function applySavedLexeme(saved: LexemeDraft) {
    setEntry((current) => current ? { ...current,
      lexemes: current.lexemes.some((lexeme) => lexeme.id === saved.id)
        ? current.lexemes.map((lexeme) => lexeme.id === saved.id ? saved : { ...lexeme, primary: saved.primary ? false : lexeme.primary })
        : [...current.lexemes.map((lexeme) => ({ ...lexeme, primary: saved.primary ? false : lexeme.primary })), saved],
    } : current)
  }

  async function handleSaveEntry(request: SaveEntryDraft) {
    setEntry(await entriesApi.updateEntry(reviewId, request))
  }

  async function handleSaveLexeme(request: SaveLexemeDraft) {
    if (!editingLexeme) return
    const saved = editingLexeme.id
      ? await entriesApi.updateLexeme(reviewId, editingLexeme.id, request)
      : await entriesApi.createLexeme(reviewId, request)
    applySavedLexeme(saved)
  }

  async function handleSetPrimaryLexeme(id: string) {
    const lexeme = entry?.lexemes.find((item) => item.id === id)
    if (!lexeme || lexeme.primary) return
    setSaving(true)
    setError('')
    try {
      applySavedLexeme(await entriesApi.updateLexeme(reviewId, id, buildLexemeSaveRequest({ ...lexeme, primary: true })))
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt galveno leksēmu.')
    } finally {
      setSaving(false)
    }
  }

  function openNewLexemeForm() {
    if (!options) return
    setEditingLexeme({ id: null, lemma: '', primary: false, roleId: options.lexemeRoles[0]?.id ?? 1,
      paradigmId: null, stem1: null, stem2: null, stem3: null, pronunciations: [], flags: {} })
  }

  async function handleDeleteLexeme() {
    if (!deletingLexeme?.id) return
    setSaving(true)
    setError('')
    try {
      await entriesApi.deleteLexeme(reviewId, deletingLexeme.id)
      setEntry((current) => current ? { ...current, lexemes: current.lexemes.filter((lexeme) => lexeme.id !== deletingLexeme.id) } : current)
      setDeletingLexeme(null)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās dzēst leksēmu.')
    } finally {
      setSaving(false)
    }
  }

  return <details
    open={expanded}
    onToggle={(event) => setExpanded(event.currentTarget.open)}
    className="entry-draft-section existing-entry review-section"
  >
    <summary className={!expanded && complete ? 'section-title confirmed' : 'section-title'}>5. Labojumu melnraksts</summary>
    {loading && <p className="muted">Ielādē šķirkli...</p>}
    {!loading && !entry && !error && <p className="muted">Šķirkļa melnraksts vēl nav izveidots.</p>}
    {error && !deletingLexeme && <p className="error" role="alert">{error}</p>}
    {entry && <>
      <div className="draft-heading">
        <EntryActions
          onEdit={options && !saving ? () => setEditingEntry(true) : undefined}
          onAddLexeme={editable && options && !saving ? openNewLexemeForm : undefined}
          readOnly={!editable}
        />
        <EntryHeading heading={entry.heading} humanKey={entry.humanKey} />
      </div>
      {entry.lexemes.length > 1 && <label>Galvenā leksēma
        <select
          className="custom-select custom-select-sm"
          disabled={!editable || saving}
          value={entry.lexemes.find((lexeme) => lexeme.primary)?.id ?? ''}
          onChange={(event) => handleSetPrimaryLexeme(event.target.value)}
        >
          {entry.lexemes.map((lexeme) => <option key={lexeme.id} value={lexeme.id ?? ''}>{lexeme.lemma}</option>)}
        </select>
      </label>}
      {entry.lexemes.map((lexeme) => <div className="draft-lexeme" key={lexeme.id}>
        <LexemeActions
          onEdit={options && !saving ? () => setEditingLexeme(lexeme) : undefined}
          readOnly={!editable}
          onDelete={editable && !saving && entry.lexemes.length > 1 && !lexeme.primary
            ? () => { setError(''); setDeletingLexeme(lexeme) } : undefined}
        />
        <strong>{lexeme.lemma}</strong>
      </div>)}
    </>}
    {children}
    {editingEntry && entry && options && <EntryEditDialog
      entry={entry}
      options={options}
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
      busy={saving}
      error={error}
      onConfirm={handleDeleteLexeme}
      onCancel={() => setDeletingLexeme(null)}
    />}
  </details>
}
