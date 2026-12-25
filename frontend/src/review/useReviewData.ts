import { useEffect, useState } from 'react'
import * as sensesApi from '../api/senses'
import type { Review, Sense } from '../api/types'
import { errorMessage } from '../api/request'

type SavedSenses = {
  selection: string
  senses: Sense[]
  error: string
}

export function useReviewData(review: Review) {
  // Confirming usage can create senses without changing the matched entry.
  const selection = `${review.id}:${review.type}:${review.matchedEntryId}:${review.stage}`
  const knownType = review.type !== 'UNKNOWN'

  const [saved, setSaved] = useState<SavedSenses | null>(null)
  const [examplesVersion, setExamplesVersion] = useState(0)

  const current = saved?.selection === selection ? saved : null

  // Example edits can affect open pages in more than one section.
  function refreshExamples() {
    setExamplesVersion((version) => version + 1)
  }

  useEffect(() => {
    if (!knownType) return

    const controller = new AbortController()

    async function loadSenses() {
      try {
        const senses = await sensesApi.listSenses(review.id, controller.signal)
        if (!controller.signal.aborted) setSaved({ selection, senses, error: '' })
      } catch (cause) {
        if (!controller.signal.aborted) {
          setSaved({
            selection,
            senses: [],
            error: errorMessage(cause, 'Neizdevās ielādēt nozīmes.'),
          })
        }
      }
    }

    void loadSenses()
    return () => controller.abort()
  }, [review.id, knownType, selection])

  function replaceSenses(senses: Sense[]) {
    setSaved((data) => data?.selection === selection ? { ...data, senses } : data)
  }

  return {
    senses: current?.senses ?? [],
    examplesVersion,
    refreshExamples,
    sensesLoading: knownType && current === null,
    sensesError: current?.error ?? '',
    replaceSenses,
  }
}
