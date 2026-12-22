import { test, expect, type Page } from '@playwright/test'

function trackErrors(page: Page) {
  const errors: string[] = []
  page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`))
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(`console: ${msg.text()}`)
  })
  return errors
}

test('login -> notebooks -> workspace sem erro no console', async ({ page }) => {
  const errors = trackErrors(page)

  // /config.js só existe no deploy; no ambiente local o 404 é esperado
  await page.route('**/config.js', (route) => route.fulfill({ contentType: 'text/javascript', body: '' }))
  await page.goto('/')
  await page.waitForSelector('h1')

  const email = `console-check-${Date.now()}@example.com`
  await page.getByLabel('E-mail').fill(email)
  await page.getByLabel('Senha').fill('Teste@1234')
  await page.getByRole('button', { name: 'Criar conta' }).click()

  await page.waitForURL('**/notebooks', { timeout: 10000 })
  await page.waitForTimeout(1000)
  console.log('ERRORS AFTER /notebooks:', JSON.stringify(errors, null, 2))
  expect(errors, `erros em /notebooks: ${JSON.stringify(errors)}`).toEqual([])

  await page.getByRole('button', { name: 'Criar notebook' }).click()
  await page.getByLabel('Nome do notebook').fill('e2e workspace notebook')
  await page.getByRole('button', { name: 'Criar', exact: true }).click()
  await page.waitForURL('**/notebooks/*', { timeout: 10000 })
  await page.waitForTimeout(1500)

  console.log('ERRORS AFTER /notebooks/:id:', JSON.stringify(errors, null, 2))
  expect(errors, `erros em /notebooks/:id: ${JSON.stringify(errors)}`).toEqual([])
})
