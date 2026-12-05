import type { FlagMap, TezaursFlagDefinition, Lexeme, SaveLexeme } from '../../api/types'

export function parsePipeSeparatedValues(text: string): string[] {
  return text.split('|').map((value) => value.trim()).filter((value) => value !== '')
}

export function normalizeFlagValues(flags: FlagMap, definitions: TezaursFlagDefinition[]): FlagMap {
  const parsed = { ...flags }
  for (const definition of definitions) {
    const value = parsed[definition.name]
    if (definition.multiple && typeof value === 'string') parsed[definition.name] = parsePipeSeparatedValues(value)
  }
  return parsed
}

export function buildLexemeSaveRequest(lexeme: Lexeme): SaveLexeme {
  return { lemma: lexeme.lemma, primary: lexeme.primary, roleId: lexeme.roleId, paradigmId: lexeme.paradigmId,
    stem1: lexeme.stem1, stem2: lexeme.stem2, stem3: lexeme.stem3,
    pronunciations: lexeme.pronunciations, flags: lexeme.flags }
}
