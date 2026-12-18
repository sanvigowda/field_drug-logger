// Vite plugin: after a build, writes dist/sw.js with the list of built files.
// The version is a hash of their contents, so any change makes phones fetch
// the new app.

import { createHash } from 'node:crypto'
import { readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join, relative, sep } from 'node:path'

export default function pwa() {
  let outDir
  let template
  return {
    name: 'fdl-pwa',
    apply: 'build',
    configResolved(config) {
      outDir = join(config.root, config.build.outDir)
      template = join(config.root, 'pwa', 'sw.js')
    },
    closeBundle() {
      const files = readdirSync(outDir, { recursive: true, withFileTypes: true })
        .filter((f) => f.isFile() && f.name !== 'sw.js')
        .map((f) => join(f.parentPath, f.name))
        .sort()
      const source = readFileSync(template, 'utf8')
      const hash = createHash('sha256').update(source)
      for (const f of files) hash.update(relative(outDir, f)).update(readFileSync(f))
      const urls = files
        .map((f) => `/${relative(outDir, f).split(sep).join('/')}`)
        .map((u) => (u === '/index.html' ? '/' : u))
      writeFileSync(join(outDir, 'sw.js'), source
        .replace('__VERSION__', hash.digest('hex').slice(0, 16))
        .replace('__FILES__', () => JSON.stringify(urls)))
    },
  }
}
