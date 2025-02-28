import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

const apiBaseUrl = process.env.VITE_API_BASE_URL || process.env.VITE_API_URL || ''
const coreProxy = process.env.VITE_DEV_CORE_URL || 'http://localhost:8081'
const paymentProxy = process.env.VITE_DEV_PAYMENT_URL || 'http://localhost:8082'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],
  define: {
    'process.env.API_BASE_URL': JSON.stringify(apiBaseUrl),
  },
  server: {
    host: '0.0.0.0',
    port: 8080,
    strictPort: false,
    // Direct `npm run dev` access stays usable: same-origin API paths are
    // forwarded to the local services, while the production image proxies them
    // with Nginx instead.
    proxy: {
      '/api': {
        target: coreProxy,
        changeOrigin: true,
      },
      '/payment-api': {
        target: paymentProxy,
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/payment-api/, '/api'),
      },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
    minify: 'terser',
  },
})
