import { defineConfig } from 'vitest/config'

// Unit tests for plain logic (session, API errors, timer, offline queue).
// Run them with `npm test` (see scripts/test.mjs for why).
export default defineConfig({
  test: { environment: 'node', include: ['src/**/*.test.js'] },
})
