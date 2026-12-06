import type { ReviewType, ReviewStatus } from '../api/types'

export const reviewTypeLabels: Record<ReviewType, string> = {
  UNKNOWN: 'Nav noteikts',
  ENTRY: 'Šķirklis',
  SENSE: 'Nozīme',
}

export const reviewStatusLabels: Record<ReviewStatus, string> = {
  NEW: 'Jauns',
  READY_FOR_REVIEW: 'Skatāms',
  GARBAGE: 'Atkritums',
  COMPLETED: 'Gatavs',
  IN_PROGRESS: 'Apstrādē',
  INVENTED: 'Izdoma',
  ALREADY_EXISTS: 'Jau ir',
  INSUFFICIENT_DATA: 'Trūkst datu',
  NEEDS_EXPERT: 'Vajag ekspertu',
}
