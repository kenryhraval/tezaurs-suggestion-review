import type { LoaderFunctionArgs } from 'react-router'
import type { CurrentUser } from '../api/types'
import * as authApi from '../api/auth'

export async function loadCurrentUser({ request }: LoaderFunctionArgs): Promise<CurrentUser> {
  try {
    return await authApi.getCurrentUser(request.signal)
  } catch {
    return { username: null }
  }
}
