import { useEffect, useId, useState, type FormEvent } from 'react'
import * as tezaursApi from '../../api/tezaurs'
import type { Review, TezaursEntryCandidate, SaveMeaningDecision, SaveReviewType } from '../../api/types'
import { can } from '../../review/permissions'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { SearchField } from '../shared/SearchField'
import { TezaursEntryLink } from './TezaursEntryLink'
import { TezaursSensePreview } from './TezaursSensePreview'
import { errorMessage } from '../../api/request'
import { ReviewSection } from '../review/ReviewSection'
import * as reviewsApi from '../../api/reviews'

type Props = {
  review: Review
  onReviewChanged: (review: Review) => void
}

type Confirmation =
  | { kind: 'selection', selection: SaveReviewType }
  | { kind: 'meaning', decision: SaveMeaningDecision }

export function TezaursCheckForm({
  review,
  onReviewChanged,
}: Props) {
  const { reviewedTerm, type: reviewType, matchedEntryId } = review
  // Imported "Jau ir" perēkļi have no saved decision; their status alone means the meaning exists.
  const savedMeaningExists = review.status === 'ALREADY_EXISTS' ? true : review.meaningAlreadyExists ?? null
  const editable = can(review, 'DECIDE_DICTIONARY')
  const [candidates, setCandidates] = useState<TezaursEntryCandidate[]>([])
  const [loadedEntry, setLoadedEntry] = useState<{ id: number, entry: TezaursEntryCandidate | null, error: string } | null>(null)
  const matched = loadedEntry?.id === matchedEntryId ? loadedEntry : null
  const matchedEntry = matched?.entry ?? null
  const loading = matchedEntryId !== null && matched === null
  const [serverError, setServerError] = useState('')
  const [pendingEntry, setPendingEntry] = useState<TezaursEntryCandidate | null>(null)
  const searchId = useId()
  const [submittedSearch, setSubmittedSearch] = useState<{ term: string } | null>(null)
  const [query, setQuery] = useState(reviewedTerm)
  const [searching, setSearching] = useState(false)
  const [searchError, setSearchError] = useState('')
  const [saving, setSaving] = useState(false)
  const [confirmation, setConfirmation] = useState<Confirmation | null>(null)
  const pending = editable ? pendingEntry : null
  const selectedEntryId = pending?.id ?? matchedEntryId
  const candidateInResults = candidates.find((candidate) => candidate.id === selectedEntryId)
  const selectedCandidate = candidateInResults ?? pending ?? matchedEntry
  const entryConfirmed = !pending && matchedEntryId !== null

  const displayedCandidates = selectedCandidate && !candidateInResults
    ? [selectedCandidate, ...candidates] : candidates

  useEffect(() => {
    if (matchedEntryId === null) return
    const entryId = matchedEntryId
    const controller = new AbortController()

    async function loadMatchedEntry() {
      try {
        const entry = await tezaursApi.getEntry(entryId, controller.signal)
        if (!controller.signal.aborted) setLoadedEntry({ id: entryId, entry, error: '' })
      } catch (cause) {
        if (controller.signal.aborted) return
        setLoadedEntry({ id: entryId, entry: null, error: errorMessage(cause, 'Neizdevās ielādēt Tēzaura šķirkli.') })
      }
    }

    void loadMatchedEntry()
    return () => controller.abort()
  }, [matchedEntryId])

  useEffect(() => {
    if (!submittedSearch) return

    const controller = new AbortController()

    async function searchEntries(term: string) {
      try {
        const loaded = await tezaursApi.searchEntries(term, controller.signal)
        if (!controller.signal.aborted) setCandidates(loaded)
      } catch (cause) {
        if (!controller.signal.aborted) {
          setSearchError(errorMessage(cause, 'Neizdevās pārbaudīt vārdnīcā.'))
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

  async function saveSelection(selection: SaveReviewType) {
    onReviewChanged(await reviewsApi.changeReviewType(review.id, selection))
  }

  async function saveMeaningDecision(decision: SaveMeaningDecision) {
    onReviewChanged(await reviewsApi.recordTezaursMeaningCheck(review.id, decision))
  }

  function selectMeaningMatch(meaningExists: boolean) {
    if (!entryConfirmed || matchedEntryId === null || (!meaningExists && savedMeaningExists === false)) return
    const decision = { matchedEntryId, meaningAlreadyExists: meaningExists }
    if (meaningExists) {
      setServerError('')
      setConfirmation({ kind: 'meaning', decision })
    } else {
      void save(() => saveMeaningDecision(decision))
    }
  }

  function requestSelection(selection: SaveReviewType) {
    const resetWork = reviewType !== 'UNKNOWN'
      && (reviewType !== selection.type || matchedEntryId !== selection.matchedEntryId)

    if (resetWork) {
      setServerError('')
      setConfirmation({ kind: 'selection', selection })
    } else {
      void save(() => saveSelection(selection))
    }
  }

  async function save(action: () => Promise<void>) {
    if (!editable || saving) {
      return
    }
    setSaving(true)
    setServerError('')
    try {
      await action()
      setPendingEntry(null)
      setConfirmation(null)
    } catch (cause) {
      setServerError(errorMessage(cause, 'Neizdevās saglabāt izvēli.'))
    } finally {
      setSaving(false)
    }
  }

  const alreadyExistsMessage = 'Perēklis pāries stāvoklī “Jau ir”. Esošos labojumus veiciet Tēzaurā.'
  const resetMessage = 'Mainot šķirkļa izvēli, tiks dzēsti visi saglabātie piemēri, nozīmes un melnraksts. Iesūtītie ieteikumi paliks perēklī.'

  const dialogs = <>
    {confirmation && (
      <ConfirmationDialog
        title={confirmation.kind === 'selection' ? 'Mainīt šķirkļa izvēli' : undefined}
        message={confirmation.kind === 'selection' ? resetMessage : alreadyExistsMessage}
        error={serverError}
        busy={saving}
        destructive={confirmation.kind === 'selection'}
        onConfirm={() => save(() => confirmation.kind === 'selection'
          ? saveSelection(confirmation.selection)
          : saveMeaningDecision(confirmation.decision))}
        onCancel={cancelConfirmation}
      />
    )}
  </>

  return (
    <ReviewSection className="tezaurs-check" title="2. Pārbaude vārdnīcā" dialogs={dialogs}>

      {serverError && !confirmation && <p className="error" role="alert">{serverError}</p>}
      {loading && <p className="muted" role="status">Ielādē izvēlēto šķirkli…</p>}
      {matched?.error && <p className="error" role="alert">{matched.error}</p>}

      <fieldset className="review-controls">
        <h4 className="review-subheading">2.1. Šķirkļa izvēle</h4>
        <form onSubmit={handleSearch}>
          <label className="review-subtitle" htmlFor={searchId}>{editable
            ? 'Izvēlieties atbilstošo šķirkli vai norādiet, ka tāda nav.'
            : 'Meklējiet šķirkli vārdnīcā.'}</label>
          <SearchField
            label="Meklēt šķirkli"
            value={query}
            id={searchId}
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
                    disabled={!editable || saving} onChange={() => selectEntryCandidate(candidate)} />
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
            disabled={!editable || saving || loading || !pending}
            onClick={confirmEntry}>
            Ir vārdnīcā
          </button>
          <button type="button" data-tone="negative" aria-pressed={reviewType === 'ENTRY' && !pending}
            disabled={!editable || saving || loading} onClick={selectNoMatchingEntry}>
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
                disabled={!editable || saving || !entryConfirmed || !selectedCandidate}
                onClick={() => selectMeaningMatch(true)}
                type="button"
              >
                Jau ir
              </button>
              <button
                data-tone="negative"
                aria-pressed={savedMeaningExists === false}
                disabled={!editable || saving || !entryConfirmed || !selectedCandidate}
                onClick={() => selectMeaningMatch(false)}
                type="button"
              >
                Vēl nav
              </button>
            </div>
          </div>
        )}
      </fieldset>

    </ReviewSection>
  )
}
