import process from 'node:process'
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

const backend = { target: 'http://127.0.0.1:' + (process.env.EVENTHUB_API_PORT || '8080'), changeOrigin: true }

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': backend,
      '/uploads': backend,
    }
  }
})
