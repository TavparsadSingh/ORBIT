# ORBIT Phase 1 — EGM-Lite Execution Checklist

**Date:** 2026-11-27  
**Branch:** `agent/deepseek-phase1`  
**Starting commit:** `c28ab96a24b33269db9e32138c9f7d2b9da634c6`  
**Plan:** `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md` §Phase 1

> EGM-Lite execution was used. A fresh-context EGM specification review of the profile-route amendment found two material gaps; both are accepted for resolution: explicitly trust-bound operator-managed kubeconfig exec arguments/environment and specify exact health/login/credential-rotation route assertions. The post-implementation Goldfish diff review and EGM drift report remain required.

## 1. Behavior required

1. **Explicit target model.** A `ClusterTarget` is project-scoped and stores only a stable ID,
   display name, kubectl context name, opaque credential reference, allowed namespace list,
   and enabled flag. The kubeconfig path never comes from the API or database.
2. **Credential resolution.** `ORBIT_KUBECONFIG_DIR` is canonicalized once; only a validated
   `credentialRef` (`[a-z0-9][a-z0-9-]{0,31}`) maps to `<dir>/<ref>.yaml`. Traversal, symlinks,
   non-regular, outside-directory, missing, unreadable, or writable files fail closed.
3. **Auth plugins.** Kubeconfig exec-auth is parsed in memory with a 1 MiB cap. Every
   `exec.command` must canonicalize to an executable exactly listed in
   `ORBIT_AUTH_PLUGIN_ALLOWLIST_JSON` (strict JSON array, empty by default). Kubeconfigs are
   operator-provisioned privileged configuration mounted read-only; API users cannot upload
   or edit them. An allowed plugin receives its configured kubeconfig arguments/environment,
   so an operator must review those inputs with the plugin executable as trusted configuration.
   Raw kubeconfig, plugin arguments, tokens, and environment values are never logged or persisted.
4. **Context validation.** `contextName` is validated exactly against
   `kubectl config get-contexts -o name --kubeconfig <file>` before target creation/enablement.
5. **Explicit invocation.** Every workload kubectl call carries explicit `--kubeconfig`,
   `--context`, and `--namespace`; ambient current context is never used.
6. **Registration contract.** `POST /projects/{projectId}/services` accepts `name`, `targetId`,
   `namespace`, `workloadName`, `workloadKind:"Deployment"`, and `selector` (plain matchLabels,
   1–32 pairs). Target/namespace/selector/workload are validated, the Deployment is read live,
   and its `spec.selector.matchLabels` must equal the provided selector exactly. Nothing is
   persisted on failure.
7. **Target API.** `POST/GET/PUT /api/v1/projects/{projectId}/cluster-targets` returns only
   nonsecret fields. Target context/credential/namespaces are revalidated before enablement.
8. **Project membership authorization.** VIEWER/OPERATOR/PROJECT_ADMIN memberships are persisted.
   Active members can read; OPERATOR/PROJECT_ADMIN can register services, diagnose/recommend,
   decide approvals, and execute/verify. Target and membership management require PROJECT_ADMIN
   or global ADMIN. Global ADMIN/ADMINISTRATOR bypass membership. Cross-project access is denied
   before data or Kubernetes access.
9. **Empty-project behavior.** No service/incident fallback to another project; empty arrays are
   returned. Incident summaries never substitute another project's service or demo defaults.
10. **Fingerprint v2.** Approval fingerprint includes target ID and selector. v1 approvals cannot
    execute. Execution reloads approval/action/service, revalidates live workload identity,
    regenerates the canonical fingerprint, and requires exact byte equality. Policy is recomputed
    immediately before the runtime call. Any mismatch blocks with zero runtime calls.
11. **Startup rehydration.** `DataInitializer` reloads durable targets/services; only enabled,
    resolvable, validated targets register runtime workloads. Disabled/invalid targets yield
    UNKNOWN and block mutation. No image/replica values are invented.
12. **V5 migration.** Creates `cluster_targets`, membership table, and service target/selector
    columns; backfills exactly one deterministic disabled legacy target per project with services,
    safe selectors, all services UNKNOWN, nonempty valid namespace JSON, and no guessed memberships.
    Null/orphan project data aborts atomically.
13. **RBAC.** Namespaced Deployment/Pod/Event/log reads and Deployment patch/update only. No
    exec, secrets, delete, namespace discovery, pod creation, or arbitrary patch.
14. **Frontend.** Registration modal selects a target and sends workload identity/selector;
    target list is displayed; no credentials/paths reach the browser. API types and HTTP client
    cover target endpoints.

## 2. Safety invariants that must remain true

- Frontend never accesses Kubernetes/PostgreSQL directly.
- AI has no execution authority and receives no credentials or kubeconfig paths.
- Only `restart_service`, `rollback_deployment`, `scale_service` can mutate.
- Every mutation is validation → risk → policy → approval → controlled tool → fresh verification.
- All new authorization and configuration checks fail closed.
- No `docs/` file is modified.

## 3. Exact file allowlist (Phase 1 + approved baseline repair)

**Backend production:** ClusterTargetEntity, ServiceEntity, ApprovalEntity; ClusterTargetRepository,
ServiceRepository; ClusterTargetController, ServiceController, ApprovalController, ProjectController,
IncidentController, ActionController; KubernetesClusterAdapter, ClusterRuntime, ClusterRuntimeService,
DataInitializer, ActionTransitionService; ClusterTargetProperties, KubeconfigResolver,
ProjectAuthorizationService, ClusterTargetService; ProjectMembershipEntity,
ProjectMembershipRepository; V5 migration; `application-k8s.yml`; ServiceHealthSnapshot (restore);
ProjectServiceDto.

**Backend tests:** ClusterTargetRepositoryTest, ServiceControllerTest, ApprovalControllerTest,
IncidentControllerTest, ActionControllerTest, ProjectControllerTest, ClusterTargetControllerTest,
ProjectAuthorizationServiceTest, KubeconfigResolverTest, KubernetesClusterAdapterTest,
ClusterRuntimeServiceTest, ActionTransitionServiceIntegrationTest, AuthControllerTest (only if
required by the new seed).

**Config:** `infrastructure/k8s/rbac.yaml`, `docker-compose.yml`, `.env.example`.
- **Live profile correction discovered after execution verification:** `backend/src/main/resources/application-postgres.yml` (remove duplicated servlet context prefix) and `backend/src/test/java/com/orbit/backend/PostgresProfileRouteTest.java` (create; with `postgres,k8s` profiles assert `GET /api/v1/health` returns 200/UP, `POST /api/v1/auth/login` returns 200, and cookie-authenticated `POST /api/v1/auth/change-credentials` returns 200).

**Frontend:** `types.ts`, `orbitApi.ts`, `httpApi.ts`, `httpApi.test.ts`,
`RegisterServiceModal.tsx`, `RegisterServiceModal.test.tsx`, `DashboardPage.tsx`,
`DashboardPage.test.tsx`, `services/mock/mockApi.ts`, `services/mock/data.ts` (only if needed).

**Snapshots/reports:** `STATUS.md`, `ORBIT_VERIFICATION_2026-11-26.md`,
`ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`, this checklist, the Goldfish report, and the drift report.
No file under `docs/`.

## 4. Tests required

- **KubeconfigResolverTest:** valid resolution; traversal, symlink, non-regular, outside-dir,
  missing, unreadable, writable failures; context mismatch/missing; exec plugin absent from
  allowlist; allowed plugin; oversize kubeconfig.
  Verify an unallowlisted exec configuration is rejected before the context-validation
  subprocess hook is reached; kubeconfig-supplied plugin args/environment are trusted admin
  input and must remain absent from logs, persistence, and API responses.
- **ClusterTargetControllerTest / ClusterTargetServiceTest (inside controller test):** valid
  create/list/update, invalid namespace/context/credential, non-admin denial, no path leakage.
- **ClusterTargetRepositoryTest:** project scoping and uniqueness.
- **Kubeconfig/selector tests:** invalid namespace/key/value/expression, selector mismatch,
  missing/ambiguous Deployment, nothing persisted.
- **ServiceControllerTest:** valid registration after validation; target/namespace/selector
  failures cause 400/403 and zero persistence; empty project returns empty list; cross-project
  read/write denial; UNKNOWN for disabled target.
- **ProjectAuthorizationServiceTest / ProjectControllerTest:** create project + creator admin,
  list scoping, member grant/revoke role rules, last PROJECT_ADMIN protection, 403 code.
- **Incident/Action/Approval controller tests:** cross-project read/write denial and zero
  runtime calls; pending approvals filtered; fingerprint v2 and stale v1 rejection.
- **KubernetesClusterAdapterTest:** explicit kubeconfig/context/namespace in every invocation;
  namespace/context mismatch rejected before kubectl; disabled/invalid target UNKNOWN; live
  selector identity checked; no credential/path logging.
- **ClusterRuntimeServiceTest:** target-aware registration and UNKNOWN for disabled/unregistered.
- **Frontend:** target-aware registration payload, target fetch, no target => no submit,
  HTTP paths, dashboard target rendering.
- **Commands:** `mvn test`; `mvn -Dtest=PostgresProfileRouteTest test`; `npm test`; `npm run lint`; `npm run build`; `docker compose config`;
  V5 empty-DB and V4-upgrade migration checks against PostgreSQL; focused tests recorded with
  exact timestamps/results.

## 5. Acceptance mapping

| Plan acceptance item | Evidence |
|---|---|
| Two isolated contexts / disjoint namespaces denied before kubectl | KubeconfigResolverTest + adapter unit test |
| Credential refs cannot escape mount; symlink/non-file/writable/unreadable/missing fail | KubeconfigResolverTest |
| Missing context rejected before persistence/runtime | ClusterTargetControllerTest + resolver test |
| V5 empty + V4 upgrade; deterministic disabled legacy target | PostgreSQL migration run + repository test |
| Non-default workload/selector registers after live validation | ServiceControllerTest with live seam |
| Missing/ambiguous/invalid selector/namespace/target -> 400/403, no persistence | ServiceControllerTest |
| Reload after restart; disabled/missing targets UNKNOWN and no mutation | DataInitializer + ClusterRuntime tests |
| Empty authorized project returns empty arrays and zero K8s calls | Service/Incident controller tests |
| Cross-project denial | ProjectAuthorizationServiceTest + controller tests |
| `mvn test`, frontend tests/build, compose config, Kind integration | Command log |
| `postgres,k8s` public/auth routes use one `/api/v1` prefix | PostgresProfileRouteTest + isolated live profile smoke |
| Exec-auth trust boundary and validation order | KubeconfigResolverTest with an unallowlisted command and context-process sentinel |

## 6. Risks and fail-closed decisions

- **Baseline defect:** starting commit omits `ServiceHealthSnapshot.java`; restored from the
  approved Phase 0 checkpoint. V3 column conversion is folded into V5 so both fresh and V4
  databases have a contiguous Flyway chain. Documented; no docs edit.
- **Windows read-only checks:** POSIX permission checks are best-effort; the DOS read-only
  attribute and `Files.isWritable` are authoritative on Windows.
- **Simulator profile:** simulator is not a live verifier. It never claims Kubernetes evidence
  and is not used to satisfy live-target acceptance.
- **Cloud:** contract-tested only; live cloud remains unverified.
- **No test substitutes a live cluster for a unit assertion.**

## 7. Implementation sequence

1. Restore baseline file; add V5 conversion + schema/backfill.
2. Target model, properties, resolver, target service/controller.
3. Membership model/repository/service; project controller.
4. Service/target registration and runtime registration contract.
5. Authorization and fingerprint v2 in incident/action/approval controllers.
6. Adapter explicit invocation + live identity checks; rehydration.
7. Frontend contract + modal/dashboard.
8. Tests, full checks, Goldfish, drift, status/log updates, staged diff audit, commit.
9. Close the route-prefix defect found in actual `postgres,k8s` verification: remove the redundant servlet context path and add a profile regression test, then repeat backend/frontend/config and live target checks.
