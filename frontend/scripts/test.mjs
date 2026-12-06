// Runs Vitest. On Windows a terminal opened as "c:\dev\..." (lower-case drive,
// as VS Code does) makes Vitest load itself twice, and every test fails with
// "Cannot read properties of undefined (reading 'config')". Starting it from
// the upper-case path avoids that.
import { spawnSync } from 'node:child_process'

const cwd = process.platform === 'win32'
  ? process.cwd().replace(/^[a-z]:/, (d) => d.toUpperCase())
  : process.cwd()
const args = ['vitest', 'run', ...process.argv.slice(2)]
const r = spawnSync('npx', args, { cwd, stdio: 'inherit', shell: process.platform === 'win32' })
process.exit(r.status ?? 1)
