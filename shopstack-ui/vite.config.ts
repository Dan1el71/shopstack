import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],
  define: {
    'process.env.API_BASE_URL': JSON.stringify(process.env.VITE_API_BASE_URL),
  },
  server: {
    host: '0.0.0.0',
    port: 8080,
    strictPort: false,
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
    minify: 'terser',
  },
})
