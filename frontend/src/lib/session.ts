const TOKEN_KEY = 'opspilot.access-token'

export const tokenStore = {
  get(): string | null {
    try {
      return window.sessionStorage.getItem(TOKEN_KEY)
    } catch {
      return null
    }
  },
  set(token: string) {
    try {
      window.sessionStorage.setItem(TOKEN_KEY, token)
    } catch {
      // Storage can be unavailable in hardened browser contexts; the in-memory
      // auth state still works for the current render session.
    }
  },
  clear() {
    try {
      window.sessionStorage.removeItem(TOKEN_KEY)
    } catch {
      // ignore
    }
  },
}

export const UNAUTHORIZED_EVENT = 'opspilot:unauthorized'
