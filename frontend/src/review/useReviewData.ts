import { useEffect, useState } from 'react'
import * as sensesApi from '../api/senses'
import * as tezaursApi from '../api/tezaurs'
import type { Review, SavedExampleCounts, Sense, TezaursEntryCandidate, TezaursFormOptions } from '../api/types'

type SavedData = {
  selection: string
  senses: Sense[]
  matchedEntry: TezaursEntryCandidate | null
  error: string
}

export function useReviewData(review: Review, showExampleCounts: boolean) {
  // Confirming usage can create senses without changing the matched entry.
  const selection = `${review.id}:${review.type}:${review.matchedEntryId}:${review.stage}`
  const knownType = review.type !== 'UNKNOWN'

  const [saved, setSaved] = useState<SavedData | null>(null)
  const [formOptions, setFormOptions] = useState<TezaursFormOptions | null>(null)
  const [optionsError, setOptionsError] = useState('')

  const [examplesVersion, setExamplesVersion] = useState(0)
  const [loadedCounts, setLoadedCounts] = useState<{
    selection: string
    counts: SavedExampleCounts | null
    error: string
  } | null>(null)

  const current = saved?.selection === selection ? saved : null
  const exampleCounts = loadedCounts?.selection === selection ? loadedCounts : null

  // Example edits can affect counts and open pages in more than one section.
  function handleExamplesChanged() {
    setExamplesVersion((version) => version + 1)
  }

  useEffect(() => {
    if (!knownType || !showExampleCounts) return

    const controller = new AbortController()

    async function loadExampleCounts() {
      let counts: SavedExampleCounts | null = null
      let error = ''

      try {
        counts = await sensesApi.getExampleCountsBySense(review.id, controller.signal)
      } catch (cause) {
        error = cause instanceof Error ? cause.message : 'Neizdevās ielādēt piemēru skaitu.'
      }

      if (!controller.signal.aborted) setLoadedCounts({ selection, counts, error })
    }

    void loadExampleCounts()
    return () => controller.abort()
  }, [knownType, showExampleCounts, review.id, selection, examplesVersion])

  useEffect(() => {
    if (!knownType) return

    const controller = new AbortController()

    async function loadReviewData() {
      try {
        const [senses, matchedEntry] = await Promise.all([
          sensesApi.listSenses(review.id, controller.signal),
          review.matchedEntryId === null ? Promise.resolve(null) : tezaursApi.getEntry(review.matchedEntryId, controller.signal),
        ])
        if (!controller.signal.aborted) setSaved({ selection, senses, matchedEntry, error: '' })
      } catch (cause) {
        if (!controller.signal.aborted) {
          setSaved({
            selection,
            senses: [],
            matchedEntry: null,
            error: cause instanceof Error ? cause.message : 'Neizdevās ielādēt perēkļa datus.',
          })
        }
      }
    }

    loadReviewData()
    return () => controller.abort()
  }, [review.id, review.matchedEntryId, knownType, selection])

  useEffect(() => {
    if (!knownType) return

    const controller = new AbortController()

    async function loadFormOptions() {
      try {
        const options = await tezaursApi.getFormOptions(controller.signal)
        if (!controller.signal.aborted) {
          setFormOptions(options)
          setOptionsError('')
        }
      } catch (cause) {
        if (!controller.signal.aborted) setOptionsError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt formas izvēlnes.')
      }
    }

    loadFormOptions()
    return () => controller.abort()
  }, [knownType])

  function handleSenseSaved(sense: Sense) {
    setSaved((data) => data?.selection === selection ? { ...data,
      senses: data.senses.some((item) => item.id === sense.id)
        ? data.senses.map((item) => item.id === sense.id ? sense : item) : [...data.senses, sense],
    } : data)
  }

  function replaceSenses(senses: Sense[]) {
    setSaved((data) => data?.selection === selection ? { ...data, senses } : data)
  }

  function handleSenseRemoved(senseId: string) {
    setSaved((data) => data?.selection === selection ? { ...data,
      senses: data.senses.filter((sense) => sense.id !== senseId),
    } : data)
    handleExamplesChanged()
  }

  return {
    senses: current?.senses ?? [],
    examplesVersion,
    handleExamplesChanged,
    matchedEntry: current?.matchedEntry ?? null,
    loading: knownType && current === null,
    error: current?.error ?? '',
    exampleCounts: exampleCounts?.counts ?? null,
    exampleCountsError: exampleCounts?.error ?? '',
    formOptions,
    optionsError,
    handleSenseSaved,
    replaceSenses,
    handleSenseRemoved,
  }
}
