import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// In dev, the browser only talks to Vite (port 5173). Vite forwards /api/*
// to Spring Boot, so the browser sees one origin and CORS never comes up.
// In production, Caddy does the same job (Step 8).
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
