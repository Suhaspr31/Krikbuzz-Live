import { execFileSync } from 'node:child_process'
import { readFile, rm } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const frontend = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const marker = path.join(frontend, 'test-results', '.e2e-container')

export default async function globalTeardown() {
  try {
    const name = (await readFile(marker, 'utf8')).trim()
    if (/^krikbuzz-e2e-[a-f0-9]{8}$/.test(name)) {
      execFileSync('docker', ['rm', '--force', name], { stdio: 'ignore', windowsHide: true })
    }
  } catch { /* Startup cleanup may already have removed the temporary container or marker. */ }
  finally { await rm(marker, { force: true }) }
  }
