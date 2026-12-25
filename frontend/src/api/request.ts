export async function request(path: string, options?: RequestInit): Promise<Response> {
  const response = await fetch(path, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  })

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

    if (Array.isArray(error?.fieldErrors) && error.fieldErrors.length > 0) {
      const fields = error.fieldErrors.map((violation: { field: string }) => violation.field).join(', ')
      message += ` Neatbilstošie lauki: ${fields}.`
    }

    throw new Error(message)
  }

  return response
}

// The server's message for a failed request, or the fallback for any other error.
export function errorMessage(cause: unknown, fallback: string): string {
  return cause instanceof Error ? cause.message : fallback
}
