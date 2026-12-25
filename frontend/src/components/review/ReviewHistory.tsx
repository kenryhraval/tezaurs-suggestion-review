import { useEffect, useState } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import * as reviewsApi from '../../api/reviews'
import type { Review, ReviewHistoryItem, ReviewHistoryPage } from '../../api/types'
import { errorMessage } from '../../api/request'

const historyDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short', timeStyle: 'short' })
const submissionDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short' })
const historyActions = new Intl.ListFormat('lv-LV')

function describeChanges(item: ReviewHistoryItem) {
  if (item.newTitle !== null) {
    return `pārdēvēja perēkli no “${item.previousTitle}” uz “${item.newTitle}”`
  }

  if (item.suggestionChange) {
    const { action, submittedTerm, submittedAt, relatedReviewPublicId, relatedReviewTerm, senseGloss } = item.suggestionChange
    const term = submittedTerm ? ` “${submittedTerm}”` : ''
    const date = submittedAt ? ` (iesniegts ${submissionDate.format(new Date(submittedAt))})` : ''

    const related = relatedReviewPublicId ?? relatedReviewTerm

    switch (action) {
      case 'MERGED': return `pievienoja ieteikumu${term}${date}`
      case 'DETACHED': return `atdalīja ieteikumu${term}${date} uz ${related}`
      case 'CREATED_FROM_DETACH': return `izveidoja no ieteikuma${term}${date}, kas atdalīts no ${related}`
      case 'SENSE_DETACHED': return `atdalīja nozīmi “${senseGloss}” uz ${related}`
      case 'CREATED_FROM_SENSE': return `izveidoja no nozīmes “${senseGloss}”, kas atdalīta no ${related}`
    }
  }

  if (item.newStatus === 'GARBAGE' && item.previousStatus !== 'GARBAGE') {
    return 'pārvietoja uz atkritumiem un dzēsa saglabāto darbu'
  }

  const changes = []
  const statusChanged = item.newStatus !== item.previousStatus
  const assigneeChanged = item.newAssignee !== item.previousAssignee
  const releasedReview = item.previousStatus === 'IN_PROGRESS' && item.newStatus === 'READY_FOR_REVIEW'

  if (statusChanged) {
    switch (item.newStatus) {
      case 'READY_FOR_REVIEW':
        changes.push(releasedReview ? 'atteicās no perēkļa apstrādes' : 'atzīmēja perēkli kā skatāmu')
        break
      case 'COMPLETED':
        changes.push('pabeidza perēkļa apstrādi ar gatavu šķirkli')
        break
      case 'ALREADY_EXISTS':
        changes.push('izlēma, ka šķirklis un nozīme jau ir vārdnīcā')
        break
      case 'INSUFFICIENT_DATA':
        changes.push('atzina, ka trūkst datu, lai lemtu par lietojumu')
        break
      case 'INVENTED':
        changes.push('izlēma, ka vārds netiek lietots jeb izdomāts')
        break
      case 'NEEDS_EXPERT':
        changes.push('atzina, ka nepieciešams eksperta vērtējums')
        break
    }
  }

  if (item.newType !== item.previousType) {
    switch (item.newType) {
      case 'ENTRY':
        changes.push('noteica, ka perēklis veido jaunu šķirkli')
        break
      case 'SENSE':
        changes.push('noteica, ka perēklis papildina esošu šķirkli')
        break
    }
  }

  if (assigneeChanged && item.newAssignee !== null) {
    changes.push('paņēma apstrādē')
  } else if (assigneeChanged && !statusChanged) {
    changes.push('noņēma piesaisti valodniekam')
  }

  if (item.newStage !== item.previousStage && !(statusChanged && item.newStatus !== 'IN_PROGRESS')) {
    switch (item.newStage) {
      case 'CHECKING_TEZAURS':
        changes.push('sāka pārbaudi vārdnīcā')
        break
      case 'CHECKING_USAGE':
        changes.push('sāka pārbaudi korpusos')
        break
      case 'DRAFTING':
        changes.push('sāka melnraksta izveidi')
        break
    }
  }
  return historyActions.format(changes)
}

function ReviewHistoryEntries({ reviewId }: { reviewId: string }) {
  const [history, setHistory] = useState<ReviewHistoryPage>({ items: [], nextBefore: null })
  const [pageRequest, setPageRequest] = useState<{ before: number | null } | null>({ before: null })
  const [error, setError] = useState('')

  useEffect(() => {
    if (!pageRequest) return
    const controller = new AbortController()

    const before = pageRequest.before

    async function loadHistory() {
      try {
        const page = await reviewsApi.getReviewHistory(reviewId, before, controller.signal)
        if (controller.signal.aborted) return
        setHistory((previous) => ({
          items: [...previous.items, ...page.items],
          nextBefore: page.nextBefore,
        }))
      } catch (cause) {
        if (!controller.signal.aborted) setError(errorMessage(cause, 'Neizdevās ielādēt vēsturi.'))
      } finally {
        if (!controller.signal.aborted) setPageRequest(null)
      }
    }

    void loadHistory()
    return () => controller.abort()
  }, [reviewId, pageRequest])

  function loadMore() {
    setError('')
    setPageRequest({ before: history.nextBefore })
  }

  function showLatest() {
    const latest = history.items[0]
    if (!latest) return

    setError('')
    setHistory({ items: [latest], nextBefore: latest.id })
  }

  if (!pageRequest && !error && history.items.length === 0) return null

  return <section className="review-history" aria-label="Apstrādes vēsture">
    {history.items.length > 0 && (
      <ol className="review-history-list">
        {history.items.map((item) => (
          <li key={item.id}>
            <time dateTime={item.changedAt}>{historyDate.format(new Date(item.changedAt))}</time>
            {' '}{item.changedBy} {describeChanges(item)}.
          </li>
        ))}
      </ol>
    )}
    {pageRequest && <p className="muted" role="status">Ielādē vēsturi…</p>}
    {error && <p className="error" role="alert">{error}</p>}
    {!pageRequest && history.nextBefore !== null && (
      <button className="text-action disclosure-toggle" data-direction="down" type="button" onClick={loadMore}>
        Rādīt vēl <Icon src={chevronDown} />
      </button>
    )}
    {!pageRequest && history.items.length > 1 && (
      <button className="text-action disclosure-toggle" data-direction="up" type="button" onClick={showLatest}>
        Rādīt mazāk <Icon src={chevronDown} />
      </button>
    )}
  </section>
}

// Reloads the entries whenever the version changes
export function ReviewHistory({ review, version }: { review: Review, version: number }) {
  return <ReviewHistoryEntries key={`${review.id}-${version}`} reviewId={review.id} />
}
