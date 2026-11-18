# ORBIT Frontend

React + TypeScript + Vite operator UI for ORBIT (see `../AGENTS.md` and
`../docs/UI_UX_REQUIREMENTS.md`).

## Run

```bash
npm install
npm run dev      # http://localhost:5173
npm run build    # type-check (tsc -b) + production bundle
npm run lint     # oxlint
```

## Configuration

Copy `.env.example` to `.env` (optional — defaults already work):

| Variable | Default | Meaning |
|---|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` | Backend base URL (used only when mocks are off) |
| `VITE_USE_MOCK` | `true` | `true` = in-browser mock API, `false` = real backend |

Public config only — never put credentials in frontend env files.

## API strategy (contract separation)

- **Documented contract** — endpoints, DTOs and error codes come from
  `../docs/API_AND_TOOLS.md`. Source of truth: `src/services/api/`.
- **Implemented backend** — the backend currently exposes only
  `GET /api/v1/health`, so the UI runs on the **mock implementation**
  (`src/services/mock/`) which implements the same `OrbitApi` interface.
- Swap to HTTP by setting `VITE_USE_MOCK=false` (`src/services/api/index.ts`
  picks the implementation; components never know which one is active).

Mock auth (in-memory, resets on refresh): `operator` / `orbit`.

## Structure

```
src/
  config/env.ts        public env access (VITE_*)
  auth/                in-memory auth context (mock login)
  services/api/        OrbitApi interface + DTO types + HTTP impl + factory
  services/mock/       mock data + mock implementation of OrbitApi
  hooks/               useAsyncData (loading / success / error + reload)
  components/          AppShell, badges, states, workflow stepper, sections
  pages/               login, dashboard, services, incidents, incident details
```

No state-management library; components → API abstraction → mock/HTTP impl.
