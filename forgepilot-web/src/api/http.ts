const TOKEN_KEY = 'forgepilot.accessToken'

export function getAccessToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setAccessToken(token: string | null) {
  if (token == null || token === '') {
    localStorage.removeItem(TOKEN_KEY)
  } else {
    localStorage.setItem(TOKEN_KEY, token)
  }
}

export class ApiError extends Error {
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export async function apiFetch<T>(path: string, init: RequestInit & { timeoutMs?: number } = {}): Promise<T> {
  const { timeoutMs, ...rest } = init
  const headers = new Headers(rest.headers)
  if (!headers.has('Content-Type') && rest.body && !(rest.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json')
  }
  const token = getAccessToken()
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  let signal = rest.signal
  let timer: ReturnType<typeof setTimeout> | undefined
  const abortOnTimeout = timeoutMs != null && timeoutMs > 0 && signal == null
  if (abortOnTimeout) {
    const controller = new AbortController()
    signal = controller.signal
    timer = setTimeout(() => controller.abort(), timeoutMs)
  }
  let response: Response
  try {
    response = await fetch(path, { ...rest, headers, signal })
  } catch (err) {
    if (abortOnTimeout && err instanceof DOMException && err.name === 'AbortError') {
      throw new ApiError(0, '请求超时，请稍后重试。已停止等待，不会自动再次提交。')
    }
    throw err
  } finally {
    if (timer != null) clearTimeout(timer)
  }
  if (response.status === 401) {
    setAccessToken(null)
  }
  if (!response.ok) {
    let message = `请求失败 ${response.status}`
    try {
      const body = await response.json()
      if (body?.message) {
        message = body.message
      }
    } catch {
      // ignore
    }
    throw new ApiError(response.status, message)
  }
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}
