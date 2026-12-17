# VINDA Frontend

Frontend del sistema de gestión de turnos VINDA.

## Stack

- **React 18** + **Vite** + **React Router 6**
- **axios**, **react-hook-form**, **yup**, **FullCalendar**, **SWR**
- **WebSocket** (SockJS + STOMP) para notificaciones en tiempo real

## Estructura

```
src/
├── pages/
│   ├── owner/          # Dashboard, sucursales, profesionales, servicios, etc.
│   ├── professional/   # Agenda, clientes, horarios, solicitudes
│   └── client/         # Perfil, turnos, agenda, familia, feed
├── components/
├── state/              # AuthContext, ClientContext, ProfessionalContext, etc.
├── services/           # API modules (httpClient con axios)
└── utils/              # api.js (auth, owner, client, professional)
```

## Estado global

Context API: **AuthContext**, **ClientContext**, **ProfessionalContext**, **NotificationContext**, **FamilyContext**. La sesión se persiste en `localStorage` (token JWT, refresh token, usuario).

## API

Integración REST con JWT: `utils/api.js` (fetch) y `services/httpClient.js` (axios con interceptores para token y refresh automático). Proxy a `localhost:8080/api` en desarrollo.

## Desarrollo

```bash
npm install
npm run dev
```

App en **http://localhost:3000** (vite.config.js).

## Rutas principales

- `/login`, `/register` — Auth unificado
- `/owner/register`, `/owner/company-setup` — Alta de empresa
- `/dashboard/clients`, `/dashboard/professionals`, `/dashboard/branches` — Owner
- `/professional/schedule`, `/professional/clients` — Profesional
- `/client/profile`, `/client/appointments`, `/client/agenda` — Cliente
- `/companies`, `/professionals`, `/search` — Públicas
- `/reservar/:companyId` — Landing de reserva (QR)
