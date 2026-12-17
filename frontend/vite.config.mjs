import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import viteCompression from 'vite-plugin-compression'
import tailwindcss from '@tailwindcss/vite'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [
    tailwindcss(),
    react({
      // React Compiler — automatic memoization at build time (React 18.2+)
      // Additive only: skips components it cannot optimize safely.
      // Removes need for manual useMemo/useCallback in ~70% of components.
      babel: {
        plugins: [
          ['babel-plugin-react-compiler', { target: '18' }],
        ],
      },
    }),
    // Brotli pre-compression (best compression ratio, ~15-25% better than gzip)
    viteCompression({
      algorithm: 'brotliCompress',
      ext: '.br',
      threshold: 10240, // only compress files > 10 KB
    }),
    // Gzip pre-compression (fallback for servers without Brotli support)
    viteCompression({
      algorithm: 'gzip',
      ext: '.gz',
      threshold: 10240,
    }),
  ],
  define: {
    // Polyfill para SockJS
    'global': 'window',
  },
  optimizeDeps: {
    include: ['date-fns-tz'],
    esbuildOptions: {
      target: 'es2020',
    },
  },
  server: {
    port: 3000,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    // Optimización de chunks para mejor code splitting
    rollupOptions: {
      output: {
        manualChunks(id) {
          // React core — always loaded
          if (id.includes('node_modules/react/') ||
              id.includes('node_modules/react-dom/') ||
              id.includes('node_modules/react-router-dom/') ||
              id.includes('node_modules/react-router/')) {
            return 'react-vendor'
          }
          // FullCalendar — loaded only on calendar pages
          if (id.includes('node_modules/@fullcalendar/')) {
            return 'fullcalendar-vendor'
          }
          // Recharts — loaded only on stats pages (AppointmentsChart)
          if (id.includes('node_modules/recharts/') ||
              id.includes('node_modules/victory-vendor/') ||
              id.includes('node_modules/d3-')) {
            return 'recharts-vendor'
          }
          // Sentry — analytics/monitoring, not critical path
          if (id.includes('node_modules/@sentry/')) {
            return 'sentry-vendor'
          }
          // PostHog — analytics, not critical path
          if (id.includes('node_modules/posthog-js/')) {
            return 'posthog-vendor'
          }
          // React Hook Form + Yup — form pages only
          if (id.includes('node_modules/react-hook-form/') ||
              id.includes('node_modules/@hookform/') ||
              id.includes('node_modules/yup/')) {
            return 'form-vendor'
          }
          // WebSocket — STOMP/SockJS
          if (id.includes('node_modules/sockjs-client/') ||
              id.includes('node_modules/@stomp/')) {
            return 'websocket-vendor'
          }
        },
      },
    },
    // Aumentar límite de warning de chunk size (500kb)
    chunkSizeWarningLimit: 500,
    // Minificación optimizada
    minify: 'terser',
    terserOptions: {
      compress: {
        drop_console: true, // Eliminar console.log en producción
        drop_debugger: true,
      },
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: './src/test/setup.js',
    css: true,
  },
})
