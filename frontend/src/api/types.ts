export type CurrentUser = {
  username: string | null
}

export type ReviewStatus =
  | 'NEW'
  | 'READY_FOR_REVIEW'
  | 'GARBAGE'
  | 'COMPLETED'
  | 'IN_PROGRESS'
  | 'INVENTED'
  | 'ALREADY_EXISTS'
  | 'INSUFFICIENT_DATA'
  | 'NEEDS_EXPERT'

export type ReviewSort = 'NEWEST' | 'OLDEST' | 'MOST_SUGGESTIONS' | 'LEMMA_GROUP_SIZE'

export type ReviewType = 'UNKNOWN' | 'ENTRY' | 'SENSE'

export type SaveReviewType = {
  type: ReviewType
  matchedEntryId: number | null
}

export type SaveMeaningDecision = {
  matchedEntryId: number
  meaningAlreadyExists: boolean
}

export type ReviewListItem = {
  id: string
  publicId: string
  reviewedTerm: string
  status: ReviewStatus
  createdAt: string
  sourceCount: number
}

export type ReviewPageResponse = {
  items: ReviewListItem[]
  page: number
  totalPages: number
  totalItems: number
}

export type ReviewStage = 'CHECKING_TEZAURS' | 'CHECKING_USAGE' | 'DRAFTING'

export type Review = {
  id: string
  publicId: string
  reviewedTerm: string
  status: ReviewStatus
  canDetachSuggestion: boolean
  availableStatusActions: ReviewStatus[]
  stage: ReviewStage | null
  assignee: string | null
  editingLocked: boolean
  type: ReviewType
  matchedEntryId: number | null
  meaningAlreadyExists: boolean | null
  usageDecision: UsageDecision | null
  completionNote: string | null
  createdAt: string
  sources: ReviewSource[]
}

export type ReviewHistoryItem = {
  id: number
  changedBy: string
  changedAt: string
  previousStatus: ReviewStatus
  newStatus: ReviewStatus
  previousStage: ReviewStage | null
  newStage: ReviewStage | null
  previousType: ReviewType
  newType: ReviewType
  previousAssignee: string | null
  newAssignee: string | null
  previousTitle: string | null
  newTitle: string | null
  suggestionChange: {
    action: 'MERGED' | 'DETACHED' | 'CREATED_FROM_DETACH' | 'SENSE_DETACHED' | 'CREATED_FROM_SENSE'
    submittedTerm: string | null
    submittedAt: string | null
    relatedReviewPublicId: string | null
    relatedReviewTerm: string | null
    senseGloss: string | null
  } | null
}

export type ReviewHistoryPage = {
  items: ReviewHistoryItem[]
  nextBefore: number | null
}

export type ReviewSource = {
  id: number
  submittedTerm: string
  submittedDefinition: string
  usageExample: string | null
  source: string | null
  flagInfo: string | null
  notes: string | null
  contact: string | null
  createdAt: string
}

export type DuplicateReviewCandidate = {
  id: string
  publicId: string
  reviewedTerm: string
  status: ReviewStatus
  canBeMergeSource: boolean
  sourceCount: number
  suggestedMeanings: string[]
}

export type TezaursSense = {
  id: number
  parentSenseId: number | null
  gloss: string | null
  orderNo: number | null
}

export type TezaursEntryCandidate = {
  id: number
  heading: string
  humanKey: string
  senses: TezaursSense[]
}

export type FlagValue = string | string[] | null
export type FlagMap = Record<string, FlagValue>

export type Lexeme = {
  id: string | null
  lemma: string
  primary: boolean
  roleId: number
  paradigmId: number | null
  stem1: string | null
  stem2: string | null
  stem3: string | null
  pronunciations: string[]
  flags: FlagMap
}

export type EntryType = 'WORD' | 'MULTIWORD_EXPRESSION' | 'WORD_PART'

export type Entry = {
  id: string
  heading: string
  humanKey: string
  type: EntryType
  etymology: string | null
  normativeComment: string | null
  scientificName: string | null
  source: string | null
  notes: string | null
  flags: FlagMap
  lexemes: Lexeme[]
}

export type SaveLexeme = {
  lemma: string
  primary: boolean
  roleId: number
  paradigmId: number | null
  stem1: string | null
  stem2: string | null
  stem3: string | null
  pronunciations: string[]
  flags: FlagMap
}

export type SaveEntry = {
  heading: string
  type: EntryType
  etymology: string | null
  normativeComment: string | null
  scientificName: string | null
  source: string | null
  notes: string | null
  flags: FlagMap
}

export type SenseOrigin = 'SUGGESTED' | 'CLUSTERED' | 'MANUAL'

export type Sense = {
  approved: boolean
  existingSenseId: number | null
  origin: SenseOrigin | null
  id: string
  gloss: string
  generatedDefinition: string | null
  modelReason: string | null
  modelSenseType: string | null
  modelConfidence: number | null
  parentSenseId: string | null
  // Position among siblings, as in Tēzaurs (shown as "2" or "2.1"). Null while not in the draft.
  orderNo: number | null
  flags: FlagMap
}

export type SaveSense = {
  id?: string
  gloss: string
  approved?: boolean
  parentSenseId?: string | null
  flags?: FlagMap
}

export type TezaursOption = {
  id: number
  code: string
  label: string
}

export type TezaursParadigm = {
  id: number
  code: string
  label: string
  stems: number
  legacyNo: number | null
  data: Record<string, unknown> | null
}

export type TezaursFlagDefinition = {
  name: string
  label: string
  description: string | null
  multiple: boolean
  permittedValues: string
  scopes: string[]
  values: string[]
}

export type TezaursFormOptions = {
  lexemeRoles: TezaursOption[]
  paradigms: TezaursParadigm[]
  flags: TezaursFlagDefinition[]
}

export type UsageDecision = 'USED' | 'NOT_CONFIRMED' | 'INVENTED'

export type SaveExample = {
  source: 'CORPUS' | 'EXTERNAL'
  corpus: string | null
  tokenNumber: number | null
  query: string
  citation: string
  matchStart?: number | null
  matchEnd?: number | null
  url: string | null
  reference: string | null
  note: string | null
}

export type Example = SaveExample & {
  senseId: string | null
  modelNoiseCode: string | null
  modelNoiseReason: string | null
  approved: boolean
  corpusLabel: string | null
  sourceLabel: string | null
  sourceUrl: string | null
  corpusExampleUrl: string | null
  id: string
  createdBy: string | null
  createdAt: string
}

export type SelectCorpusExamples = {
  corpus: string
  query: string
  includeWordForms: boolean
  count: number | null
}

export type CorpusExample = {
  tokenNumber: number
  left: string
  match: string
  right: string
  citation: string
  reference: string
  sourceLabel: string | null
  sourceUrl: string | null
  corpusExampleUrl: string
  saved: Pick<Example, 'id' | 'approved' | 'senseId'> | null
}

export type CorpusSearchResult = {
  corpus: string
  label: string
  query: string
  page: number
  pageSize: number
  total: number
  examples: CorpusExample[]
}

export type ExampleSourceCount = {
  id: string | null
  label: string
  total: number | null
}

export type CorpusMatchCount = ExampleSourceCount & {
  id: string
  error: string | null
}

export type SavedExampleCounts = {
  total: number
  unassigned: number
  bySense: Record<string, number>
  approvedBySense: Record<string, number>
}

export type SavedExamplePage = {
  items: Example[]
  page: number
  totalPages: number
  total: number
  approvedTotal: number
}

export type ModelOptionResponse = {
  id: string
  label: string
}
