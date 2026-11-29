import { useEffect, useState, type ChangeEvent, type FocusEvent, type KeyboardEvent } from 'react'
import * as reviewsApi from '../../api/reviews'
import { reviewStatusLabels } from '../../review/statuses'
import type { DuplicateReviewCandidate, Review } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'

type Props = {
  currentReview: Review
  onSelect: (reviewId: string) => Promise<void>
}

export function DuplicateReviewCombobox({ currentReview, onSelect }: Props) {
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [candidates, setCandidates] = useState<DuplicateReviewCandidate[]>([])
  const [searching, setSearching] = useState(false)
  const [error, setError] = useState('')
  const [confirmation, setConfirmation] = useState<DuplicateReviewCandidate | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    const term = query.trim()
    if (!open || term.length < 2) {
      return
    }

    const controller = new AbortController()
    async function searchDuplicateReviews() {
      try {
        const loaded = await reviewsApi.getDuplicateReviewCandidates(term, currentReview.id, controller.signal)
        if (!controller.signal.aborted) {
          setCandidates(loaded)
        }
      } catch (cause) {
        if (!controller.signal.aborted) {
          setError(cause instanceof Error
            ? cause.message
            : 'Neizdevās meklēt dublikātus')
        }
      } finally {
        if (!controller.signal.aborted) {
          setSearching(false)
        }
      }
    }

    const timeout = window.setTimeout(searchDuplicateReviews, 300)

    return () => {
      window.clearTimeout(timeout)
      controller.abort()
    }
  }, [open, query, currentReview.id])

  function openDropdown() {
    setQuery(currentReview.reviewedTerm)
    setCandidates([])
    setError('')
    setSearching(currentReview.reviewedTerm.trim().length >= 2)
    setOpen(true)
  }

  function closeDropdown() {
    setOpen(false)
    setSearching(false)
  }

  function handleDropdownToggle() {
    if (open) {
      closeDropdown()
    } else {
      openDropdown()
    }
  }

  function handleDropdownKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key === 'Escape') {
      closeDropdown()
    }
  }

  function keepReviewSeparate() {
    closeDropdown()
    setError('')
  }

  function handleDropdownBlur(event: FocusEvent<HTMLDivElement>) {
    if (!event.currentTarget.contains(event.relatedTarget)) {
      closeDropdown()
    }
  }

  function handleQueryChange(event: ChangeEvent<HTMLInputElement>) {
    const value = event.target.value
    setQuery(value)
    setCandidates([])
    setError('')
    setSearching(value.trim().length >= 2)
  }

  function selectDuplicateCandidate(candidate: DuplicateReviewCandidate) {
    setError('')
    closeDropdown()
    setConfirmation(candidate)
  }

  async function handleMerge() {
    if (!confirmation || saving) {
      return
    }
    setSaving(true)
    setError('')
    try {
      await onSelect(confirmation.id)
      setConfirmation(null)
    } catch (cause) {
      setError(cause instanceof Error
        ? cause.message
        : 'Neizdevās piesaistīt dublikātu')
    } finally {
      setSaving(false)
    }
  }

  const term = query.trim()
  let confirmationMessage = ''
  if (confirmation) {
    confirmationMessage = `Visi šī perēkļa ieteikumi tiks pievienoti perēklim “${confirmation.reviewedTerm}”. Mērķa perēkļa dati un stāvoklis “${reviewStatusLabels[confirmation.status]}” paliks nemainīti. Pašreizējais perēklis, tā atradumi un melnraksti tiks neatgriezeniski dzēsti un atšķirīgā informācija netiks apvienota.`
  }

  return (
    <div
      className="tezaurs-dropdown duplicate-review-dropdown"
      onBlur={handleDropdownBlur}
      onKeyDown={handleDropdownKeyDown}
    >
      <div className="tezaurs-dropdown-control">
        <button
          aria-expanded={open}
          className="tezaurs-dropdown-toggle"
          disabled={saving}
          onClick={handleDropdownToggle}
          type="button"
        >
          <span className="tezaurs-option-label">
            Jauns perēklis
          </span>
          <span aria-hidden="true">▾</span>
        </button>
      </div>

      {open && (
        <div className="tezaurs-dropdown-menu">
          <div className="tezaurs-combobox-search">
            <label>
              Meklēt esošu perēkli
              <input
                className="form-control form-control-sm"
                autoFocus
                onChange={handleQueryChange}
                type="search"
                value={query}
              />
            </label>
            {term.length === 1 && <small>Ievadiet vēl vienu burtu</small>}
            {searching && <small>Meklē...</small>}
            {error && <small className="error">{error}</small>}
            {!searching && !error && term.length >= 2 && candidates.length === 0 && (
              <small>Atbilstošs perēklis netika atrasts</small>
            )}
          </div>

          <div className="tezaurs-dropdown-options">
            {candidates.map((candidate) => (
              <button key={candidate.id} onClick={() => selectDuplicateCandidate(candidate)} type="button">
                <span className="tezaurs-option-label">
                  <strong>{candidate.reviewedTerm}</strong>
                  <small>
                    "{reviewStatusLabels[candidate.status]}" ({candidate.sourceCount} {candidate.sourceCount > 1 ? "ieteikumi" : "ieteikums"})
                  </small>
                </span>
              </button>
            ))}
            <button type="button" onClick={keepReviewSeparate}>Jauns perēklis</button>
          </div>
        </div>
      )}
      {confirmation && (
        <ConfirmationDialog
          message={confirmationMessage}
          busy={saving}
          error={error}
          onConfirm={handleMerge}
          onCancel={() => setConfirmation(null)}
        />
      )}
    </div>
  )
}
