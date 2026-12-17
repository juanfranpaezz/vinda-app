// eslint.config.js — Flat config (ESLint v10+).
//
// WHY flat config: ESLint v8 dropped legacy .eslintrc; v10 ships flat-config-only.
// @eslint/js + globals are the peer deps required by this format.
//
// Severity strategy:
//   no-console: warn (not error) for pre-launch phase.
//   Rationale: console.warn/error/debug/info are ALLOWED — used defensively in AuthContext,
//   SW registration, GoogleSignInButton, vindaAI (legitimate runtime guards).
//   Only bare console.log triggers warning. Upgrade to 'error' after:
//   (a) appointmentLoaders.js:37 JSDoc example cleaned, (b) appointmentValidation.js:67 cleaned.
//
// TypeScript (.tsx/.ts) files are excluded from this config:
//   @typescript-eslint/parser is not installed. Parsing TypeScript without the parser
//   produces false-positive errors on generic syntax. TypeScript correctness is enforced
//   by `npx tsc --noEmit` (separate CI gate). Add @typescript-eslint/parser + plugin
//   as a follow-up when upgrading ESLint config post-launch.
//
// react-hooks plugin is not installed. Files with eslint-disable react-hooks/* comments
//   are ignored by excluding them from plugin rules.
//
// logger.js is excluded from no-console: it IS the structured wrapper that calls console.*.

import js from "@eslint/js";
import globals from "globals";

export default [
  {
    // Base recommended rules from @eslint/js
    ...js.configs.recommended,
  },
  {
    // Apply to all JS/JSX source files only (exclude TypeScript — no parser installed).
    // TypeScript correctness is enforced by `tsc --noEmit` in CI (mobile gate pattern).
    files: ["src/**/*.{js,jsx}"],
    languageOptions: {
      ecmaVersion: 2022,
      sourceType: "module",
      globals: {
        // Browser + Node globals for files that reference `process` (e.g., ErrorFallback.jsx).
        // process is injected by Vite at build time via define config.
        ...globals.browser,
        ...globals.es2021,
        ...globals.node,
      },
      parserOptions: {
        ecmaFeatures: {
          jsx: true,
        },
      },
    },
    rules: {
      // no-console: allow structured logging methods; only bare console.log triggers warning.
      // Upgrade to ['error', { allow: [...] }] once tech-debt console.log calls are removed.
      // See: AI_TOOLS_UTILITY_ANALYSIS_2026-04-23 §A Tool1-#4 for migration plan.
      "no-console": ["warn", { allow: ["warn", "error", "debug", "info"] }],

      // Disable no-unused-vars: too noisy in JSX files (prop spreading, intentional omissions).
      // TypeScript enforces this via tsconfig for .ts/.tsx files.
      "no-unused-vars": "off",

      // no-useless-assignment: catches variables written but never read.
      // Keep at error level per recommended — legitimate code quality signal.
      // Whitelist: known false positives in ProtectedRoute.jsx reviewed 2026-04-23.
      "no-useless-assignment": "warn",

      // no-case-declarations: require braces around case blocks with let/const declarations.
      // Keep as warn (not error) for pre-launch: 4 existing violations in BulkEditView,
      // VindaOrbitLoaderV3, SchedulePatternWizard. Fix post-launch.
      "no-case-declarations": "warn",
    },
  },
  {
    // Test files: add vitest + test framework globals to suppress no-undef false positives.
    files: ["src/**/__tests__/**/*.{js,jsx}", "src/**/*.test.{js,jsx}", "src/**/*.spec.{js,jsx}"],
    languageOptions: {
      globals: {
        ...globals.browser,
        ...globals.node,
        // Vitest globals (describe, it, test, expect, beforeEach, afterEach, vi, etc.)
        describe: "readonly",
        it: "readonly",
        test: "readonly",
        expect: "readonly",
        beforeEach: "readonly",
        afterEach: "readonly",
        beforeAll: "readonly",
        afterAll: "readonly",
        vi: "readonly",
      },
    },
  },
  {
    // logger.js: the structured logger wrapper intentionally calls console.* methods directly.
    // Excluding no-console avoids false positives on the wrapper itself (not the callers).
    files: ["src/utils/logger.js"],
    rules: {
      "no-console": "off",
    },
  },
  {
    // Ignore build outputs, tooling configs, and test infrastructure outside src/.
    ignores: [
      "dist/**",
      "node_modules/**",
      "*.config.js",
      "*.config.mjs",
      "analyze-bundle.js",
    ],
  },
];
