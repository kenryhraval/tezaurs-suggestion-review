import MarkdownIt from 'markdown-it'

const glossParser = new MarkdownIt('zero', { html: false })
  .enable(['escape', 'emphasis'])

type Props = {
  gloss: string | null
}

export function TezaursGloss({ gloss }: Props) {
  if (!gloss) return null

  return <span dangerouslySetInnerHTML={{ __html: glossParser.renderInline(gloss) }} />
}
