import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import viteCompression from 'vite-plugin-compression'
import tailwindcss from '@tailwindcss/vite'
import path from 'path'
import { fileURLToPath } from 'url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))

// R6-B 2026-05-30: Sentry sourcemap upload (optional, opt-in via env vars).
// When SENTRY_AUTH_TOKEN + SENTRY_ORG + SENTRY_PROJECT are all present at build time,
// the Sentry vite plugin uploads sourcemaps to Sentry so production stack traces show
// original (un-minified) source. Without these, the build skips sourcemap upload —
// Sentry still works but stack traces stay minified.
//
// Why opt-in: requires `npm install @sentry/vite-plugin` (not yet installed because the
// Sentry project + auth token must exist first). To enable end-to-end:
//   1. Create Sentry project (https://sentry.io > New Project > React)
//   2. Generate auth token in https://sentry.io/settings/account/api/auth-tokens/
//      (scopes: project:releases + org:read)
//   3. cd frontend && npm install --save-dev @sentry/vite-plugin
//   4. Uncomment the import + plugin block below
//   5. Set SENTRY_AUTH_TOKEN + SENTRY_ORG + SENTRY_PROJECT in CI build env (NOT committed)
// Doc: https://docs.sentry.io/platforms/javascript/guides/react/sourcemaps/uploading/vite/
//
// import { sentryVitePlugin } from '@sentry/vite-plugin'
const sentrySourcemapsEnabled =
  process.env.SENTRY_AUTH_TOKEN && process.env.SENTRY_ORG && process.env.SENTRY_PROJECT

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
    // R6-B 2026-05-30: sourcemap upload. Conditionally added when CEO enables Sentry full
    // setup (see notes above the imports). Currently a no-op placeholder — uncomment block
    // below + npm install once the project + token exist.
    // ...(sentrySourcemapsEnabled
    //   ? [
    //       sentryVitePlugin({
    //         org: process.env.SENTRY_ORG,
    //         project: process.env.SENTRY_PROJECT,
    //         authToken: process.env.SENTRY_AUTH_TOKEN,
    //         // Only upload on actual builds (not dev server runs).
    //         disable: process.env.NODE_ENV !== 'production',
    //         sourcemaps: {
    //           // Match the build output dir; defaults work but explicit is safer.
    //           assets: './dist/**',
    //           // Don't delete sourcemaps from dist — Caddy serves them (private) for
    //           // breadcrumb debug. Set to true if you want to delete after upload.
    //           filesToDeleteAfterUpload: [],
    //         },
    //       }),
    //     ]
    //   : []),
  ],
  resolve: {
    alias: {
      // @/ alias for shadcn/ui components and lib utilities
      '@': path.resolve(__dirname, './src'),
    },
  },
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
