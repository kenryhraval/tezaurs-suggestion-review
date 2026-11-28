import { useEffect, useState } from 'react'
import { getExampleCountsBySense, getSenses, getTezaursEntry, getTezaursFormOptions } from '../api/client'
import type { Review, SavedExampleCounts, Sense, TezaursEntryCandidate, TezaursFormOptions } from '../api/types'

type SavedData = {
  selection: string
  senses: Sense[]
  matchedEntry: TezaursEntryCandidate | null
  error: string
}

export function useReviewData(review: Review, showExampleCounts: boolean) {
  const selection = `${review.id}:${review.type}:${review.matchedEntryId}`
  const knownType = review.type !== 'UNKNOWN'
  const [saved, setSaved] = useState<SavedData | null>(null)
  const [formOptions, setFormOptions] = useState<TezaursFormOptions | null>(null)
  const [optionsError, setOptionsError] = useState('')
  const current = saved?.selection === selection ? saved : null
  const [examplesVersion, setExamplesVersion] = useState(0)
  const [loadedCounts, setLoadedCounts] = useState<{ selection: string; counts: SavedExampleCounts | null; error: string } | null>(null)
  const exampleCounts = loadedCounts?.selection === selection ? loadedCounts : null

  function examplesChanged() {
    setExamplesVersion((version) => version + 1)
  }

  useEffect(() => {
    if (!knownType || !showExampleCounts) return
    const controller = new AbortController()

    async function loadExampleCounts() {
      let counts: SavedExampleCounts | null = null
      let error = ''
      try {
        counts = await getExampleCountsBySense(review.id, controller.signal)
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
    let outdated = false
    async function loadSavedData() {
      try {
        const [senses, matchedEntry] = await Promise.all([
          getSenses(review.id),
          review.matchedEntryId === null ? Promise.resolve(null) : getTezaursEntry(review.matchedEntryId),
        ])
        if (!outdated) setSaved({ selection, senses, matchedEntry, error: '' })
      } catch (cause) {
        if (!outdated) setSaved({ selection, senses: [], matchedEntry: null,
          error: cause instanceof Error ? cause.message : 'Neizdevās ielādēt perēkļa datus.' })
      }
    }
    loadSavedData()
    return () => { outdated = true }
  }, [review.id, review.matchedEntryId, knownType, selection])

  useEffect(() => {
    if (!knownType) return
    let outdated = false
    async function loadFormOptions() {
      try {
        const options = await getTezaursFormOptions()
        if (!outdated) { setFormOptions(options); setOptionsError('') }
      } catch (cause) {
        if (!outdated) setOptionsError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt formas izvēlnes.')
      }
    }
    loadFormOptions()
    return () => { outdated = true }
  }, [knownType])

  function saveSense(sense: Sense) {
    setSaved((data) => data?.selection === selection ? { ...data,
      senses: data.senses.some((item) => item.id === sense.id)
        ? data.senses.map((item) => item.id === sense.id ? sense : item) : [...data.senses, sense],
    } : data)
  }

  function replaceSenses(senses: Sense[]) {
    setSaved((data) => data?.selection === selection ? { ...data, senses } : data)
  }

  function removeSense(senseId: string) {
    setSaved((data) => data?.selection === selection ? { ...data,
      senses: data.senses.filter((sense) => sense.id !== senseId),
    } : data)
    examplesChanged()
  }

  return { senses: current?.senses ?? [], examplesVersion, examplesChanged, matchedEntry: current?.matchedEntry ?? null,
    loading: knownType && current === null, error: current?.error ?? '',
    exampleCounts: exampleCounts?.counts ?? null, exampleCountsError: exampleCounts?.error ?? '', formOptions, optionsError,
    saveSense, replaceSenses, removeSense }
}
