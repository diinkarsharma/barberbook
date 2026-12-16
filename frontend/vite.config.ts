import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // Only this machine can open the dev server (same rule as every other port in the project).
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    // The browser only talks to the dev server; it forwards API and WebSocket calls to Spring Boot.
    // Same origin for the browser means no CORS configuration is needed.
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080' },
      '/ws': { target: 'ws://127.0.0.1:8080', ws: true },
    },
  },
})
