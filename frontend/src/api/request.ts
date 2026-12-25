export async function request(path: string, options?: RequestInit): Promise<Response> {
  let response: Response
  try {
    response = await fetch(path, {
      headers: { 'Content-Type': 'application/json' },
      ...options,
    })
  } catch (cause) {
    // A cancelled request is not an error to show
    if (cause instanceof DOMException && cause.name === 'AbortError') throw cause
    throw new Error('Neizdevās sazināties ar serveri. Pārbaudiet savienojumu un mēģiniet vēlreiz.', { cause })
  }

  if (!response.ok) {
    const error = await response.json().catch(() => null)
    let message = typeof error?.message === 'string' && error.message.trim() ? error.message : ''

    if (!message) {
      switch (response.status) {
        case 400:
          message = 'Pārbaudiet ievadītos datus.'
          break
        case 401:
        case 403:
          message = 'Lai veiktu šo darbību, jāpiesakās.'
          break
        case 404:
          message = 'Ieraksts netika atrasts.'
          break
        default:
          message = 'Pieprasījumu neizdevās izpildīt.'
      }
    }

    throw new Error(message)
  }

  return response
}

// The message to show for a failed request (the server's own message, see request); empty when nothing failed.
export function errorMessage(cause: unknown): string {
  if (cause === null || cause === undefined) return ''
  return cause instanceof Error ? cause.message : 'Radās neparedzēta kļūda.'
}
