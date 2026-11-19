# Book 7 — React, TypeScript and Vite

> **Purpose.** Standalone handbook for the operator console. React mechanics, TypeScript's role as the
> contract enforcer, Vite's build model, React Router, the mock/real API seam, and the exact component
> tree of each screen.

---

## 1. React in one page

React is a library for computing UI as a function of state.

```
state + props ──► render() ──► virtual tree ──► diff ──► minimal DOM updates
     ▲                                                        │
     └──────────────── event handlers / effects ◄──────────────┘
```

| Concept | Meaning | ORBIT example |
|---|---|---|
| **Component** | A function returning JSX | `function Badge({tone, children})` |
| **Props** | Read-only inputs from the parent | `<IncidentSummaryCard incident={incident} />` |
| **State** | Mutable per-component memory (`useState`) | `const [comment, setComment] = useState('')` |
| **Effect** | Side effect after render (`useEffect`) | `useAsyncData` fetching on mount |
| **Ref** | A value that persists without re-rendering | `loaderRef`, `runningRef` |
| **Context** | Value passed down without prop drilling | `AuthContext`, `ThemeContext` |
| **Key** | Identity hint for list reconciliation | `key={stage.key}`, `key={event.id}` |
| **Controlled input** | Value driven by state | the comment box, the login form |

### 1.1 The rule that makes React predictable

**Render must be pure.** Given the same props and state, it must return the same tree and must not
mutate anything outside itself. `useAsyncData` respects this by keeping the loader in a ref and
updating state only inside effects/promises.

### 1.2 Why `StrictMode` double-invokes

`main.tsx` wraps `<App/>` in `<StrictMode>`. In development, React runs effects twice to surface
missing cleanup. ORBIT's effects all return cleanup (`cancelled = true`,
`clearInterval`/`removeEventListener`), so double-invocation is harmless — which is itself evidence
that the effects were written correctly.

---

## 2. TypeScript as the contract enforcer

### 2.1 The chain

```
docs/API_AND_TOOLS.md
        │  (human-readable contract)
        ▼
frontend/src/services/api/types.ts        ← the executable contract
        │
        ├──► orbitApi.ts   (interface OrbitApi)
        ├──► httpApi.ts    (real implementation)
        └──► mockApi.ts    (in-browser implementation)
```

If the backend adds a field, `types.ts` must change, and then both implementations must satisfy the
compiler. That is the mechanism that keeps a three-runtime system honest.

### 2.2 Types worth quoting

```ts
export interface ApiErrorBody {
  error: { code: string; message: string; details?: Record<string, unknown> }
}

export class ApiCallError extends Error {
  readonly code: string
  readonly details?: Record<string, unknown>
}

export type IncidentState =
  | 'OPEN' | 'INVESTIGATING' | 'DIAGNOSED' | 'RECOMMENDED'
  | 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED'
  | 'EXECUTING' | 'EXECUTED' | 'VERIFYING'
  | 'RESOLVED' | 'FAILED' | 'INCONCLUSIVE'

export type VerificationStatus = 'SUCCESS' | 'FAILED' | 'INCONCLUSIVE'
export type VerificationMode = 'AUTO' | 'SIMULATE_FAILED' | 'SIMULATE_INCONCLUSIVE'
```

**Why the union matters:** `verificationLabel(status)` must handle all three values, and TypeScript's
exhaustiveness checking makes forgetting one a compile error. A `string` would not.

### 2.3 `strict: true` and friends

`tsconfig.app.json` enables `strict`, `noUnusedLocals`, `noUnusedParameters`,
`noFallthroughCasesInSwitch`, `erasableSyntaxOnly`, `verbatimModuleSyntax`.

| Flag | Effect on this codebase |
|---|---|
| `strict` | No implicit `any`; `undefined` must be handled (hence `?.` everywhere) |
| `noUnusedLocals/Parameters` | Dead code fails `tsc -b`, so `npm run build` is a real lint |
| `verbatimModuleSyntax` | Forces `import type { IncidentState }` for type-only imports — visible in every file |
| `noFallthroughCasesInSwitch` | Switch-based renderers cannot silently fall through |
| `moduleResolution: bundler` | Modern resolution matching Vite's behaviour |

**`import type` is not style here.** `verbatimModuleSyntax` emits imports exactly as written, so a
value import of a type-only symbol would produce a runtime import of something that does not exist.

---

## 3. Vite

### 3.1 Dev vs build

```
npm run dev    → esbuild transforms on demand, native ESM in the browser, HMR over WebSocket
npm run build  → tsc -b (type check) then vite build (Rollup bundle, hashed assets) → dist/
npm run preview→ serves dist/ locally
```

| Feature | ORBIT setting | Why |
|---|---|---|
| `server.host` | `'0.0.0.0'` | Health checks against `127.0.0.1` work inside containers |
| `server.port` | `5173` | Fixed port for scripts, docs, and the Compose mapping |
| Plugin | `@vitejs/plugin-react` | JSX transform + Fast Refresh |
| Env prefix | `VITE_` only | Everything else is invisible to the client, which prevents accidental secret exposure |

### 3.2 The environment variable model

```ts
// src/config/env.ts
const DEFAULT_API_BASE_URL = 'http://localhost:8080/api/v1'

export const env = {
  apiBaseUrl: normalizeApiBaseUrl(import.meta.env.VITE_API_BASE_URL),
  useMock: readBoolean(import.meta.env.VITE_USE_MOCK, true),
} as const
```

| Fact | Consequence |
|---|---|
| Values are **inlined at build time** | Changing `.env` requires a restart (dev) or rebuild (container) |
| Only `VITE_*` is exposed | A stray `DB_PASSWORD` in `.env` cannot leak into the bundle |
| `VITE_USE_MOCK` defaults to **true** | `npm run dev` works with no backend |
| Trailing slashes are stripped | `` `${base}/incidents` `` never produces `//incidents` |
| Anything other than `"true"` is false | `0`, `yes`, `` all mean mock-off, which is unambiguous |

`env.d.ts` declares `ImportMetaEnv` so `import.meta.env.VITE_*` is typed rather than `any`.

---

## 4. Routing

```tsx
<ThemeProvider>
  <BrowserRouter>
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route element={<RequireAuth />}>
          <Route element={<AppShell />}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/services" element={<ServicesPage />} />
            <Route path="/services/:serviceId" element={<ServiceDetailsPage />} />
            <Route path="/incidents" element={<IncidentsPage />} />
            <Route path="/incidents/:incidentId" element={<IncidentDetailsPage />} />
            <Route path="/evaluation" element={<EvaluationPage />} />
          </Route>
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </AuthProvider>
  </BrowserRouter>
</ThemeProvider>
```

| Pattern | Meaning |
|---|---|
| Pathless `<Route element={<RequireAuth/>}>` | A layout route: it renders `<Outlet/>` only if authenticated |
| `AppShell` as a layout route | Header/nav/footer persist across navigation |
| `:incidentId` | Route param, read with `useParams()` |
| `*` at the end | Anything unmatched hits `NotFoundPage`, so typos are visible |

`RequireAuth` remembers where you were:

```tsx
<Navigate to="/login" replace state={{ from: location }} />
```

and `LoginPage` sends you back:

```tsx
const from = (location.state as { from?: { pathname: string } } | null)?.from?.pathname ?? '/dashboard'
```

**The router file is the UI spec.** `App.tsx` cites `UI_UX_REQUIREMENTS.md §3`, and its 44 lines can
be diffed against the document line by line. That is a deliberate design choice, not brevity for its
own sake.

**Deployment requirement:** `BrowserRouter` needs server-side SPA fallback. The Nginx config provides
`try_files $uri $uri/ /index.html`.

---

## 5. The API seam

```ts
// services/api/index.ts
export const api: OrbitApi = env.useMock ? mockApi : httpApi
```

```
                ┌──────────────────┐
                │  components/pages│
                └────────┬─────────┘
                         │ import { api }
                ┌────────▼─────────┐
                │ services/api/index│
                └────┬─────────┬───┘
        useMock=true │         │ useMock=false
                ┌────▼────┐  ┌─▼────────┐
                │ mockApi │  │ httpApi  │──► fetch(apiBaseUrl + path)
                └─────────┘  └──────────┘
```

**No component imports `fetch`.** That is the invariant. It means:

- the UI cannot bypass the contract,
- swapping to the real backend is one env var,
- the mock is a first-class citizen that must stay in sync.

### 5.1 `httpApi.request`

```ts
const response = await fetch(`${env.apiBaseUrl}${path}`, {
  method,
  headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
  credentials: 'include',                        // send the ORBIT_TOKEN cookie
  body: body === undefined ? undefined : JSON.stringify(body),
})

if (!response.ok) {
  let code = `HTTP_${response.status}`
  let message = response.statusText || 'Request failed'
  let details
  try {
    const parsed = await response.json()
    if (parsed.error) { code = parsed.error.code ?? code; message = parsed.error.message ?? message; details = parsed.error.details }
  } catch { /* non-JSON body */ }
  throw new ApiCallError(code, message, details)
}
return (await response.json()) as T
```

| Line | Reason |
|---|---|
| `credentials: 'include'` | The JWT is an HttpOnly cookie; without this it is never sent |
| Error envelope parsing | The UI shows `POLICY_BLOCKED`, not `HTTP 403` |
| Fallback to `HTTP_<status>` | A proxy error page must not crash the error path |
| `as T` at the end | The single unchecked assertion in the layer; the types are a promise the server keeps |

### 5.2 `mockApi`

686 lines implementing the same interface in-memory:

- Credentials `operator` / `orbit` (`MOCK_CREDENTIALS`).
- `ALLOWED_ACTIONS = ['RESTART', 'ROLLBACK', 'SCALE']`.
- Full state machine: create → evidence → diagnose → recommend → policy → approve → execute → verify.
- Persistence in `sessionStorage` (`orbit_demo_store_v1`, `orbit_demo_user_v1`).
- `resetDemoState()` restores the seeded `INC-001..INC-004`.
- `setMockActionPolicy(actionId, result, reason)` to demo a policy block.
- `inferFailureType(description)` keyword mapping mirroring the AI fallback.

**Why it is valuable:** it encodes the workflow rules a second time, independently of Java. When the
two disagree, the tests disagree. `mockApi.guards.test.ts` exists precisely to pin the
"cannot execute without approval" rule.

---

## 6. Data loading: `useAsyncData`

```ts
export function useAsyncData<T>(loader: () => Promise<T>, key: string): AsyncResource<T> {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<Error | null>(null)
  const [loading, setLoading] = useState(true)
  const [version, setVersion] = useState(0)
  const loaderRef = useRef(loader)
  useEffect(() => { loaderRef.current = loader })
  // key change → reset visible state
  // effect on [key, version] → call loader, guard with `cancelled`
  // orbit:demo-reset listener → bump version
  const reload = useCallback(() => { setLoading(true); setError(null); setVersion(v => v + 1) }, [])
  return { data, error, loading, reload }
}
```

| Property | Why it matters |
|---|---|
| Explicit `data / error / loading` | The UI renders three real states, never a blank screen |
| `loader` in a ref | Callers can pass an inline arrow without causing an infinite loop |
| `cancelled` flag | A late response after unmount cannot set state |
| `version` bump for `reload` | The single mechanism used after every mutation |
| `orbit:demo-reset` listener | "Reset Demo" in the shell refreshes every mounted screen |

**The incident screen's pattern:** every action calls `api.*`, then `reload()`. There is no optimistic
update anywhere — the operator sees the server's truth, which is the right choice for an approval UI.

### 6.1 `useLiveTelemetry`

```ts
setInterval(() => void run(), intervalMs)   // default 3000 ms
// run() skips if: cancelled, already running, or document.hidden
```

Three safeguards: `runningRef` prevents overlap, `document.hidden` stops polling a background tab, and
the `try/finally` swallows transient errors so polling cannot break the console.

---

## 7. Component architecture

```
App
└── AppShell                     header, nav, theme toggle, reset, footer
    ├── DashboardPage            stats, services, approvals, recent incidents, modals
    ├── ServicesPage → ServiceDetailsPage (deployment, health, FaultInjector)
    ├── IncidentsPage → IncidentDetailsPage
    │     ├── WorkflowStepper
    │     ├── IncidentSummaryCard
    │     ├── EvidenceSection
    │     ├── DiagnosisSection
    │     ├── AiWireInspector
    │     ├── RecommendationSection
    │     ├── PolicyApprovalSection
    │     ├── ExecutionSection
    │     ├── VerificationSection
    │     └── AuditSection
    └── EvaluationPage           A/B/C table + scenario breakdown
```

| Layer | Files | Rule |
|---|---|---|
| Primitives | `Badge`, `Button`, `Card`, `EmptyState`, `ErrorState`, `LoadingState`, `NoticeBar`, `UtilizationBar`, `LiveTelemetryPill`, `Timeline`, `WorkflowStepper`, `WorkflowLegend` | Presentational; no API calls |
| Feature sections | `components/incident/*`, `components/service/*`, `components/auth/*` | Receive data + callbacks via props; no fetching |
| Pages | `pages/*` | Own data loading (`useAsyncData`) and mutation wiring |
| Shell | `AppShell` | Navigation, session, theme, demo reset |

**The props-down / callbacks-up rule is strictly observed.** `PolicyApprovalSection` receives
`onApprove` and `onReject`; it never calls the API. That is why `PolicyApprovalSection.test.tsx` can
assert the UI contract with a stub callback.

### 7.1 The design decision that matters most

`PolicyApprovalSection` renders the policy result **above** the approval buttons, and its doc comment
states the intent:

> *"The block must never imply the recommendation is authorized — execution stays blocked until a
> human decides."*

That is a UI requirement derived from the architecture, not a styling preference. If the UI showed a
green "AI recommends" badge with a pre-checked approve button, the safety property would be
socially defeated even though the code still enforced it.

---

## 8. Presentation utilities

### 8.1 `utils/status.ts`

```ts
const TONE_BY_STATE: Record<string, Tone> = {
  HEALTHY: 'ok', AVAILABLE: 'ok', APPROVED: 'ok', EXECUTED: 'ok', VERIFIED: 'ok',
  SUCCESS: 'ok', PASSED: 'ok', RESOLVED: 'ok', COMPLETED: 'ok', STABLE: 'ok', OK: 'ok',
  NORMAL: 'ok', RUNNING: 'ok',
  DEGRADED: 'warn', PENDING: 'warn', PENDING_APPROVAL: 'warn', INCONCLUSIVE: 'warn',
  WARNING: 'warn', PROPOSED: 'warn', WARN: 'warn',
  UNHEALTHY: 'danger', FAILED: 'danger', REJECTED: 'danger', BLOCKED: 'danger',
  CRITICAL: 'danger', ERROR: 'danger',
  INVESTIGATING: 'info', DIAGNOSED: 'info', RECOMMENDED: 'info',
  EXECUTING: 'info', VERIFYING: 'info',
}

export function statusTone(value?: string | null): Tone {
  if (!value) return 'neutral'
  return TONE_BY_STATE[value.toUpperCase()] ?? 'neutral'
}
```

Unknown states are `neutral`, never guessed. `INCONCLUSIVE` is `warn`, not `danger` — because it means
"we do not know", which is genuinely different from "it failed". That single mapping encodes the
three-valued verification philosophy in the UI.

### 8.2 `utils/workflow.ts`

```ts
export const TERMINAL_STATES: IncidentState[] = ['RESOLVED','SUCCESS','FAILED','INCONCLUSIVE','REJECTED']
export function isTerminal(state) { return TERMINAL_STATES.includes(state) }
export function workflowStages(incident): Stage[]   // evidence → diagnosis → recommendation
                                                    // → policy → approval → execution → verification
```

`workflowStages` derives each stage's tone from the incident aggregate:

```
evidence      done if incident.evidence !== null
diagnosis     done if incident.diagnosis present
recommendation done if incident.action present
policy        blocked if action.policy.result === 'BLOCKED'
approval      rejected if approval.status === 'REJECTED'
execution     failed if action.state === 'FAILED'/'REJECTED'
verification  tone from verification.status
```

The stepper is therefore a **pure function of server data**, with no local workflow state to fall out
of sync.

### 8.3 `utils/format.ts`

`formatDateTime` ("7 Oct 2026, 09:15"), `formatTime` ("09:15"), `formatDay` ("7 Oct"),
`formatPercent` (0.91 → "91%"). All use `Intl.DateTimeFormat('en-GB')`, all return the input (or `''`)
on an invalid date rather than "Invalid Date".

Vitest pins `TZ: 'UTC'` so these assertions are machine-independent — a small detail that shows the
tests were debugged on more than one laptop.

---

## 9. Styling

- **One stylesheet: `src/index.css` (1,596 lines).** CSS custom properties define the design tokens;
  `[data-theme="dark"]` / `[data-theme="light"]` swap them.
- **No CSS-in-JS, no Tailwind.** Class names are semantic (`.stepper`, `.timeline-item`,
  `.notice-danger`), so the DOM is readable in DevTools and in tests.
- **Theme:** `ThemeProvider` sets `data-theme` on the document and persists the choice; `useTheme`
  exposes `{theme, toggleTheme}`.
- **A11y:** `aria-current` on the current step, `aria-label` on nav and toggles, `role="alert"` for
  danger notices and `role="status"` otherwise, `aria-hidden` on decorative glyphs.

**Why not Tailwind:** the UI has to map 1:1 onto `UI_UX_REQUIREMENTS.md` sections. Named classes make
that mapping greppable (`stepper` → §9/§10). Utility soup would make the audit harder.

---

## 10. Testing

| File | What it pins |
|---|---|
| `utils/format.test.ts` | Date/number formatting, invalid input |
| `utils/status.test.ts` | Tone mapping, unknown → neutral |
| `utils/workflow.test.ts` | Stage derivation, terminal states |
| `services/api/httpApi.test.ts` | Success, error envelope, non-JSON error |
| `mockApi.guards.test.ts` | Cannot execute without approval; unknown action rejected |
| `mockApi.policy.test.ts` | Policy transitions and block reasons |
| `mockApi.session.test.ts` | Login/logout/rotation |
| `mockApi.storage.test.ts` | Persistence and reset |
| `mockApi.workflow.test.ts` | Full loop per incident |
| `mockApi.evaluation.test.ts` | Results shape and run behaviour |
| `AppShell.test.tsx` | Shell renders nav, user chip, logout |
| `AuditSection.test.tsx` | Timeline rendering |
| `NewIncidentModal.test.tsx` | Form → API call |
| `PolicyApprovalSection.test.tsx` | Comment required, approve/reject callbacks, policy shown |
| `EvaluationPage.test.tsx` | Metrics table and deltas |

```ts
// vitest.config.ts
test: {
  environment: 'node',
  include: ['src/**/*.test.{ts,tsx}'],
  env: { TZ: 'UTC' },
}
```

`environment: 'node'` is the default; component tests opt into jsdom via a per-file directive or the
Testing Library setup. `TZ: 'UTC'` is the determinism guard.

**Run commands:**

```powershell
cd frontend
npm test            # vitest run (CI mode)
npx vitest          # watch mode
npx vitest run src/services/mock/mockApi.policy.test.ts
npm run lint        # oxlint
npm run build       # tsc -b && vite build
```

---

## 11. Error catalogue (frontend-specific)

| Symptom | Cause | Diagnosis | Fix |
|---|---|---|---|
| Blank page, console 404s | wrong `base` / assets missing | Network tab | check `vite build` output and Nginx root |
| `401` on every call | cookie not sent | Application → Cookies | `credentials: 'include'`; same-origin or correct CORS |
| CORS preflight failure in dev | backend origin mismatch | console shows blocked origin | align `CorsConfig` with `:5173` |
| Reload on a deep route 404s | no SPA fallback | — | `try_files $uri $uri/ /index.html` |
| UI shows mock data in a container | `VITE_USE_MOCK` baked `true` | view page source / build args | rebuild with `--build-arg VITE_USE_MOCK=false` |
| `Invalid Date` anywhere | non-ISO timestamp | — | formatters already fall back to the raw string |
| Stepper stuck on one stage | aggregate missing a field | check the API response in DevTools | server-side gap, not UI |
| Endless loading | promise never settles / error swallowed | Network tab | `useAsyncData` surfaces `error`; check it is rendered |
| `Cannot find module` after pulling | stale `node_modules` | — | `npm ci` |
| `tsc -b` fails but dev works | type error dev does not check | `npm run build` | fix the type; dev is not a type checker |
| Test fails only locally | timezone/locale | — | `TZ: 'UTC'` is already set; check the assertion |

---

## 12. Twelve questions with answers

1. **Why is `env.useMock` default `true`?** So the UI is demonstrable with no backend, and the mock is
   forced to stay contract-correct.
2. **Why can no component call `fetch`?** The API seam is the enforcement point for the documented
   contract; bypassing it would let the UI drift silently.
3. **Why `credentials: 'include'`?** The session is an HttpOnly cookie the JS cannot read.
4. **Why `useAsyncData` instead of a data library?** The app has one aggregate per screen and an
   explicit reload-after-mutation rule; a cache layer would add staleness bugs.
5. **Why no optimistic updates?** An approval UI must show the server's decision, not the user's hope.
6. **Why `GET /`-style polling at 3 s?** Live telemetry without websockets, with overlap and
   background-tab guards.
7. **What does `WorkflowStepper` derive from?** Server data only — `workflowStages(incident)`.
8. **Why is `INCONCLUSIVE` amber, not red?** It means "not established", not "failed".
9. **Why `import type`?** `verbatimModuleSyntax` emits what you write, so a value import of a type
   would break at runtime.
10. **Why one CSS file?** Semantic classes map directly onto UI-spec sections and stay greppable.
11. **Why `TZ: 'UTC'` in Vitest?** Date assertions must not depend on the machine's timezone.
12. **What is the biggest frontend limitation?** Auth state lives in `sessionStorage` and is not the
    authority — the cookie is. A reload in a real deployment relies on the cookie plus `/auth/me`,
    not on the stored user object.
