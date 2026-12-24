import { expect, test } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'
import { randomBytes } from 'node:crypto'

test('fan match journey uses the real isolated backend', async ({ page }) => {
  const email = `kl011a-${Date.now()}@example.test`
  const password = randomBytes(32).toString('base64url')
  await page.addInitScript({ content: `(() => { const NativeWebSocket = window.WebSocket; window.__krikbuzzSockets = []; window.WebSocket = class extends NativeWebSocket { constructor(url, protocols) { super(url, protocols); window.__krikbuzzSockets.push(this); } }; })()` })
  await page.goto('/')
  await expect(page.getByText('Match service connected')).toBeVisible()
  await expect(page.getByRole('heading', { name: /Krikbuzz Strikers.*Krikbuzz Challengers/ })).toBeVisible()
  await expect(page.locator('.seq')).toContainText(/SEQ\s+[1-9]\d*/)
  const firstSeq = Number((await page.locator('.seq').innerText()).replace(/\D/g, ''))
  await expect.poll(async () => Number((await page.locator('.seq').innerText()).replace(/\D/g, '')), { timeout: 10_000 }).toBeGreaterThan(firstSeq)

  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'Create an account' }).click()
  await page.getByLabel('Name').fill('KL E2E Fan')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Create FAN account' }).click()
  await expect(page.getByText('KL E2E Fan')).toBeVisible()

  await page.getByRole('navigation', { name: 'Match navigation' }).getByRole('button', { name: 'Predictions' }).click()
  const bucket = page.locator('label.choice').nth(1)
  await expect(bucket).toBeVisible({ timeout: 35_000 })
  await bucket.click()
  await page.getByRole('button', { name: 'Submit prediction' }).click()
  await expect(page.getByText('Prediction recorded by the match service.')).toBeVisible()

  await page.getByRole('navigation', { name: 'Match navigation' }).getByRole('button', { name: 'Leaderboard' }).click()
  await expect(page.getByRole('heading', { name: 'Leaderboard' })).toBeVisible()

  await page.getByRole('navigation', { name: 'Match navigation' }).getByRole('button', { name: 'Fan chat' }).click()
  await expect(page.getByText('Match conversation')).toBeVisible()
  await page.getByLabel('Write a chat message').fill('KL-011A browser check')
  await page.getByRole('button', { name: 'Send' }).click()
  await expect(page.getByText('KL-011A browser check')).toBeVisible()

  await page.getByRole('navigation', { name: 'Match navigation' }).getByRole('button', { name: 'Ask' }).click()
  await page.getByLabel('Your question').fill('What is the current score?')
  await page.locator('#main').getByRole('button', { name: 'Ask', exact: true }).click()
  await expect(page.locator('.answer-card p')).not.toBeEmpty()
  await expect(page.locator('.answer-card')).toContainText('DETERMINISTIC')

  const seqBeforeRefresh = await page.locator('.seq').innerText()
  await page.reload()
  await expect(page.getByRole('heading', { name: /Krikbuzz Strikers.*Krikbuzz Challengers/ })).toBeVisible()
  await expect(page.locator('.seq')).toContainText(/SEQ\s+[1-9]\d*/)
  expect(Number((await page.locator('.seq').innerText()).replace(/\D/g, ''))).toBeGreaterThanOrEqual(Number(seqBeforeRefresh.replace(/\D/g, '')))

  await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in', exact: true }).last().click()
  await expect(page.getByText('KL E2E Fan')).toBeVisible()
  await page.getByRole('button', { name: 'Sign out' }).click()

  const socketCount = await page.evaluate(() => window.__krikbuzzSockets.filter((socket) => socket.url.includes('/ws?')).length)
  await page.evaluate(() => window.__krikbuzzSockets.find((socket) => socket.url.includes('/ws?'))?.close(4001, 'E2E reconnect check'))
  await expect(page.locator('.score-foot')).toContainText('Reconnecting')
  await expect.poll(() => page.evaluate(() => window.__krikbuzzSockets.filter((socket) => socket.url.includes('/ws?')).length), { timeout: 10_000 }).toBeGreaterThan(socketCount)
  await expect(page.locator('.score-foot')).toContainText('Ball stream connected')
})

test('mobile layout remains navigable with zero axe violations', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/')
  await expect(page.getByRole('navigation', { name: 'Match navigation' })).toBeVisible()
  await expect(page.getByLabel('Current match score')).toBeVisible()
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(results.violations).toEqual([])
})
