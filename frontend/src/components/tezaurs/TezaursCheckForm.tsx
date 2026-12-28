import { useId, useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { Review, TezaursEntryCandidate, SaveMeaningDecision, SaveReviewType } from '../../api/types'
import { can } from '../../lib/permissions'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { SearchField } from '../shared/SearchField'
import { TezaursEntryLink } from './TezaursEntryLink'
import { TezaursSensePreview } from './TezaursSensePreview'
import { errorMessage } from '../../api/request'
import { useReviewMutation } from '../../api/queryClient'
import { queries } from '../../api/queries'
import { ReviewSection } from '../review/ReviewSection'
import * as reviewsApi from '../../api/reviews'

type Props = {
  review: Review
}

export function TezaursCheckForm({ review }: Props) {
  const { reviewedTerm, type: reviewType, matchedEntryId } = review

  const searchId = useId()
  const [query, setQuery] = useState(reviewedTerm)
  const [submittedTerm, setSubmittedTerm] = useState<string | null>(null)
  const [pendingEntry, setPendingEntry] = useState<TezaursEntryCandidate | null>(null)
  // Decisions that delete work or close the perēklis are confirmed first
  const [confirmingSelection, setConfirmingSelection] = useState<SaveReviewType | null>(null)
  const [confirmingMeaning, setConfirmingMeaning] = useState<SaveMeaningDecision | null>(null)

  const matched = useQuery(queries.tezaursEntry(matchedEntryId))
  const search = useQuery(queries.tezaursSearch(submittedTerm))

  const saveType = useReviewMutation(review.id, (selection: SaveReviewType) =>
    reviewsApi.changeReviewType(review.id, selection))
  const saveMeaningCheck = useReviewMutation(review.id, (decision: SaveMeaningDecision) =>
    reviewsApi.recordTezaursMeaningCheck(review.id, decision))

  // Imported "Jau ir" perēkļi have no saved decision; their status alone means the meaning exists.
  const savedMeaningExists = review.status === 'ALREADY_EXISTS' ? true : review.meaningAlreadyExists ?? null
  const editable = can(review, 'DECIDE_DICTIONARY')
  const matchedEntry = matched.data ?? null
  const loading = matched.isLoading
  const candidates = search.data ?? []
  const searching = search.isLoading
  // Only one decision is saved at a time
  const saving = saveType.isPending || saveMeaningCheck.isPending

  // Two entries can be in play: the saved one (matchedEntryId) and one clicked in the results but not yet
  // confirmed with "Ir vārdnīcā" (pending). The radio button shows the pending one; the meaning check waits for it.
  const pending = editable ? pendingEntry : null
  const selectedEntryId = pending?.id ?? matchedEntryId
  const candidateInResults = candidates.find((candidate) => candidate.id === selectedEntryId)
  const selectedCandidate = candidateInResults ?? pending ?? matchedEntry
  const entryConfirmed = !pending && matchedEntryId !== null

  // The selected entry stays listed even when it is not among the current search results
  const displayedCandidates = selectedCandidate && !candidateInResults
    ? [selectedCandidate, ...candidates] : candidates

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const term = query.trim()
    if (!term) return

    // Searching the same word again loads it again (for example, after an error)
    if (term === submittedTerm) search.refetch()
    setSubmittedTerm(term)
  }

  function cancelSelection() {
    setPendingEntry(null)
    setConfirmingSelection(null)
    saveType.reset()
  }

  function cancelMeaning() {
    setConfirmingMeaning(null)
    saveMeaningCheck.reset()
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

  // Only for a confirmed entry; choosing "Vēl nav" again changes nothing.
  // "Jau ir" moves the perēklis to the status "Jau ir", so it is confirmed first.
  function selectMeaningMatch(meaningExists: boolean) {
    if (!entryConfirmed || matchedEntryId === null || (!meaningExists && savedMeaningExists === false)) return
    const decision = { meaningAlreadyExists: meaningExists }
    if (meaningExists) {
      saveMeaningCheck.reset()
      setConfirmingMeaning(decision)
    } else {
      saveMeaning(decision)
    }
  }

  // Changing an earlier decision (type or entry) deletes the drafted work, so it is confirmed first
  function requestSelection(selection: SaveReviewType) {
    const resetWork = reviewType !== 'UNKNOWN'
      && (reviewType !== selection.type || matchedEntryId !== selection.matchedEntryId)

    if (resetWork) {
      saveType.reset()
      setConfirmingSelection(selection)
    } else {
      saveSelection(selection)
    }
  }

  function saveSelection(selection: SaveReviewType) {
    saveType.mutate(selection, {
      onSuccess: () => {
        setPendingEntry(null)
        setConfirmingSelection(null)
      },
    })
  }

  function saveMeaning(decision: SaveMeaningDecision) {
    saveMeaningCheck.mutate(decision, { onSuccess: () => setConfirmingMeaning(null) })
  }

  const alreadyExistsMessage = 'Perēklis pāries stāvoklī “Jau ir”. Esošos labojumus veiciet Tēzaurā.'
  const resetMessage = 'Mainot šķirkļa izvēli, tiks dzēsti visi saglabātie piemēri, nozīmes un melnraksts. Iesūtītie ieteikumi paliks perēklī.'

  const dialogs = <>
    {confirmingSelection && (
      <ConfirmationDialog
        title="Mainīt šķirkļa izvēli"
        message={resetMessage}
        error={errorMessage(saveType.error)}
        busy={saveType.isPending}
        destructive
        onConfirm={() => saveSelection(confirmingSelection)}
        onCancel={cancelSelection}
      />
    )}
    {confirmingMeaning && (
      <ConfirmationDialog
        message={alreadyExistsMessage}
        error={errorMessage(saveMeaningCheck.error)}
        busy={saveMeaningCheck.isPending}
        onConfirm={() => saveMeaning(confirmingMeaning)}
        onCancel={cancelMeaning}
      />
    )}
  </>

  return (
    <ReviewSection className="tezaurs-check" title="2. Pārbaude vārdnīcā" dialogs={dialogs}>
      {saveType.error && !confirmingSelection && <p className="error" role="alert">{errorMessage(saveType.error)}</p>}
      {saveMeaningCheck.error && !confirmingMeaning && (
        <p className="error" role="alert">{errorMessage(saveMeaningCheck.error)}</p>
      )}
      {loading && <p className="muted" role="status">Ielādē izvēlēto šķirkli…</p>}
      {matched.error && <p className="error" role="alert">{errorMessage(matched.error)}</p>}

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
              setSubmittedTerm(null)
            }}
          />
        </form>
        {searching && <p className="muted" role="status">Meklē šķirkļus…</p>}
        {search.error && <p className="error" role="alert">{errorMessage(search.error)}</p>}
        {submittedTerm !== null && !searching && !search.error && candidates.length === 0 && (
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
                <TezaursEntryLink humanKey={candidate.humanKey} url={candidate.url} />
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
