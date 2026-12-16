import type { Problem } from './types'

/** Thrown for every non-2xx answer. `code` is the backend's stable error code, e.g. "SLOT_TAKEN". */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly problem: Problem

  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? `HTTP ${problem.status}`)
    this.status = problem.status
    this.code = problem.code ?? `HTTP_${problem.status}`
    this.problem = problem
  }
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  token?: string | null
  /** For endpoints that need one (holds, confirm). Reuse the SAME key when retrying the same action. */
  idempotencyKey?: string
}

let onUnauthorized: (() => void) | null = null

/** The auth layer registers this: a 401 on a logged-in call means the token expired, so log out. */
export function setUnauthorizedHandler(handler: (() => void) | null) {
  onUnauthorized = handler
}

/** Calls /api/v1 + path. Returns the parsed JSON body, or throws ApiError with the problem details. */
export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (options.token) headers.Authorization = `Bearer ${options.token}`
  if (options.idempotencyKey) headers['Idempotency-Key'] = options.idempotencyKey

  const response = await fetch(`/api/v1${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  const text = await response.text()
  const json: unknown = text ? JSON.parse(text) : undefined

  if (!response.ok) {
    if (response.status === 401 && options.token) onUnauthorized?.()
    throw new ApiError((json as Problem | undefined) ?? { status: response.status })
  }
  return json as T
}

/**
 * Runs a request; if the NETWORK fails (no answer at all), waits a moment and tries once more.
 * The caller passes the same idempotency key both times, so the server does the work at most once
 * and the retry gets the saved answer.
 */
export async function withOneRetry<T>(request: () => Promise<T>): Promise<T> {
  try {
    return await request()
  } catch (error) {
    if (error instanceof ApiError) throw error // the server answered; don't retry
    await new Promise((resolve) => setTimeout(resolve, 1000))
    return request()
  }
}

/** Human-readable text for an error, for showing in the UI. */
export function messageOf(error: unknown): string {
  if (error instanceof ApiError) {
    const fields = error.problem.errors?.map((e) => `${e.field}: ${e.message}`).join('; ')
    return fields ? `${error.message} (${fields})` : error.message
  }
  return 'Could not reach the server. Check your connection and try again.'
}
