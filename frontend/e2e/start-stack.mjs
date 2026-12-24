import { spawn, spawnSync } from 'node:child_process'
import { randomBytes, randomUUID } from 'node:crypto'
import { mkdir, rm, writeFile } from 'node:fs/promises'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const frontend = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const root = path.resolve(frontend, '..')
const backend = path.join(root, 'backend')
const containerName = `krikbuzz-e2e-${randomUUID().slice(0, 8)}`
const dbUser = 'krikbuzz_e2e'
const dbName = 'krikbuzz_e2e'
const dbPassword = randomBytes(24).toString('base64url')
const jwtSecret = randomBytes(32).toString('base64')
const backendPort = 8081
const frontendPort = 5174
const containerMarker = path.join(frontend, 'test-results', '.e2e-container')
const children = []
let cleaned = false

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { encoding: 'utf8', windowsHide: true, ...options })
  if (result.status !== 0) throw new Error(`${command} failed (${result.status ?? result.error?.message ?? 'unknown'}).`)
  return result.stdout.trim()
}

function stopProcess(child) {
  if (!child?.pid) return
  if (process.platform === 'win32') spawnSync('taskkill', ['/PID', String(child.pid), '/T', '/F'], { stdio: 'ignore', windowsHide: true })
  else child.kill('SIGTERM')
}

async function cleanup() {
  if (cleaned) return
  cleaned = true
  for (const child of children.reverse()) stopProcess(child)
  try { run('docker', ['rm', '--force', containerName], { stdio: 'ignore' }) } catch { /* Global teardown retries cleanup after forced Windows process shutdown. */ }
  await rm(containerMarker, { force: true })
}

async function waitFor(label, probe, timeoutMs = 120_000) {
  const end = Date.now() + timeoutMs
  while (Date.now() < end) {
    if (await probe()) return
    await delay(500)
  }
  throw new Error(`${label} did not become ready within ${timeoutMs} ms.`)
}

async function start() {
  await mkdir(path.dirname(containerMarker), { recursive: true })
  await writeFile(containerMarker, containerName, { encoding: 'utf8', mode: 0o600 })
  run('docker', ['run', '--detach', '--rm', '--name', containerName, '--publish', '127.0.0.1::5432',
    '--env', `POSTGRES_DB=${dbName}`, '--env', `POSTGRES_USER=${dbUser}`, '--env', `POSTGRES_PASSWORD=${dbPassword}`, 'postgres:17'])
  const portText = run('docker', ['port', containerName, '5432/tcp'])
  const hostPort = portText.match(/:(\d+)\s*$/)?.[1]
  if (!hostPort) throw new Error('Could not resolve the temporary PostgreSQL port.')
  await waitFor('Temporary PostgreSQL', () => {
    const result = spawnSync('docker', ['exec', containerName, 'pg_isready', '-U', dbUser, '-d', dbName], { stdio: 'ignore', windowsHide: true })
    return result.status === 0
  })

  const env = {
    ...process.env,
    DATABASE_URL: `jdbc:postgresql://127.0.0.1:${hostPort}/${dbName}`,
    DATABASE_USERNAME: dbUser,
    DATABASE_PASSWORD: dbPassword,
    JWT_SECRET_BASE64: jwtSecret,
    SERVER_PORT: String(backendPort),
    AI_PROVIDER: 'none',
    DEMO_SIMULATOR_ENABLED: 'true',
    DEMO_SIMULATOR_INTERVAL_MS: '3000',
    CORS_ALLOWED_ORIGINS: `http://127.0.0.1:${frontendPort},http://localhost:${frontendPort}`,
    WEBSOCKET_ALLOWED_ORIGINS: `http://127.0.0.1:${frontendPort},http://localhost:${frontendPort}`,
    JAVA_TOOL_OPTIONS: `${process.env.JAVA_TOOL_OPTIONS ?? ''} -Duser.timezone=UTC`.trim(),
  }
  const wrapper = path.join(backend, process.platform === 'win32' ? 'mvnw.cmd' : 'mvnw')
  let backendOutput = ''
  const backendChild = process.platform === 'win32'
    ? spawn(process.env.ComSpec ?? 'cmd.exe', ['/d', '/s', '/c', 'call mvnw.cmd -q spring-boot:run'], { cwd: backend, env, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true })
    : spawn(wrapper, ['-q', 'spring-boot:run'], { cwd: backend, env, stdio: ['ignore', 'pipe', 'pipe'] })
  const capture = (chunk) => { backendOutput = `${backendOutput}${chunk}`.slice(-20_000) }
  backendChild.stdout.on('data', capture)
  backendChild.stderr.on('data', capture)
  children.push(backendChild)
  await waitFor('Backend health endpoint', async () => {
    if (backendChild.exitCode !== null) throw new Error(`Backend exited with ${backendChild.exitCode}.\n${backendOutput}`)
    const response = await fetch(`http://127.0.0.1:${backendPort}/api/health`).catch(() => null)
    return response?.ok ?? false
  })

  const vite = path.join(frontend, 'node_modules', 'vite', 'bin', 'vite.js')
  const frontendChild = spawn(process.execPath, [vite, '--host', '127.0.0.1', '--port', String(frontendPort), '--strictPort'], {
    cwd: frontend,
    env: { ...env, KRIKBUZZ_BACKEND_URL: `http://127.0.0.1:${backendPort}` },
    stdio: 'ignore',
    windowsHide: true,
  })
  children.push(frontendChild)
  await waitFor('Frontend dev server', async () => {
    if (frontendChild.exitCode !== null) throw new Error(`Frontend exited with ${frontendChild.exitCode}.`)
    const response = await fetch(`http://127.0.0.1:${frontendPort}`).catch(() => null)
    return response?.ok ?? false
  })
  console.log('KL-011A E2E stack ready: isolated PostgreSQL, backend, and Vite.')
}

process.once('SIGINT', async () => { await cleanup(); process.exit(130) })
process.once('SIGTERM', async () => { await cleanup(); process.exit(143) })
process.once('exit', () => { if (!cleaned) void cleanup() })

try {
  await start()
  await new Promise(() => {})
} catch (error) {
  console.error(error instanceof Error ? error.message : 'E2E stack startup failed.')
  await cleanup()
  process.exitCode = 1
}
