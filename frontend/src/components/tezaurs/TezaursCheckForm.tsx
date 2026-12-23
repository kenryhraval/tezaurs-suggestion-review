import { useEffect, useId, useState, type FormEvent } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import * as tezaursApi from '../../api/tezaurs'
import type { TezaursEntryCandidate, ReviewType, SaveMeaningDecision, SaveReviewType } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { SearchField } from '../shared/SearchField'
import { TezaursEntryLink } from './TezaursEntryLink'
import { TezaursSensePreview } from './TezaursSensePreview'

type Props = {
  reviewedTerm: string
  reviewType: ReviewType
  savedMeaningExists: boolean | null
  matchedEntryId: number | null
  matchedEntry: TezaursEntryCandidate | null
  entryLoading: boolean
  readOnly: boolean
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
  onSaveSelection: (selection: SaveReviewType) => Promise<void>
  onSaveMeaningDecision: (decision: SaveMeaningDecision) => Promise<void>
}

type Confirmation =
  | { kind: 'selection', selection: SaveReviewType }
  | { kind: 'meaning', decision: SaveMeaningDecision }

export function TezaursCheckForm({
  reviewedTerm,
  reviewType,
  savedMeaningExists,
  matchedEntryId,
  matchedEntry,
  entryLoading,
  readOnly,
  expanded,
  onExpandedChange,
  onSaveSelection,
  onSaveMeaningDecision,
}: Props) {
  const [candidates, setCandidates] = useState<TezaursEntryCandidate[]>([])
  const loading = entryLoading && matchedEntryId !== null
  const [serverError, setServerError] = useState('')
  const [pendingEntry, setPendingEntry] = useState<TezaursEntryCandidate | null>(null)
  const searchId = useId()
  const [submittedSearch, setSubmittedSearch] = useState<{ term: string } | null>(null)
  const [query, setQuery] = useState(reviewedTerm)
  const [searching, setSearching] = useState(false)
  const [searchError, setSearchError] = useState('')
  const [saving, setSaving] = useState(false)
  const [confirmation, setConfirmation] = useState<Confirmation | null>(null)
  const pending = readOnly ? null : pendingEntry
  const selectedEntryId = pending?.id ?? matchedEntryId
  const candidateInResults = candidates.find((candidate) => candidate.id === selectedEntryId)
  const selectedCandidate = candidateInResults ?? pending ?? matchedEntry
  const entryConfirmed = !pending && matchedEntryId !== null

  const exactMatchesFirst = [...candidates].sort((first, second) => {
    const term = submittedSearch?.term.toLocaleLowerCase('lv')
    return Number(second.heading.toLocaleLowerCase('lv') === term)
      - Number(first.heading.toLocaleLowerCase('lv') === term)
  })
  const displayedCandidates = selectedCandidate && !candidateInResults
    ? [selectedCandidate, ...exactMatchesFirst] : exactMatchesFirst

  useEffect(() => {
    if (!submittedSearch) return

    const controller = new AbortController()

    async function searchEntries(term: string) {
      try {
        const loaded = await tezaursApi.searchEntries(term, controller.signal)
        if (!controller.signal.aborted) setCandidates(loaded)
      } catch (cause) {
        if (!controller.signal.aborted) {
          setSearchError(cause instanceof Error ? cause.message : 'Neizdevās pārbaudīt vārdnīcā.')
        }
      } finally {
        if (!controller.signal.aborted) setSearching(false)
      }
    }

    void searchEntries(submittedSearch.term)
    return () => controller.abort()
  }, [submittedSearch])

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const term = query.trim()
    if (!term) return

    setCandidates([])
    setSearchError('')
    setSearching(true)
    setSubmittedSearch({ term })
  }

  function cancelConfirmation() {
    if (confirmation?.kind === 'selection') setPendingEntry(null)
    setConfirmation(null)
    setServerError('')
  }

  function selectEntryCandidate(candidate: TezaursEntryCandidate) {
    setPendingEntry(candidate.id === matchedEntryId ? null : candidate)
  }

  function confirmEntry() {
    if (pending) {
      requestSelection({ type: 'SENSE', matchedEntryId: pending.id })
    }
  }

  function selectNoMatchingEntry() {
    if (reviewType === 'ENTRY') {
      setPendingEntry(null)
      return
    }
    requestSelection({ type: 'ENTRY', matchedEntryId: null })
  }

  function selectMeaningMatch(meaningExists: boolean) {
    if (!entryConfirmed || matchedEntryId === null || (!meaningExists && savedMeaningExists === false)) return
    const decision = { matchedEntryId, meaningAlreadyExists: meaningExists }
    if (meaningExists) {
      setServerError('')
      setConfirmation({ kind: 'meaning', decision })
    } else {
      void save(() => onSaveMeaningDecision(decision))
    }
  }

  function requestSelection(selection: SaveReviewType) {
    const resetWork = reviewType !== 'UNKNOWN'
      && (reviewType !== selection.type || matchedEntryId !== selection.matchedEntryId)

    if (resetWork) {
      setServerError('')
      setConfirmation({ kind: 'selection', selection })
    } else {
      void save(() => onSaveSelection(selection))
    }
  }

  async function save(action: () => Promise<void>) {
    if (readOnly || saving) {
      return
    }
    setSaving(true)
    setServerError('')
    try {
      await action()
      setPendingEntry(null)
      setConfirmation(null)
    } catch (cause) {
      setServerError(cause instanceof Error ? cause.message : 'Neizdevās saglabāt izvēli.')
    } finally {
      setSaving(false)
    }
  }

  const alreadyExistsMessage = 'Perēklis pāries stāvoklī “Jau ir”. Esošos labojumus veiciet Tēzaurā.'
  const resetMessage = 'Mainot šķirkļa izvēli, tiks dzēsti visi saglabātie piemēri, nozīmes un melnraksts. Iesūtītie ieteikumi paliks perēklī.'

  return (
    <section className={`tezaurs-check review-section${expanded ? ' is-open' : ''}`}>
      <details open={expanded} onToggle={(event) => onExpandedChange(event.currentTarget.open)}>
        <summary className="section-title">
          2. Pārbaude vārdnīcā <Icon src={chevronDown} />
        </summary>

        {serverError && !confirmation && <p className="error" role="alert">{serverError}</p>}
        {loading && <p className="muted">Ielādē izvēlēto šķirkli...</p>}

        <fieldset className="review-controls">
          <h4 className="review-subheading">2.1. Šķirkļa izvēle</h4>
          <form onSubmit={handleSearch}>
            <label className="review-subtitle" htmlFor={searchId}>{readOnly
              ? 'Meklējiet šķirkli vārdnīcā.'
              : 'Izvēlieties atbilstošo šķirkli vai norādiet, ka tāda nav.'}</label>
            <SearchField
              id={searchId}
              label="Meklēt šķirkli"
              value={query}
              required
              disabled={saving}
              searching={searching}
              onChange={(value) => {
                setQuery(value)
                setSubmittedSearch(null)
                setCandidates([])
                setSearchError('')
                setSearching(false)
              }}
            />
          </form>
          {searching && <p className="muted" role="status">Meklē šķirkļus…</p>}
          {searchError && <p className="error" role="alert">{searchError}</p>}
          {submittedSearch && !searching && !searchError && candidates.length === 0 && (
            <p className="muted">Atbilstoši šķirkļi netika atrasti.</p>
          )}
          {displayedCandidates.length > 0 && <ul className="review-result-list">
            {displayedCandidates.map((candidate) => (
              <li className="review-result" key={candidate.id}>
                <div className="review-result-row">
                  <label>
                    <input type="radio" name={searchId} checked={candidate.id === selectedEntryId}
                      disabled={readOnly || saving} onChange={() => selectEntryCandidate(candidate)} />
                    {candidate.heading}
                  </label>
                  <TezaursEntryLink humanKey={candidate.humanKey} />
                </div>
                {candidate.senses.length > 0 && (
                  <div className="review-result-preview" tabIndex={0} aria-label="Šķirkļa nozīmes">
                    <TezaursSensePreview senses={candidate.senses} />
                  </div>
                )}
              </li>
            ))}
          </ul>}
          <div className="intake-choices tezaurs-entry-choice" role="group" aria-label="Vai šķirklis ir vārdnīcā?">
            <button type="button" data-tone="positive"
              aria-pressed={entryConfirmed && selectedEntryId !== null}
              disabled={readOnly || saving || loading || !pending}
              onClick={confirmEntry}>
              Ir vārdnīcā
            </button>
            <button type="button" data-tone="negative" aria-pressed={reviewType === 'ENTRY' && !pending}
              disabled={readOnly || saving || loading} onClick={selectNoMatchingEntry}>
              Nav vārdnīcā
            </button>
          </div>

          {matchedEntryId !== null && (
            <div className="meaning-existence-check">
              <h4 className="review-subheading">2.2. Nozīmes pārbaude</h4>
              <p className="review-subtitle">{pending
                ? 'Apstipriniet šķirkļa izvēli, lai pārbaudītu tā nozīmes.'
                : selectedCandidate
                  ? `Vai iesniegtā nozīme jau ir šķirklī “${selectedCandidate.heading}”?`
                  : 'Vai iesniegtā nozīme jau ir izvēlētajā šķirklī?'}</p>
              <div className="intake-choices" role="group" aria-label="Vai nozīme jau ir šķirklī?">
                <button
                  data-tone="positive"
                  aria-pressed={savedMeaningExists === true}
                  disabled={readOnly || saving || !entryConfirmed || !selectedCandidate}
                  onClick={() => selectMeaningMatch(true)}
                  type="button"
                >
                  Jau ir
                </button>
                <button
                  data-tone="negative"
                  aria-pressed={savedMeaningExists === false}
                  disabled={readOnly || saving || !entryConfirmed || !selectedCandidate}
                  onClick={() => selectMeaningMatch(false)}
                  type="button"
                >
                  Vēl nav
                </button>
              </div>
            </div>
          )}
        </fieldset>

      </details>
      {confirmation && (
        <ConfirmationDialog
          title={confirmation.kind === 'selection' ? 'Mainīt šķirkļa izvēli' : undefined}
          message={confirmation.kind === 'selection' ? resetMessage : alreadyExistsMessage}
          busy={saving}
          destructive={confirmation.kind === 'selection'}
          error={serverError}
          onConfirm={() => save(() => confirmation.kind === 'selection'
            ? onSaveSelection(confirmation.selection)
            : onSaveMeaningDecision(confirmation.decision))}
          onCancel={cancelConfirmation}
        />
      )}
    </section>
  )
}
