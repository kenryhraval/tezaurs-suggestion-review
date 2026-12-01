import type { Review } from '../api/types'

export function getReviewWorkflow(review: Review) {
  const status = review.status
  const editable = status === 'IN_PROGRESS'
  const intakeOnly = status === 'NEW' || status === 'GARBAGE' || status === 'READY_FOR_REVIEW'
  const showWork = !intakeOnly
  const checkingTezaurs = review.stage === 'CHECKING_TEZAURS'
  const drafting = review.stage === 'DRAFTING'
  const showDraft = showWork && drafting

  return {
    status,
    editable,
    intake: {
      readOnly: status === 'COMPLETED' || status === 'ALREADY_EXISTS',
    },
    tezaurs: {
      visible: showWork,
    },
    usage: {
      visible: showWork && !checkingTezaurs,
    },
    research: {
      visible: showDraft,
    },
    draft: {
      visible: showDraft,
      newEntry: review.type === 'ENTRY',
      complete: status === 'NEEDS_EXPERT' || status === 'COMPLETED',
    },
    completion: {
      visible: editable && drafting,
    },
  }
}
