# Book 5 — Spring Boot and Security

> **Purpose.** A standalone handbook for the control plane: how Spring Boot works, how a request
> travels through ORBIT, how persistence is wired, and — most importantly — exactly which guards sit
> between an AI recommendation and a cluster mutation.

---

## 1. Spring Boot in one page

Spring Boot is three things layered on Spring Framework:

1. **An IoC container.** You declare beans; Spring constructs them and injects their dependencies.
2. **Auto-configuration.** Starters on the classpath trigger `@ConditionalOnClass`/`@ConditionalOnMissingBean`
   configuration, so `spring-boot-starter-web` gives you an embedded Tomcat + Jackson + MVC with no XML.
3. **An embedded runtime.** `java -jar app.jar` starts a server. No WAR, no external container.

```
@SpringBootApplication
   ├── @Configuration          (this class can define beans)
   ├── @EnableAutoConfiguration (run the conditional autoconfigs)
   └── @ComponentScan          (scan this package and below)
```

`OrbitBackendApplication` sits at `com.orbit.backend`, which is why every subpackage
(`auth`, `config`, `controller`, `dto`, `model`, `repository`, `service`) is scanned automatically.
That single placement decision is why there is no `@ComponentScan` anywhere in the repo.

---

## 2. Dependency injection as ORBIT uses it

```java
@RestController
@RequestMapping("/api/v1/actions")
public class ActionController {
    private final ActionRepository actionRepository;
    private final ClusterRuntime clusterRuntime;
    private final PolicyEngine policyEngine;
    private final ObjectMapper objectMapper;

    public ActionController(ActionRepository actionRepository, IncidentRepository incidentRepository, ServiceRepository serviceRepository, AuditLogRepository auditLogRepository, ClusterRuntime clusterRuntime, PolicyEngine policyEngine, ObjectMapper objectMapper) { /* field assignments */ }
}
```

| Choice | Why it matters |
|---|---|
| **Constructor injection** | Dependencies are `final` and cannot be null; the class is testable without Spring |
| **Interface injection** (`ClusterRuntime`) | The controller cannot tell whether it is talking to the simulator or `kubectl` |
| **No field injection** | No reflection surprises, no hidden cycles |

**The substitution seam.** `ClusterRuntime` is an interface with two implementations selected by
configuration:

```
                ┌───────────────────────┐
                │  ClusterRuntime (I)   │
                └───────┬───────────────┘
        ┌───────────────┴────────────────┐
        ▼                                ▼
ClusterRuntimeService          KubernetesClusterAdapter
(in-memory simulation)         (kubectl + Prometheus)
        ▲                                ▲
        └──────── @Conditional / profile ┘
```

This is the cleanest thing in the backend: the safety logic in `ActionController` is identical in
both modes, so the demonstration and the real-cluster run exercise the **same** guard code.

---

## 3. Request lifecycle in ORBIT

```
TCP → Tomcat
  → DispatcherServlet
    → HandlerMapping            (picks the @RequestMapping method)
      → HandlerInterceptor.preHandle      ← AuthInterceptor (ORBIT's gate)
        → HandlerAdapter
          → @RequestBody deserialization  (Jackson → DTO)
            → controller method
              → repository / service      (JPA, ClusterRuntime, PolicyEngine)
            ← return value
          → @ResponseBody serialization   (Jackson → JSON)
        ← postHandle / afterCompletion
      ← exception? → @RestControllerAdvice (GlobalExceptionHandler)
```

### 3.1 `AuthInterceptor` — the gate

```java
public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;

    String path = request.getRequestURI();
    if (path.startsWith("/api/v1/auth/login")
        || path.startsWith("/api/v1/health")
        || path.startsWith("/error")) return true;

    String token = jwtService.extractToken(request);
    if (token == null) throw new ApiException("UNAUTHORIZED", "Authentication required. Please log in.", 401);

    Claims claims = jwtService.parseToken(token);
    UserEntity user = userRepository.findById(UUID.fromString(claims.getSubject()))
        .orElseThrow(() -> new ApiException("USER_NOT_FOUND", "User not found.", 401));

    if (!user.isActive()) throw new ApiException("USER_INACTIVE", "Account is deactivated.", 403);

    if (user.isMustChangeCredentials()) {
        boolean rotationAllowed = path.equals("/api/v1/auth/me")
            || path.equals("/api/v1/auth/change-credentials")
            || path.equals("/api/v1/auth/logout");
        if (!rotationAllowed) throw new ApiException("CREDENTIALS_ROTATION_REQUIRED", "Default credentials must be rotated before accessing operational endpoints.", 403);
    }

    request.setAttribute(CURRENT_USER_ATTR, user);   // "orbit_current_user"
    return true;
}
```

Five things to notice:

1. **Three public paths only.** Everything else requires a valid token.
2. **The user is re-read from the database on every request.** A deactivated account loses access
   immediately, even with a valid token. That is a real (if cheap) revocation mechanism.
3. **A `mustChangeCredentials` account is confined to three endpoints.** The default seeded operator
   cannot browse incidents before rotating credentials.
4. **`request.setAttribute(CURRENT_USER_ATTR, user)`** is the handoff to controllers — that is how
   `ApprovalController` knows *who* approved.
5. **Comment/code mismatch (worth knowing):** the comment says "for class demo convenience…", but the
   code throws 401 unconditionally. The code is the correct behaviour; the comment is stale.

**Interceptor vs filter.** A `Filter` sits before Spring MVC and sees every request including static
resources; an `Interceptor` runs inside MVC with access to the chosen handler. ORBIT uses an
interceptor because it wants `HandlerInterceptor` semantics (and because it is visible in
`WebConfig`), not because it is stronger.

### 3.2 `WebConfig`

```java
registry.addInterceptor(authInterceptor).addPathPatterns("/api/v1/**");
```

The pattern is what makes `/api/v1` the only guarded surface. A new controller outside that prefix
would be unauthenticated — a good answer to "what would you review first?"

### 3.3 `CorsConfig`

- Defines the allowed origin(s) for the Vite dev server and enables credentials.
- Also declares the `PasswordEncoder` bean:

```java
@Bean
public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
```

**Why CORS at all if Nginx proxies?** In dev the browser is on `:5173` and the API is on `:8080` —
different origins. In the containerised stack the UI is served from the same origin and `/api/` is
proxied, so CORS is not exercised. Both paths are covered.

**CSRF note:** because the session is a cookie, CSRF is *theoretically* a concern. ORBIT mitigates it
with `SameSite=Lax` on the cookie and JSON-only endpoints (`Content-Type: application/json` forces a
preflight for cross-site writes). It does **not** implement a CSRF token. State that honestly; then
say what you would add for production.

---

## 4. Annotations you will be asked to explain

| Annotation | Meaning in ORBIT |
|---|---|
| `@SpringBootApplication` | Entry point + autoconfig + component scan |
| `@RestController` | `@Controller` + `@ResponseBody`: return values are serialized to JSON |
| `@RequestMapping` | Class-level path prefix (`/api/v1/actions`) |
| `@GetMapping` / `@PostMapping` | Method + path |
| `@PathVariable` | `{actionId}` → method argument |
| `@RequestBody` | JSON body → DTO (`required = false` allows an empty body) |
| `@Service` | A stateless business bean (`PolicyEngine`, `AuthService`, …) |
| `@Component` | Generic bean (`AuthInterceptor`) |
| `@Repository` | Spring Data proxy marker; also enables persistence-exception translation |
| `@Entity` / `@Table` / `@Column` / `@Id` | JPA mapping |
| `@RestControllerAdvice` | Global exception handling |
| `@ExceptionHandler` | Method-level exception mapping |

**Absent on purpose:** `@Valid`, `@NotNull`, `@Transactional`, `@PreAuthorize`, `@Async`. Each absence
is a design statement — see §11.

---

## 5. The exception contract

```java
public class ApiException extends RuntimeException {
    private final String code;
    private final HttpStatus status;
}
```

`GlobalExceptionHandler` (`@RestControllerAdvice`) maps:

| Thrown | Status | Body |
|---|---|---|
| `ApiException` | its own status | `{"error":{"code":"<CODE>","message":"<MESSAGE>","details":{}}}` |
| anything else | 500 | `{"error":{"code":"INTERNAL_SERVER_ERROR","message":"<exception text>"}}` |

Codes actually used across the codebase include `UNAUTHORIZED`, `INVALID_TOKEN`, `USER_NOT_FOUND`,
`USER_INACTIVE`, `CREDENTIALS_ROTATION_REQUIRED`, `ROLE_NOT_AUTHORIZED`, `ACTION_NOT_ALLOWED`,
`APPROVAL_REQUIRED`, `ACTION_NOT_EXECUTED`, `ACTION_NOT_FOUND`, `NOT_FOUND`, `INVALID_REQUEST`,
`EVALUATION_TIMEOUT`, `EVALUATION_FAILED`, `EVALUATION_INTERRUPTED`, `EVALUATION_ERROR`.

**Why a custom envelope and not Spring's default?** `docs/API_AND_TOOLS.md §3.4` defines a stable
error shape, and the frontend's `ApiCallError` parses exactly that shape. If Spring's whitelabel error
leaked through, the UI would show "HTTP 500" instead of a meaningful code.

**Honest finding:** the generic handler returns `e.getMessage()`. That can leak internal detail
(stack-adjacent strings, SQL fragments). The fix is one line — return a fixed message and log the
exception — and it is a good answer to "name a security improvement you would make".

---

## 6. Persistence with Spring Data JPA

### 6.1 The mapping

```
UserEntity ─┐
ProjectEntity ──< ServiceEntity ──< DeploymentEntity
                    │
                    └──< IncidentEntity ──< DiagnosisEntity
                              │
                              └──< ActionEntity ──< ApprovalEntity
                                       │
                                       └──< AuditLogEntity
```

In practice the entities carry **UUID foreign keys as plain columns**, not JPA relationships. There
are no `@ManyToOne`/`@OneToMany` associations. That is a deliberate simplification:

| Consequence | Effect |
|---|---|
| No lazy-loading surprises | Controllers assemble aggregates explicitly |
| No N+1 queries from bidirectional graphs | Each lookup is an explicit repository call |
| No cascade semantics | Deleting a parent does not silently delete children |
| Manual join work | `IncidentController` must fetch diagnosis/action/approval/verification itself |

### 6.2 Repositories

Nine interfaces, zero custom SQL:

```java
public interface IncidentRepository extends JpaRepository<IncidentEntity, UUID> {
    List<IncidentEntity> findByProjectIdOrderByCreatedAtDesc(UUID projectId);
    Optional<IncidentEntity> findByIncidentNumber(String incidentNumber);
}
```

Derived query names are parsed at startup. A typo (`findByProjectIdOrderByCreateAtDesc`) fails the
**context load**, which is why `OrbitBackendApplicationTests` is a meaningful test.

### 6.3 Schema ownership

| Profile | `ddl-auto` | Flyway | Who owns the schema |
|---|---|---|---|
| default | `update` | `false` | Hibernate (adds columns/tables it needs) |
| `postgres` | `validate` | `true` | Flyway migrations `V1` → `V2` → `V3` |

**The two viva traps here.** (a) `application-postgres.yml` used to set
`server.servlet.context-path: /api/v1` while every controller is already mapped under `/api/v1`, which
would have produced `/api/v1/api/v1/incidents`. It now carries a comment where the property was,
explaining why it must not return — but you should still be able to explain the failure. (b) Compose does
**not** set `SPRING_PROFILES_ACTIVE=postgres`, so the Compose stack runs PostgreSQL with Hibernate
`update` and Flyway disabled. See Book 8 §6.

### 6.4 Transactions

There is **no `@Transactional`** anywhere. Each repository call is its own transaction. For the
approve flow that means several independent commits:

```
approvalRepository.save(app)        ─ commit 1
actionRepository.save(action)       ─ commit 2
incidentRepository.save(inc)        ─ commit 3
auditLogRepository.save(audit)      ─ commit 4
```

**Consequence:** a crash between commits leaves a partial aggregate (e.g. approval `APPROVED` but
action still `PENDING_APPROVAL`). For a single-operator prototype this is acceptable; for production
the whole method should be `@Transactional`. Naming this unprompted is a strong answer.

---

## 7. The security model in five layers

```
L1  Password storage        BCrypt (spring-security-crypto), cost default 10
L2  Session                 HS256 JWT in an HttpOnly, SameSite=Lax cookie "ORBIT_TOKEN"
L3  Request gate            AuthInterceptor on /api/v1/**  (3 public paths)
L4  Role gate               OPERATOR/ADMIN for approve, reject, benchmark run
L5  Domain gate             PolicyEngine + approval state + execution guard
```

### 7.1 L1 — Passwords

- `BCryptPasswordEncoder` from `spring-security-crypto`.
- Seeded operator: username `operator`, password `orbit`, hashed at startup by `DataInitializer`.
- `mustChangeCredentials = true` on the seed forces rotation before operational access.
- BCrypt is salted per hash and intentionally slow — the right choice for passwords (unlike SHA-256).

### 7.2 L2 — The token

`JwtService`:

```java
if (secret == null || secret.isBlank()) throw new IllegalStateException("JWT secret is not configured. Set orbit.jwt.secret (min 32 chars) in environment.");
if (secret.length() < 32) throw new IllegalStateException("JWT secret is too short: " + secret.length() + " chars. Minimum 32 characters required for HS256 security.");
this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
```

Claims: `sub` = user UUID, `username`, `role`, `mustChangeCredentials`, `iat`, `exp`.

**Why HS256 rather than RS256:** one service issues and verifies, so a shared secret is sufficient and
much simpler. RS256 becomes worthwhile when a second service must verify without being able to mint.

**Why the payload is minimal:** a JWT is signed, not encrypted. Putting evidence, roles history, or
anything sensitive in it would expose that data to the browser. ORBIT stores only an identifier plus
display fields, and re-reads the user from the database for authority.

**`extractToken` accepts a Bearer header first, then the cookie.** That is what makes
`scripts/load_test.py` (which sends `Authorization: Bearer`) work against the same endpoints as the
browser (which sends the cookie).

### 7.3 L3 — The gate

Covered in §3.1. The important property is **fail closed**: no token ⇒ 401, unparseable token ⇒ 401,
unknown user ⇒ 401, inactive user ⇒ 403.

### 7.4 L4 — The role gate

```java
private void requireDecisionRole(UserEntity user) {
    String role = user.getRole() != null ? user.getRole().trim().toUpperCase() : "";
    if (!role.equals("OPERATOR") && !role.equals("ADMIN") && !role.equals("ADMINISTRATOR"))
        throw new ApiException("ROLE_NOT_AUTHORIZED", "Only OPERATOR or ADMIN roles may approve or reject actions.", 403);
}
```

Applied to `approve`, `reject`, and `POST /evaluation/run`. **A `VIEWER` can read everything and
mutate nothing.** This is the "reasoning is not authorization" rule expressed as code: the model's
role in the system is irrelevant; the *human's* role decides.

### 7.5 L5 — The domain gate

See §8 and §9.

---

## 8. `PolicyEngine` — the deterministic heart

```java
@Service
public class PolicyEngine {

    public PolicyResult evaluatePolicy(String actionType, Map<String, Object> parameters) {
        String normalizedType = actionType.toUpperCase()
                .replace("_SERVICE", "").replace("_DEPLOYMENT", "");

        if ("SCALE".equals(normalizedType)) {
            int replicas = 3;                       // default when unspecified
            // read parameters["replicas"]; default 3; accept Number or numeric String
            if (replicas > 5) return BLOCKED("exceeds maximum allowable threshold (5)");
            if (replicas < 1) return BLOCKED("invalid (minimum 1)");
            return PASSED("allow-listed (scale_service) with bounded parameter");
        }

        if ("ROLLBACK".equals(normalizedType)) {
            int targetRevision = 1;
            // read parameters["targetRevision"]; default 1; accept Number or numeric String
            if (targetRevision < 1) return BLOCKED("must be >= 1");
            // TODO: check targetRevision <= latest revision (needs deployment data)
            return PASSED("within safe history bounds");
        }

        if ("RESTART".equals(normalizedType))
            return PASSED("allow-listed bounded operational recovery action");

        return BLOCKED("'" + actionType + "' is not present in the allow-listed tools");
    }
}
```

### 8.1 Why it is designed this way

| Property | Consequence |
|---|---|
| **Pure** (no I/O, no clock, no randomness) | Exhaustively unit-testable; identical result for identical input |
| **Allow-list, not deny-list** | Unknown action types are blocked *by default*; you cannot forget to add one |
| **Normalisation strips suffixes** | `restart_service`, `RESTART`, `rollback_deployment` all map correctly |
| **Bounds are constants** | 1 and 5 are visible and reviewable, not configuration that can drift |
| **Every pass still sets `approvalRequired = true`** | Policy passing never means "do it" |

### 8.2 The honest limits

1. **ROLLBACK upper bound is a `TODO`.** `targetRevision` could name a revision newer than the current
   one. The comment states the intended behaviour but the check needs repository access the engine
   deliberately does not have. The mitigation is the human approver — which is precisely why approval
   is mandatory rather than conditional.
2. **`PolicyEngine` is invoked at recommendation time, not at execution time.** `executeAction` reads
   the stored `policyStatus` and never re-evaluates.
3. **`POST /actions/{id}/simulate-policy` can rewrite `policyStatus`** using a caller-supplied
   `actionType` and `parameters`. It exists so the UI can demonstrate a blocked action. It is a
   demonstration affordance with no role check beyond authentication. Say this before the examiner
   finds it.

### 8.3 What a fix looks like

```
1. Move evaluation into executeAction: recompute from persisted parameters.
2. Inject DeploymentRepository into PolicyEngine (or pass the deployment in) and check
   targetRevision <= latestRevision.
3. Gate simulate-policy behind ADMIN, or remove it from the production profile.
4. Wrap approve/execute/verify in @Transactional.
```

Being able to state that list is worth more than pretending the gaps do not exist.

---

## 9. `ActionController` — the execution chokepoint

### 9.1 Execute

| Order | Check | Failure |
|---:|---|---|
| 1 | action exists (`findAction` by short id or UUID) | 404 `ACTION_NOT_FOUND` |
| 2 | `policyStatus != BLOCKED` | 403 `ACTION_NOT_ALLOWED` |
| 3 | `action.status == APPROVED` | 403 `APPROVAL_REQUIRED` |
| 4 | dispatch on `actionType`: `SCALE` → `executeScale`, `RESTART` → `executeRestart`, else → `executeRollback` | — |
| 5 | set action `EXECUTED`, `executedAt`; incident `EXECUTED` | — |
| 6 | append `ACTION_EXECUTED` audit event | — |

**Note the ordering:** policy is checked before approval, and approval is checked before any side
effect. The dispatch is a whitelist of three branches with `else` defaulting to rollback — which is
the weakest line in the class: an unexpected action type silently becomes a rollback. The allow-list
in `PolicyEngine` prevents that type from ever reaching `execute`, but the defence is indirect.

**Note what is *not* re-checked:** parameters are parsed and passed straight through. A stored
`replicas: 50` would be executed if `policyStatus` were `PASSED`. The policy engine ran at
recommendation time with the same parameters, so this is consistent — but not re-verified.

### 9.2 Verify

| Order | Check | Failure |
|---:|---|---|
| 1 | action exists | 404 |
| 2 | `action.status == EXECUTED` | **409 `ACTION_NOT_EXECUTED`** |
| 3 | `mode ∈ {AUTO, SIMULATE_FAILED, SIMULATE_INCONCLUSIVE}` | passed to `ClusterRuntime.verifyAction` |
| 4 | map result | see below |

| Result | Action | Incident | Service row | Audit |
|---|---|---|---|---|
| `SUCCESS` | `VERIFIED` | `RESOLVED` + `outcome=RESOLVED` + `resolvedAt` | `HEALTHY` | `VERIFICATION_COMPLETED` |
| `INCONCLUSIVE` | `INCONCLUSIVE` | `INCONCLUSIVE` + `outcome` | `DEGRADED` | `VERIFICATION_COMPLETED` |
| anything else | `FAILED` | `FAILED` + `outcome` | `UNHEALTHY` | `VERIFICATION_COMPLETED` |

**The 409 is the safety property people forget.** Without it, calling `/verify` on an unexecuted
action would let an operator mark an incident `RESOLVED` with no mutation ever having happened. That
is a fabricated recovery, and the code explicitly cites `SEC-05/SEC-10` in its comment.

### 9.3 `simulate-policy`

```java
PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy(type, params);
a.setPolicyStatus(result.getResult());
a.setPolicyReason(result.getReason());
actionRepository.save(a);
```

Used by the UI to demonstrate a policy block (e.g. `scale` with `replicas: 99` → `BLOCKED`). It is
honest about being a simulation, and it is also the clearest example of why re-evaluation at execute
time would be better.

---

## 10. Controller map, and what each one owns

| Controller | Owns | Crosses into |
|---|---|---|
| `AuthController` | login, me, logout, change-credentials | `AuthService`, `JwtService` |
| `ProjectController` | project list/detail | `ProjectRepository` |
| `ServiceController` | service list/detail/register/inject-fault | `ServiceRepository`, `ClusterRuntime` |
| `IncidentController` | create, evidence, diagnosis, recommendation, audit | `ClusterRuntime`, `AiClientService`, 5 repositories |
| `ApprovalController` | pending, approve, reject | `ApprovalRepository`, `ActionRepository`, audit |
| `ActionController` | get, execute, verify, simulate-policy | `PolicyEngine`, `ClusterRuntime`, audit |
| `EvaluationController` | results, run | filesystem, `ProcessBuilder` |
| `HealthController` | liveness | nothing |

**The rule that keeps this clean:** controllers orchestrate and persist; services compute and act.
`PolicyEngine` never touches a repository; `ClusterRuntime` never touches an incident.

---

## 11. Testing strategy

| Test class | What it proves |
|---|---|
| `OrbitBackendApplicationTests` | The context starts: every derived-query name, every bean wiring |
| `AuthControllerTest` | Login success/failure, rotation gate, `/me`, logout cookie clearing |
| `PolicyEngineTest` (×2) | Allow-list, scale bounds, rollback precondition |
| `ClusterRuntimeServiceTest` | Fault injection, action transitions, three verification outcomes |
| `KubernetesClusterAdapterTest` | Argv construction, JSON parsing, fail-closed paths (uses a `StubAdapter`) |
| `ActionControllerTest` | The three guards plus verify modes |
| `IncidentControllerTest` | Create → evidence → diagnosis → recommendation |
| `EvaluationControllerTest` | File read vs embedded fallback, role gate |
| `HealthControllerTest` | `/health` shape |
| `AiClientServiceTest` | Diagnosis fails closed (`AI_SERVICE_UNAVAILABLE`, 503) when the AI service is unreachable |

Test profile (`src/test/resources/application.yml`): H2 in-memory, `ddl-auto: create-drop`, Flyway
off. **Hermetic by design** — `mvn test` needs no database, no cluster, no model.

**What is not covered, and you should say so:** there is no test for `executeAction`'s parameter
pass-through, none for the approval-id fallback, and `PolicyEngineTest` is duplicated in two packages.

---

## 12. Security findings to volunteer

| # | Finding | Severity | One-line fix |
|---|---|---|---|
| 1 | `GlobalExceptionHandler` echoes `e.getMessage()` on 500 | medium | Return a fixed message; log the detail |
| 2 | `executeAction` does not re-evaluate policy | medium | Recompute from persisted parameters |
| 3 | `simulate-policy` has no role gate | medium | ADMIN-only, or remove in prod |
| 4 | `findApproval` falls back to the last approval | medium | 404 on miss |
| 5 | No `@Transactional` on multi-write flows | medium | Annotate approve/execute/verify |
| 6 | No CSRF token (cookie session) | low (SameSite=Lax + JSON) | Add a double-submit token |
| 7 | No refresh/revocation list | low (24 h expiry, active flag) | Add `jti` + denylist |
| 8 | JWT secret for the `postgres` profile is committed | medium | Inject via env only |
| 9 | Default `application.yml` ships a working JWT secret | low (dev only) | Require env in non-dev profiles |
| 10 | CORS + `allowCredentials` needs a precise origin list | verify | Never allow `*` with credentials |
| 11 | `roles` are free-text strings, not an enum | low | Enum or DB check constraint |
| 12 | No rate limiting on `/auth/login` | low | Add a counter or bucket |

Volunteering three of these is far stronger than being caught by one.

---

## 13. Twelve questions with answers

1. **Why an interceptor and not a filter?** It runs inside MVC with the chosen handler, and it is
   visible in `WebConfig` where a reviewer can find it.
2. **Why re-read the user on every request?** So deactivation and forced rotation take effect
   immediately, without a revocation list.
3. **Why HS256?** One issuer, one verifier; a shared secret is sufficient and simpler than a keypair.
4. **Why BCrypt and not SHA-256?** Passwords need a deliberately slow, salted KDF.
5. **Why is `mustChangeCredentials` in the token *and* the entity?** The token lets the UI route to
   the rotation modal; the entity is the authority the interceptor enforces.
6. **What exactly does policy gate?** That the proposed action and its parameters are within the
   allow-listed, bounded set — nothing about whether it is a *good* idea.
7. **What does approval gate?** That an authorised human accepted that specific action.
8. **What does execution gate?** That policy did not block it and the action is approved.
9. **What does verification gate?** That the action actually ran (409 otherwise) and that fresh
   telemetry supports recovery.
10. **Where is the AI's authority?** Nowhere. It has no credential, no repository, and no code path.
11. **Why no `@Transactional`?** Pragmatic prototype choice; each repository call commits
    independently, which is acceptable for one operator and wrong for concurrency.
12. **What is the first thing you would fix?** Re-evaluate policy inside `executeAction`, because it
    closes the distance between "policy was true" and "policy is true now".
