import { config } from '../config'
import type { ApiErrorBody } from './types'

const API_BASE_URL = config.apiBaseUrl

export class ApiError extends Error {
  status: number
  code: string

  constructor(status: number, body: ApiErrorBody) {
    super(body.message)
    this.status = status
    this.code = body.error
  }
}

const FRIENDLY_ERRORS: Record<string, string> = {
  INVALID_URL: 'Informe um link https válido.',
  UNSUPPORTED_FILE_TYPE: 'Esse tipo de arquivo não é aceito. Use PDF, DOCX ou Markdown.',
  NOTEBOOK_NOT_FOUND: 'Não encontramos este notebook.',
  SOURCE_NOT_FOUND: 'Esta fonte já foi removida.',
  CONVERSATION_NOT_FOUND: 'Esta conversa não existe mais.',
  QUIZ_NOT_FOUND: 'Não encontramos este quiz. Gere um novo.',
  VALIDATION_ERROR: 'Confira os dados e tente de novo.',
}

// `message` da API é técnica: a UI só mostra texto traduzido pelo código, ou o fallback da ação
export function friendlyError(err: unknown, fallback: string): string {
  return (err instanceof ApiError && FRIENDLY_ERRORS[err.code]) || fallback
}

let unauthorizedHandler: (() => void) | null = null

export function setUnauthorizedHandler(handler: (() => void) | null) {
  unauthorizedHandler = handler
}

// Spring devolve 401 com corpo vazio — só o status é confiável
export function handleUnauthorized() {
  unauthorizedHandler?.()
}

// XMLHttpRequest porque fetch não informa progresso de envio
export function apiUpload<T>(path: string, token: string, body: FormData, onProgress: (percent: number) => void): Promise<T> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('POST', `${API_BASE_URL}${path}`)
    xhr.setRequestHeader('Authorization', `Bearer ${token}`)
    xhr.responseType = 'json'
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) onProgress(Math.round((event.loaded / event.total) * 100))
    }
    xhr.onload = () => {
      if (xhr.status === 401) handleUnauthorized()
      if (xhr.status >= 200 && xhr.status < 300) resolve(xhr.response as T)
      else reject(new ApiError(xhr.status, xhr.response ?? { error: 'UNKNOWN_ERROR', message: xhr.statusText }))
    }
    xhr.onerror = () => reject(new Error('upload failed'))
    xhr.send(body)
  })
}

export async function apiFetch<T>(path: string, token: string, init: RequestInit = {}): Promise<T> {
  const isFormData = init.body instanceof FormData
  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...init,
    headers: {
      Authorization: `Bearer ${token}`,
      ...(isFormData ? {} : { 'Content-Type': 'application/json' }),
      ...init.headers,
    },
  })

  if (response.status === 401) {
    handleUnauthorized()
  }

  if (!response.ok) {
    const body: ApiErrorBody = await response.json().catch(() => ({
      error: 'UNKNOWN_ERROR',
      message: response.statusText,
    }))
    throw new ApiError(response.status, body)
  }

  if (response.status === 204) {
    return undefined as T
  }

  return response.json()
}
