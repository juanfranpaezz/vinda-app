FROM node:20-alpine AS build
WORKDIR /app
COPY package.json package-lock.json* ./
RUN npm ci
COPY . .
# Debe coincidir con import.meta.env.VITE_* en el código (api.js, websocket).
ARG VITE_API_BASE_URL=/api
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ARG VITE_WS_URL=
ENV VITE_WS_URL=$VITE_WS_URL
# ARG VITE_WIDGET_HMAC_SECRET removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08
# Analytics keys — empty default disables analytics silently (safe for dev/CI).
# CAT-11 D-01: migrated from hardcoded literals. CEO must rotate keys in PostHog + Clarity consoles.
ARG VITE_POSTHOG_KEY=
ENV VITE_POSTHOG_KEY=$VITE_POSTHOG_KEY
ARG VITE_CLARITY_PROJECT_ID=
ENV VITE_CLARITY_PROJECT_ID=$VITE_CLARITY_PROJECT_ID
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:80/ || exit 1
CMD ["nginx", "-g", "daemon off;"]
