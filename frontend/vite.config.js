import basicSsl from '@vitejs/plugin-basic-ssl'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

import pwa from './scripts/pwa-plugin.js'

// In dev, the browser only talks to Vite (port 5173). Vite forwards /api/*
// to Spring Boot, so the browser sees one origin and CORS never comes up.
// In production, Caddy does the same job (Step 8).
//
// The camera and GPS only work over HTTPS, so dev runs on HTTPS with a
// self-signed certificate (decision 45). `host: true` lets a phone on the
// same Wi-Fi open https://<laptop-ip>:5173 (accept the warning once).
export default defineConfig({
  plugins: [react(), basicSsl(), pwa()],
  server: {
    port: 5173,
    host: true,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
