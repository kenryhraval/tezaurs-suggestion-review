import type { Lexeme, SaveLexeme } from '../../api/types'

export function buildLexemeSaveRequest(lexeme: Lexeme): SaveLexeme {
  return { lemma: lexeme.lemma, primary: lexeme.primary, roleId: lexeme.roleId, paradigmId: lexeme.paradigmId,
    stem1: lexeme.stem1, stem2: lexeme.stem2, stem3: lexeme.stem3 }
}
