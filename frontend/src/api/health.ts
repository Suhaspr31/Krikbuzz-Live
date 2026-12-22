export type HealthResponse = { status: 'ok' | string }

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080').replace(/\/$/, '')

export async function getHealth(signal?: AbortSignal): Promise<HealthResponse> {
  const response = await fetch(`${apiBaseUrl}/api/health`, { signal })
  if (!response.ok) throw new Error(`Health request failed (${response.status})`)
  const payload: unknown = await response.json()
  if (typeof payload !== 'object' || payload === null || !('status' in payload) || payload.status !== 'ok') {
    throw new Error('Unexpected health response')
  }
  return payload as HealthResponse
}
