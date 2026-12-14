import type { LoaderFunctionArgs } from 'react-router'
import type { CurrentUser } from '../api/types'
import * as userApi from '../api/user'

export async function loadCurrentUser({ request }: LoaderFunctionArgs): Promise<CurrentUser> {
  try {
    return await userApi.getCurrentUser(request.signal)
  } catch {
    return { username: null }
  }
}
