import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { test, expect, type Page, type Route } from '@playwright/test'

// API interceptada: não depende de backend, Cognito nem provedor de IA.
const NOTEBOOK = { id: 'n1', name: 'Contratos 2026', description: null, createdAt: '2026-12-12T12:00:00Z', updatedAt: '2026-12-12T12:00:00Z' }
const LONG_URL_NAME = `docs.exemplo.com/${'caminho-muito-longo/'.repeat(10)}`
const source = (id: string, name: string, type: string, status: string, errorMessage: string | null = null) => ({
  id, name, type, status, errorMessage, errorCode: errorMessage && 'PAGE_NOT_FOUND', createdAt: NOTEBOOK.createdAt,
})
const SOURCES = [
  source('s1', 'contrato.pdf', 'FILE', 'READY'),
  source('s2', LONG_URL_NAME, 'URL', 'PROCESSING'),
  source('s3', 'site.com/x', 'URL', 'FAILED', 'Página não encontrada.'),
]
const conversation = (id: string, preview: string | null) => ({ id, notebookId: 'n1', createdAt: NOTEBOOK.createdAt, preview })
const HISTORY = Array.from({ length: 30 }, (_, i) => ({
  id: `m${i}`, role: i % 2 ? 'assistant' : 'user', content: `Mensagem ${i}. ${'Texto longo de exemplo. '.repeat(12)}`, createdAt: NOTEBOOK.createdAt,
}))
const TECHNICAL = /PENDING|PROCESSING|READY|FAILED|\bsources?\b|dev local|undefined|null/i

type Handler = (route: Route) => unknown

async function mockApi(page: Page, overrides: Record<string, Handler> = {}) {
  const jwt = `x.${btoa(JSON.stringify({ exp: 4102444800 }))}.x`
  await page.addInitScript((token) => {
    sessionStorage.setItem('notebooklm.directAuth.session', JSON.stringify({ accessToken: token, idToken: token, refreshToken: 'x' }))
  }, jwt)
  const handlers: Record<string, Handler> = {
    'GET /notebooks': (r) => r.fulfill({ json: { content: [NOTEBOOK] } }),
    'GET /notebooks/n1': (r) => r.fulfill({ json: { ...NOTEBOOK, sources: SOURCES } }),
    'GET /notebooks/n1/sources': (r) => r.fulfill({ json: SOURCES }),
    'GET /notebooks/n1/conversations': (r) => r.fulfill({ json: [conversation('c1', null), conversation('c2', 'Quais são as multas?')] }),
    'GET /conversations/c1/messages': (r) => r.fulfill({ json: [] }),
    'GET /conversations/c2/messages': (r) => r.fulfill({ json: HISTORY }),
    ...overrides,
  }
  await page.route('**/api/v1/**', (route) => {
    const request = route.request()
    const key = `${request.method()} ${new URL(request.url()).pathname.replace('/api/v1', '')}`
    return handlers[key] ? handlers[key](route) : route.fulfill({ status: 500, json: { error: 'X', message: `sem mock: ${key}` } })
  })
}

test('fontes: estados legíveis e nenhum termo técnico', async ({ page }) => {
  await mockApi(page)
  await page.goto('/notebooks')
  await expect(page.getByRole('link', { name: 'Contratos 2026' })).toBeVisible()
  expect(await page.locator('body').innerText()).not.toMatch(TECHNICAL)

  await page.getByRole('link', { name: 'Contratos 2026' }).click()
  await expect(page.getByRole('heading', { name: 'Fontes · 1' })).toBeVisible()
  await expect(page.getByText('Lendo o conteúdo…')).toBeVisible()
  await expect(page.getByText('Página não encontrada.')).toBeVisible()
  await expect(page).toHaveTitle(/Contratos 2026/)
  expect(await page.locator('body').innerText()).not.toMatch(TECHNICAL)
})

test('adicionar link: contrato, recusa da API e sucesso', async ({ page }) => {
  const bodies: unknown[] = []
  await mockApi(page, {
    'POST /notebooks/n1/sources': (r) => {
      bodies.push(r.request().postDataJSON())
      return bodies.length === 1
        ? r.fulfill({ status: 400, json: { error: 'INVALID_URL', message: 'texto técnico' } })
        : r.fulfill({ status: 202, json: source('s4', 'exemplo.com/a', 'URL', 'PENDING') })
    },
  })
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Adicionar fontes' }).click()
  const dialog = page.getByRole('dialog', { name: 'Adicionar fontes' })
  const field = dialog.getByLabel('Link de uma página')
  const submit = dialog.getByRole('button', { name: 'Adicionar link' })

  await field.fill('http://exemplo.com')
  await submit.click()
  expect(bodies).toHaveLength(0)

  await field.fill('https://exemplo.com/a')
  await submit.click()
  await expect(dialog.getByRole('alert')).toHaveText('Informe um link https válido.')
  await expect(field).toHaveValue('https://exemplo.com/a')

  await submit.click()
  await expect(dialog).toBeHidden()
  await expect(page.locator('.source-item').first()).toContainText('exemplo.com/a')
  expect(bodies).toEqual(Array(2).fill({ type: 'URL', url: 'https://exemplo.com/a' }))
})

test('adicionar arquivo: multipart com o campo file, e recusa por formato', async ({ page }) => {
  let body = ''
  await mockApi(page, {
    'POST /notebooks/n1/sources': (r) => {
      body = r.request().postData() ?? ''
      return r.fulfill({ status: 415, json: { error: 'UNSUPPORTED_FILE_TYPE', message: 'Formato de arquivo nao suportado' } })
    },
  })
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Adicionar fontes' }).click()
  await page.locator('input[type=file]').setInputFiles({ name: 'a.md', mimeType: 'text/markdown', buffer: Buffer.from('# oi') })
  await expect(page.getByRole('dialog').getByRole('alert')).toHaveText('Esse tipo de arquivo não é aceito. Use PDF, DOCX ou Markdown.')
  expect(body).toContain('name="file"; filename="a.md"')
})

test('chat: bloqueia envio duplo, conclui e dá título à conversa', async ({ page }) => {
  let release = () => {}
  let sends = 0
  await mockApi(page, {
    'POST /conversations/c1/messages': async (r) => {
      sends++
      await new Promise<void>((resolve) => (release = resolve))
      await r.fulfill({ contentType: 'text/event-stream', body: 'data: {"token":"Olá!"}\n\ndata: {"done":true,"messageId":"m1"}\n\n' })
    },
  })
  await page.goto('/notebooks/n1')
  const field = page.getByLabel('Sua pergunta')
  await field.fill('Qual o prazo?')
  await expect(page.getByRole('button', { name: 'Enviar' })).toBeEnabled() // conversa carregada
  await field.press('Enter')
  await expect(page.getByText('Pensando…')).toBeVisible()
  await expect(page.locator('.conversation-item').first()).toContainText('Qual o prazo?')

  await field.fill('segunda')
  await field.press('Enter')
  await expect(page.getByRole('button', { name: 'Enviar' })).toBeDisabled()
  await expect(field).toHaveValue('segunda')
  expect(sends).toBe(1)

  release()
  await expect(page.getByText('Olá!')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Enviar' })).toBeEnabled()
})

for (const [name, reply] of [
  ['evento de erro', { contentType: 'text/event-stream', body: 'data: {"error":"STREAM_ERROR"}\n\n' }],
  ['stream sem done', { contentType: 'text/event-stream', body: 'data: {"token":"par"}\n\n' }],
  ['HTTP 500', { status: 500, body: '' }],
] as const) {
  test(`chat: falha (${name}) devolve a pergunta ao campo`, async ({ page }) => {
    let sends = 0
    await mockApi(page, {
      'POST /conversations/c1/messages': (r) => {
        sends++
        return r.fulfill(reply)
      },
    })
    await page.goto('/notebooks/n1')
    const field = page.getByLabel('Sua pergunta')
    await field.fill('Qual o prazo?')
    await expect(page.getByRole('button', { name: 'Enviar' })).toBeEnabled() // conversa carregada
    await field.press('Enter')
    await expect(page.getByText('Sua pergunta voltou para o campo abaixo.')).toBeVisible()
    await expect(field).toHaveValue('Qual o prazo?')
    await expect(page.getByRole('button', { name: 'Enviar' })).toBeEnabled()
    await page.waitForTimeout(1500) // a lib reconectaria sozinha em 1s
    expect(sends).toBe(1)
  })
}

test('conversa longa: só as mensagens rolam, abrindo no fim', async ({ page }) => {
  await mockApi(page)
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: /Quais são as multas/ }).click()
  await expect(page.getByText('Mensagem 29.')).toBeInViewport()
  await expect(page.getByLabel('Sua pergunta')).toBeInViewport()
  expect(await page.evaluate(() => document.documentElement.scrollHeight <= window.innerHeight)).toBe(true)
})

test('notebook: falha ao excluir devolve o card e mostra o erro', async ({ page }) => {
  await mockApi(page, { 'DELETE /notebooks/n1': (r) => r.fulfill({ status: 500, body: '' }) })
  await page.goto('/notebooks')
  await page.getByRole('button', { name: 'Excluir notebook Contratos 2026' }).click()
  await expect(page).toHaveURL(/\/notebooks$/)
  await page.getByRole('dialog').getByRole('button', { name: 'Excluir', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('Não foi possível excluir')
  await expect(page.getByRole('link', { name: 'Contratos 2026' })).toBeVisible()
})

test('falha de carga oferece nova tentativa, sem estado vazio', async ({ page }) => {
  let failing = true
  await mockApi(page, {
    'GET /notebooks': (r) => (failing ? r.fulfill({ status: 500, body: '' }) : r.fulfill({ json: { content: [NOTEBOOK] } })),
  })
  await page.goto('/notebooks')
  await expect(page.getByText('Não foi possível carregar seus notebooks.')).toBeVisible()
  failing = false
  await page.getByRole('button', { name: 'Tentar de novo' }).click()
  await expect(page.getByRole('link', { name: 'Contratos 2026' })).toBeVisible()
})

test('notebook inexistente', async ({ page }) => {
  await mockApi(page, { 'GET /notebooks/n1': (r) => r.fulfill({ status: 404, json: { error: 'NOTEBOOK_NOT_FOUND', message: 'x' } }) })
  await page.goto('/notebooks/n1')
  await expect(page.getByText('Não encontramos este notebook.')).toBeVisible()
})

test('excluir a última conversa cria outra', async ({ page }) => {
  let deleted = false
  await mockApi(page, {
    'GET /notebooks/n1/conversations': (r) => r.fulfill({ json: deleted ? [] : [conversation('c2', 'Quais são as multas?')] }),
    'DELETE /notebooks/n1/conversations/c2': (r) => {
      deleted = true
      return r.fulfill({ status: 204 })
    },
    'POST /notebooks/n1/conversations': (r) => r.fulfill({ status: 201, json: conversation('c1', null) }),
  })
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Excluir conversa' }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Excluir', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeHidden()
  await expect(page.locator('.conversation-item')).toHaveText(/Nova conversa/)
  await expect(page.getByLabel('Sua pergunta')).toBeVisible()
})

test('modal: Esc fecha e devolve o foco; cancelar arquivo não fecha', async ({ page }) => {
  await mockApi(page)
  await page.goto('/notebooks/n1')
  const opener = page.getByRole('button', { name: 'Adicionar fontes' })
  await opener.click()
  await page.locator('input[type=file]').dispatchEvent('cancel', { bubbles: true })
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toBeHidden()
  await expect(opener).toBeFocused()
})

test('gavetas no celular: abrem, prendem o foco e fecham com Esc', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 700 })
  await mockApi(page)
  await page.goto('/notebooks/n1')
  await expect(page.getByText('contrato.pdf')).toBeHidden()
  const opener = page.getByRole('button', { name: 'Fontes', exact: true })
  await opener.click()
  await expect(page.getByText('contrato.pdf')).toBeVisible()

  // Esc com modal por cima fecha só o modal
  await page.getByRole('button', { name: 'Adicionar fontes' }).click()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toBeHidden()
  await expect(page.getByText('contrato.pdf')).toBeVisible()

  await page.keyboard.press('Escape')
  await expect(page.getByText('contrato.pdf')).toBeHidden()
  await expect(opener).toBeFocused()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})

test('painéis recolhem e reabrem no desktop', async ({ page }) => {
  await mockApi(page)
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Recolher Fontes' }).click()
  await expect(page.getByText('contrato.pdf')).toBeHidden()
  await page.getByRole('button', { name: 'Fontes', exact: true }).click()
  await expect(page.getByText('contrato.pdf')).toBeVisible()
})

test('largura média: gaveta do Estúdio deixa a coluna Fontes fora do Tab', async ({ page }) => {
  await page.setViewportSize({ width: 1024, height: 700 })
  await mockApi(page)
  await page.goto('/notebooks/n1')
  await expect(page.getByText('contrato.pdf')).toBeVisible()
  await page.getByRole('button', { name: 'Estúdio', exact: true }).click()
  for (let i = 0; i < 12; i++) {
    await page.keyboard.press('Tab')
    expect(await page.evaluate(() => !!document.activeElement?.closest('.panel--left, .topbar, .shell-main'))).toBe(false)
  }
})

test('quiz: falha não mostra o motivo técnico', async ({ page }) => {
  await mockApi(page, {
    'POST /conversations/c1/quizzes': (r) => r.fulfill({ status: 202, json: { quizId: 'q1', status: 'PENDING' } }),
    'GET /conversations/c1/quizzes/q1': (r) => r.fulfill({ json: { quizId: 'q1', status: 'FAILED', errorMessage: 'Saida do modelo invalida' } }),
  })
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Quiz' }).click()
  await page.getByRole('button', { name: 'Criar quiz' }).click()
  await expect(page.getByText('Criando seu quiz…')).toBeVisible()
  await expect(page.getByRole('dialog').getByRole('alert')).toHaveText('Não foi possível criar o quiz.')
  await expect(page.getByRole('button', { name: 'Tentar de novo' })).toBeVisible()
})

test('quiz: responde e vê o resultado', async ({ page }) => {
  const question = (n: number) => ({ question: `Pergunta ${n}?`, options: ['a', 'b', 'c', 'd'], correctIndex: 0, explanation: 'Porque sim.' })
  await mockApi(page, {
    'POST /conversations/c1/quizzes': (r) => r.fulfill({ status: 202, json: { quizId: 'q1', status: 'PENDING' } }),
    'GET /conversations/c1/quizzes/q1': (r) => r.fulfill({ json: { quizId: 'q1', status: 'COMPLETED', questions: [question(1), question(2)] } }),
  })
  await page.goto('/notebooks/n1')
  await page.getByRole('button', { name: 'Quiz' }).click()
  await page.getByRole('button', { name: 'Criar quiz' }).click()
  await page.getByRole('button', { name: 'a', exact: true }).click()
  await expect(page.getByText('Correto.')).toBeVisible()
  await page.getByRole('button', { name: 'Próxima' }).click()
  await page.getByRole('button', { name: 'b', exact: true }).click()
  await page.getByRole('button', { name: 'Ver resultado' }).click()
  await expect(page.getByText('Resultado: 1 de 2 (50%)')).toBeVisible()
})

test('etapas da resposta: sem nome técnico nem duração', async ({ page }) => {
  const tool = (data: object) => `data: ${JSON.stringify({ toolCall: { id: 't1', name: 'search_kbs', ...data } })}\n\n`
  await mockApi(page, {
    'POST /conversations/c1/messages': (r) =>
      r.fulfill({
        contentType: 'text/event-stream',
        body: tool({ status: 'start' }) + tool({ status: 'end', durationMs: 850 }) + 'data: {"token":"Pronto"}\n\ndata: {"done":true}\n\n',
      }),
  })
  await page.goto('/notebooks/n1')
  await page.getByLabel('Sua pergunta').fill('oi')
  await page.getByRole('button', { name: 'Enviar' }).click()
  await page.getByRole('button', { name: '1 etapa concluída' }).click()
  await expect(page.locator('.tool-step')).toContainText('Trabalhando nisso')
  expect(await page.locator('.tool-trace').innerText()).not.toMatch(/search_kbs|850/)
})

// Servidor real e lento: rota interceptada não gera progresso de envio.
test('upload: percentual real, finalização e entrada na lista', async ({ page }) => {
  let respond = () => {}
  const released = new Promise<void>((resolve) => (respond = resolve))
  const server = createServer((req, res) => {
    const headers = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': '*, Authorization', 'Content-Type': 'application/json' }
    const json = (body: unknown) => res.writeHead(200, headers).end(JSON.stringify(body))
    if (req.method === 'POST') {
      req.on('data', () => {
        req.pause()
        setTimeout(() => req.resume(), 5)
      })
      req.on('end', () => released.then(() => json(source('s9', 'grande.pdf', 'FILE', 'PENDING'))))
    } else if (req.method === 'OPTIONS') json({})
    else if (req.url?.endsWith('/conversations')) json([conversation('c1', null)])
    else if (req.url?.endsWith('/messages')) json([])
    else if (req.url?.endsWith('/sources')) json([source('s9', 'grande.pdf', 'FILE', 'PROCESSING')])
    else json({ ...NOTEBOOK, sources: [] })
  })
  await new Promise<void>((resolve) => server.listen(0, resolve))
  try {
    await mockApi(page)
    await page.unroute('**/api/v1/**')
    const apiBaseUrl = `http://localhost:${(server.address() as AddressInfo).port}`
    await page.route('**/config.js', (r) =>
      r.fulfill({ contentType: 'text/javascript', body: `window.__APP_CONFIG__ = ${JSON.stringify({ apiBaseUrl })}` }),
    )
    await page.goto('/notebooks/n1')
    await page.getByRole('button', { name: 'Adicionar fontes' }).first().click()
    await page.evaluate(() => {
      const seen = ((window as unknown as { seen: string[] }).seen = [])
      new MutationObserver(() => {
        const text = document.querySelector('.upload-progress small')?.textContent
        if (text) (seen as string[]).push(text)
      }).observe(document.body, { subtree: true, childList: true, characterData: true })
    })
    await page.locator('input[type=file]').setInputFiles({ name: 'grande.pdf', mimeType: 'application/pdf', buffer: Buffer.alloc(20 * 1024 * 1024) })

    const dialog = page.getByRole('dialog')
    await expect(dialog.getByText('Finalizando o envio…')).toBeVisible({ timeout: 20000 })
    const seen = await page.evaluate(() => (window as unknown as { seen: string[] }).seen)
    const middle = new Set(seen.map((text) => Number(/(\d+)%/.exec(text)?.[1])).filter((n) => n > 0 && n < 100))
    expect(middle.size).toBeGreaterThan(1)
    await expect(dialog.getByRole('button', { name: 'Adicionar link' })).toBeDisabled()

    // fechar não cancela: o progresso continua no painel
    await page.keyboard.press('Escape')
    await expect(page.locator('.panel--left').getByText('Finalizando o envio…')).toBeVisible()
    respond()
    await expect(page.locator('.source-item')).toContainText('Na fila…')
    await expect(page.locator('.source-item')).toContainText('Lendo o conteúdo…')
  } finally {
    server.closeAllConnections()
    server.close()
  }
})

for (const reducedMotion of ['no-preference', 'reduce'] as const) {
  test(`indicadores de preparo seguem animados (movimento: ${reducedMotion})`, async ({ page }) => {
    await page.emulateMedia({ reducedMotion })
    await mockApi(page)
    await page.goto('/notebooks/n1')
    await expect(page.getByText('Lendo o conteúdo…')).toBeVisible()
    for (const [selector, name] of [['.icon-spinner', 'spin'], ['.progress--indeterminate .progress__bar', 'progress-slide']]) {
      const el = page.locator(selector).first()
      await expect(el).toHaveCSS('animation-name', name)
      const before = await el.evaluate((node) => getComputedStyle(node).transform)
      await expect.poll(() => el.evaluate((node) => getComputedStyle(node).transform)).not.toBe(before)
    }
  })
}
