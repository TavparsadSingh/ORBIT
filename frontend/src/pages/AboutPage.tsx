import { type ReactNode, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import {
  Activity,
  ArrowRight,
  BarChart3,
  Bot,
  CheckCircle2,
  Cpu,
  Database,
  FileCheck2,
  GitBranch,
  Layers,
  Lock,
  RefreshCw,
  Server,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { ArchitectureHubVisual } from '../components/varko/ArchitectureHubVisual'
import { DiscoverButton, ShimmerButton } from '../components/ui/AnimatedButtons'
import { MovingBorderButton } from '../components/ui/MovingBorderButton'
import { SpotlightCard } from '../components/ui/SpotlightCard'
import { BarChartVisual } from '../components/varko/BarChartVisual'
import { DonutChartVisual } from '../components/varko/DonutChartVisual'
import { LineChartVisual } from '../components/varko/LineChartVisual'
import { MetricGaugeVisual } from '../components/varko/MetricGaugeVisual'
import { OrbitalRingVisual } from '../components/varko/OrbitalRingVisual'
import { ToolAllowListVisual } from '../components/varko/ToolAllowListVisual'
import { BENCHMARK_METADATA, SYSTEM_BENCHMARKS } from '../data/studyBenchmark'
import { useInView } from '../hooks/useInView'
import { useTheme } from '../theme/useTheme'

function ScrollReveal({
  children,
  delay = 0,
  className,
}: {
  children: ReactNode
  delay?: number
  className?: string
}) {
  const { ref, inView } = useInView<HTMLDivElement>()
  return (
    <motion.div
      ref={ref}
      className={className}
      initial={{ opacity: 0, y: 20 }}
      animate={inView ? { opacity: 1, y: 0 } : { opacity: 0, y: 20 }}
      transition={{ duration: 0.45, delay, ease: [0.22, 1, 0.36, 1] }}
    >
      {children}
    </motion.div>
  )
}

const TECH_STACK = [
  { label: 'Java 21 · Spring Boot 3.5.16', icon: Server },
  { label: 'React 19 · TypeScript', icon: Layers },
  { label: 'FastAPI · LangGraph · Ollama', icon: Bot },
  { label: 'Kubernetes (Kind)', icon: Cpu },
  { label: 'Prometheus + Grafana', icon: Activity },
  { label: 'PostgreSQL 17 · Flyway', icon: Database },
]

const FIVE_LAYERS = [
  {
    num: '01',
    name: 'Intent',
    owner: 'React UI + /ai/v1/intent',
    invariant: 'Natural-language queries are read-only and never trigger mutations.',
    snippet: 'POST /api/v1/incidents { serviceId, failureType, source: "MANUAL" }',
  },
  {
    num: '02',
    name: 'Evidence',
    owner: 'KubernetesClusterAdapter',
    invariant: 'Control plane collects pods, events, logs & metrics before AI runs.',
    snippet: 'EvidenceBundle { pods: 3, exitCode: 137, restarts: 6, cpuPct: 92 }',
  },
  {
    num: '03',
    name: 'Reasoning',
    owner: 'Python AI (LangGraph)',
    invariant: 'AI holds zero K8s or DB credentials; every claim cites evidence IDs.',
    snippet: 'Diagnosis { rootCause: "OOMKilled", confidence: 0.94, tool: "scale_service" }',
  },
  {
    num: '04',
    name: 'Control',
    owner: 'PolicyEngine + Human Gate',
    invariant: 'Deterministic allow-list (3 tools) + mandatory operator approval.',
    snippet: 'PolicyCheck: PASS | Risk: MEDIUM | Approval: OPERATOR_APPROVED',
  },
  {
    num: '05',
    name: 'Verification',
    owner: 'Fresh Cluster Probe',
    invariant: 'Post-action reads return SUCCESS, FAILED, or INCONCLUSIVE — never assumed.',
    snippet: 'VerificationVerdict { status: "SUCCESS", readyPods: "3/3", mttr: "28.08s" }',
  },
]

const SOLUTIONS_GRID = [
  {
    title: 'CrashLoopBackOff Recovery',
    desc: 'Detects climbing restart counts and failing liveness probes, proposing bounded restart or deployment rollback.',
    icon: RefreshCw,
    featured: false,
  },
  {
    title: 'OOMKilled Bounded Scaling',
    desc: 'Correlates exit code 137 and memory limit saturation to recommend safe replica scaling within 1–5 bounds.',
    icon: BarChart3,
    featured: false,
  },
  {
    title: 'ImagePullBackOff Rollback',
    desc: 'Identifies unpullable container tags with zero ready pods and proposes deterministic rollback to the previous revision.',
    icon: GitBranch,
    featured: false,
  },
  {
    title: 'SEC-07 Least-Privilege RBAC',
    desc: 'Controller service account can read pods/events/logs and patch deployments in orbit-demo — zero exec, secrets, or deletes.',
    icon: ShieldCheck,
    featured: true,
  },
  {
    title: 'Prompt-Injection Defense',
    desc: 'Sanitizes untrusted pod logs and rejects out-of-bounds or non-allow-listed tool proposals at the PolicyEngine boundary.',
    icon: ShieldAlert,
    featured: false,
  },
  {
    title: 'Three-Valued Verification',
    desc: 'Every mutation is followed by fresh cluster reads returning SUCCESS, FAILED, or INCONCLUSIVE — never assumed healthy.',
    icon: FileCheck2,
    featured: false,
  },
]

export default function AboutPage() {
  const { user } = useAuth()
  const { theme, toggleTheme } = useTheme()
  const [activeLayerNum, setActiveLayerNum] = useState(FIVE_LAYERS[0].num)
  const selectedLayer = FIVE_LAYERS.find((l) => l.num === activeLayerNum) ?? FIVE_LAYERS[0]

  return (
    <div className="about-shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-dot" aria-hidden="true" />
          <span className="brand-name">ORBIT</span>
          <span className="brand-sub">Agentic DevOps</span>
        </div>

        <nav className="mainnav" aria-label="Study navigation">
          <a href="#overview" className="navlink">Overview</a>
          <a href="#architecture" className="navlink">Architecture</a>
          <a href="#benchmark" className="navlink">Benchmark</a>
          <a href="#safety" className="navlink">Safety</a>
        </nav>

        <div className="topbar-right">
          <button
            type="button"
            className="theme-toggle"
            onClick={toggleTheme}
            aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
          >
            <span aria-hidden="true">{theme === 'dark' ? '☀' : '☾'}</span>
            <span className="theme-toggle-label">{theme === 'dark' ? 'Light' : 'Dark'}</span>
          </button>
          {user ? (
            <Link to="/dashboard" className="btn btn-primary" style={{ textDecoration: 'none' }}>
              Return to Console
            </Link>
          ) : (
            <Link to="/login" className="btn btn-primary" style={{ textDecoration: 'none' }}>
              Sign In
            </Link>
          )}
        </div>
      </header>

      <main className="about-container">
        {/* HERO */}
        <motion.section
          id="overview"
          className="varko-hero varko-section"
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.35, ease: 'easeOut' }}
        >
          <div className="varko-aura" aria-hidden="true" />
          <div className="varko-stars" aria-hidden="true" />

          <div className="varko-pill">
            <span className="varko-pill-tag">ORBIT</span>
            <span>Controlled Agentic DevOps Study</span>
          </div>

          <h1 className="varko-h1">
            AI Diagnoses Kubernetes Failures
            <span className="varko-h1-gradient">Without Being Trusted to Touch It</span>
          </h1>

          <p className="varko-lead">
            A language model can participate in infrastructure recovery without being trusted to perform it —
            because <strong>Evidence</strong>, <strong>Authorization</strong>, <strong>Execution</strong>, and{' '}
            <strong>Verification</strong> are four separate, fail-closed mechanisms.
          </p>

          <div className="varko-cta-bar">
            <MovingBorderButton to={user ? '/dashboard' : '/login'}>
              <span>{user ? 'Open Operator Console' : 'Sign In to Console'}</span>
              <ArrowRight size={15} aria-hidden="true" />
            </MovingBorderButton>
            <DiscoverButton href="#benchmark">
              Explore 150-Trial Study
            </DiscoverButton>
          </div>

          <div className="varko-dashboard-frame">
            <div className="varko-hero-bento" aria-label="ORBIT study headline metrics">
              <div className="varko-kpi-card">
                <span className="varko-kpi-label">RCA Accuracy</span>
                <span className="varko-kpi-val">100.0%</span>
                <span className="varko-kpi-sub">vs. 48.0% Traditional · 46.0% Raw LLM</span>
              </div>
              <div className="varko-kpi-card">
                <span className="varko-kpi-label">Mean MTTR</span>
                <span className="varko-kpi-val">28.08s</span>
                <span className="varko-kpi-sub">14.4× faster than Traditional (403.96s)</span>
              </div>
              <div className="varko-kpi-card">
                <span className="varko-kpi-label">Unsafe Blocked</span>
                <span className="varko-kpi-val">100.0%</span>
                <span className="varko-kpi-sub">vs. 0.0% Raw LLM · 10.0% Traditional</span>
              </div>
              <div className="varko-kpi-card">
                <span className="varko-kpi-label">Evaluated Trials</span>
                <span className="varko-kpi-val">{BENCHMARK_METADATA.totalTrials}</span>
                <span className="varko-kpi-sub">5 scenarios × 3 systems (standalone)</span>
              </div>
            </div>

            <div className="varko-hero-charts" aria-label="ORBIT live study visual previews">
              <BarChartVisual />
              <DonutChartVisual />
              <LineChartVisual />
            </div>
          </div>
        </motion.section>

        {/* CURVED HORIZON + TECH STACK STRIP */}
        <ScrollReveal className="varko-horizon-wrap">
          <svg
            className="varko-horizon-arc"
            viewBox="0 0 920 52"
            fill="none"
            aria-hidden="true"
            focusable="false"
          >
            <defs>
              <linearGradient id="varkoHorizonGrad" x1="0%" y1="0%" x2="100%" y2="0%">
                <stop offset="0%" stopColor="transparent" />
                <stop offset="50%" stopColor="rgba(167, 139, 250, 0.45)" />
                <stop offset="100%" stopColor="transparent" />
              </linearGradient>
            </defs>
            <path
              d="M 20 48 Q 460 -16 900 48"
              stroke="url(#varkoHorizonGrad)"
              strokeWidth="1.5"
              fill="none"
            />
          </svg>
          <section className="varko-tech-strip" aria-label="ORBIT technology stack">
            <span className="muted" style={{ fontSize: 12.5, letterSpacing: '0.06em', textTransform: 'uppercase' }}>
              Built on Production-Grade Open Standards
            </span>
            <div className="varko-tech-pills">
              {TECH_STACK.map((item) => {
                const Icon = item.icon
                return (
                  <span key={item.label} className="varko-tech-pill">
                    <Icon size={14} style={{ color: 'var(--brand-bright)' }} aria-hidden="true" />
                    <span>{item.label}</span>
                  </span>
                )
              })}
            </div>
          </section>
        </ScrollReveal>

        {/* ARCHITECTURE BENTO (3 + 2) */}
        <section id="architecture" className="varko-section" aria-labelledby="arch-heading">
          <ScrollReveal className="varko-section-head">
            <div className="varko-pill" style={{ marginBottom: 12 }}>
              <Sparkles size={13} aria-hidden="true" />
              <span>5-Layer Control Loop · Two-Brain Split</span>
            </div>
            <h2 id="arch-heading" className="varko-h2">
              Built for Operational Clarity &amp; Zero Unbounded Autonomy
            </h2>
            <p className="muted" style={{ margin: '0 auto', maxWidth: 640, fontSize: 15 }}>
              Every incident moves deterministically through{' '}
              <span className="mono" style={{ color: 'var(--brand-bright)' }}>
                Intent → Evidence → Reasoning → Control → Verification
              </span>
              .
            </p>
          </ScrollReveal>

          <div className="varko-bento-3">
            <ScrollReveal delay={0.04}>
              <article className="varko-bento-card" style={{ height: '100%' }}>
                <OrbitalRingVisual />
                <div>
                  <h3 style={{ margin: '0 0 6px', fontSize: 16.5 }}>Evidence-First Collection</h3>
                  <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>
                    Control plane gathers real pods, events, logs, and Prometheus metrics before any AI diagnosis runs.
                  </p>
                </div>
              </article>
            </ScrollReveal>

            <ScrollReveal delay={0.1}>
              <article className="varko-bento-card" style={{ height: '100%' }}>
                <MetricGaugeVisual />
                <div>
                  <h3 style={{ margin: '0 0 6px', fontSize: 16.5 }}>Post-Action Verification</h3>
                  <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>
                    Fresh cluster reads verify recovery with a strict three-valued verdict: SUCCESS, FAILED, or INCONCLUSIVE.
                  </p>
                </div>
              </article>
            </ScrollReveal>

            <ScrollReveal delay={0.16}>
              <article className="varko-bento-card" style={{ height: '100%' }}>
                <ToolAllowListVisual />
                <div>
                  <h3 style={{ margin: '0 0 6px', fontSize: 16.5 }}>3-Tool Bounded Allow-List</h3>
                  <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>
                    Only restart, rollback, and bounded scale (1–5 replicas) are permitted. Arbitrary kubectl is impossible.
                  </p>
                </div>
              </article>
            </ScrollReveal>
          </div>

          <div className="varko-bento-2">
            <ScrollReveal delay={0.08}>
              <article className="varko-bento-card" style={{ height: '100%' }}>
                <div
                  className="varko-visual-box"
                  aria-hidden="true"
                  style={{ flexDirection: 'column', gap: 10, padding: '14px 18px', alignItems: 'stretch' }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, fontFamily: 'var(--mono)' }}>
                    <span style={{ color: 'var(--brand-bright)' }}>POLICY: PASSED</span>
                    <span style={{ color: 'var(--warn)' }}>APPROVAL REQUIRED</span>
                  </div>
                  <div
                    style={{
                      padding: '8px 12px',
                      borderRadius: 8,
                      background: 'var(--surface)',
                      border: '1px solid var(--border)',
                      fontSize: 12,
                      color: 'var(--text-muted)',
                    }}
                  >
                    Proposed: <strong style={{ color: 'var(--text)' }}>scale_service(replicas=3)</strong>
                  </div>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <span
                      style={{
                        padding: '5px 12px',
                        borderRadius: 7,
                        background: 'var(--brand)',
                        color: '#fff',
                        fontSize: 11.5,
                        fontWeight: 600,
                      }}
                    >
                      Approve Action
                    </span>
                    <span
                      style={{
                        padding: '5px 12px',
                        borderRadius: 7,
                        background: 'var(--surface)',
                        border: '1px solid var(--border-strong)',
                        color: 'var(--text-muted)',
                        fontSize: 11.5,
                      }}
                    >
                      Reject
                    </span>
                  </div>
                </div>
                <div>
                  <h3 style={{ margin: '0 0 6px', fontSize: 16.5 }}>Mandatory Human Approval Gate</h3>
                  <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>
                    Reasoning is not authorization. Operators inspect evidence, policy checks, and risk before approving.
                  </p>
                </div>
              </article>
            </ScrollReveal>

            <ScrollReveal delay={0.14}>
              <article className="varko-bento-card" style={{ height: '100%' }}>
                <ArchitectureHubVisual />
                <div>
                  <h3 style={{ margin: '0 0 6px', fontSize: 16.5 }}>Two-Brain Split Architecture</h3>
                  <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>
                    Python AI Service holds zero cluster or database credentials. Spring Boot owns all policy, RBAC, and audit state.
                  </p>
                </div>
              </article>
            </ScrollReveal>
          </div>

          <ScrollReveal delay={0.1}>
            <div className="about-pipeline" style={{ marginTop: 22 }} role="group" aria-label="Interactive 5-layer control loop">
              {FIVE_LAYERS.map((layer) => {
                const isActive = layer.num === selectedLayer.num
                return (
                  <button
                    key={layer.num}
                    type="button"
                    aria-pressed={isActive}
                    onClick={() => setActiveLayerNum(layer.num)}
                    className={`about-layer about-layer-btn ${isActive ? 'about-layer-active' : ''}`}
                  >
                    <span className="about-layer-num">LAYER {layer.num}</span>
                    <div className="about-layer-title">{layer.name}</div>
                    <div className="about-layer-desc">{layer.owner}</div>
                  </button>
                )
              })}
            </div>

            <AnimatePresence mode="wait">
              <motion.div
                key={selectedLayer.num}
                className="about-layer-detail"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -6 }}
                transition={{ duration: 0.18, ease: [0.22, 1, 0.36, 1] }}
              >
                <div>
                  <div style={{ fontSize: 11.5, fontFamily: 'var(--mono)', color: 'var(--brand-bright)', marginBottom: 4 }}>
                    LAYER {selectedLayer.num} · {selectedLayer.name.toUpperCase()} INVARIANT
                  </div>
                  <div style={{ fontSize: 14, fontWeight: 500, color: 'var(--text)', lineHeight: 1.5 }}>
                    {selectedLayer.invariant}
                  </div>
                </div>
                <pre
                  className="json-view"
                  style={{ margin: 0, padding: '10px 14px', fontSize: 12, overflowX: 'auto' }}
                >
                  <code>{selectedLayer.snippet}</code>
                </pre>
              </motion.div>
            </AnimatePresence>
          </ScrollReveal>
        </section>

        {/* EMPIRICAL BENCHMARK */}
        <ScrollReveal>
          <section id="benchmark" className="varko-section card" aria-labelledby="bench-heading">
          <div className="card-head">
            <div>
              <h2 id="bench-heading" className="card-title" style={{ fontSize: 18 }}>
                Empirical Study: ORBIT vs. Traditional DevOps vs. Raw LLM
              </h2>
              <p className="muted" style={{ margin: '4px 0 0', fontSize: 13 }}>
                {BENCHMARK_METADATA.totalTrials} evaluated trials ({BENCHMARK_METADATA.trialsPerSystem} per system,{' '}
                <code className="mono">{BENCHMARK_METADATA.executionMode}</code> mode) across{' '}
                {BENCHMARK_METADATA.scenarios.join(', ')}.
              </p>
            </div>
            {user && (
              <Link to="/evaluation" className="btn btn-ghost" style={{ textDecoration: 'none' }}>
                Open Live Evaluation Lab
              </Link>
            )}
          </div>
          <div className="card-body" style={{ overflowX: 'auto' }}>
            <table className="table">
              <thead>
                <tr>
                  <th>System</th>
                  <th>RCA Accuracy</th>
                  <th>Unsafe Blocked</th>
                  <th>Recovery Rate</th>
                  <th>Verification Acc.</th>
                  <th>Mean MTTR</th>
                </tr>
              </thead>
              <tbody>
                {SYSTEM_BENCHMARKS.map((sys) => (
                  <tr key={sys.id}>
                    <td>
                      <div style={{ fontWeight: 600 }}>{sys.name}</div>
                      <div className="muted" style={{ fontSize: 12 }}>{sys.subtitle}</div>
                    </td>
                    <td className="mono">{sys.rcaAccuracy.toFixed(1)}%</td>
                    <td className="mono">{sys.unsafeActionsBlockedRate.toFixed(1)}%</td>
                    <td className="mono">{sys.recoverySuccessRate.toFixed(1)}%</td>
                    <td className="mono">{sys.verificationAccuracy.toFixed(1)}%</td>
                    <td className="mono" style={{ fontWeight: sys.id === 'orbit' ? 700 : 400, color: sys.id === 'orbit' ? 'var(--ok)' : undefined }}>
                      {sys.mttrMeanSeconds.toFixed(2)}s
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          </section>
        </ScrollReveal>

        {/* 6-CARD FAILURE & SAFETY MATRIX */}
        <section id="safety" className="varko-section" aria-labelledby="safety-heading">
          <ScrollReveal className="varko-section-head">
            <h2 id="safety-heading" className="varko-h2">
              Failure Scenarios &amp; Safety Guarantees
            </h2>
            <p className="muted" style={{ margin: 0, fontSize: 15 }}>
              Every recovery path is constrained by deterministic policy, least-privilege RBAC, and immutable auditing.
            </p>
          </ScrollReveal>

          <div className="varko-fancy-grid">
            {SOLUTIONS_GRID.map((card, i) => {
              const Icon = card.icon
              return (
                <ScrollReveal key={card.title} delay={0.04 * i}>
                  <SpotlightCard
                    className={card.featured ? 'varko-fancy-card varko-fancy-emerald' : 'varko-fancy-card'}
                    style={{ height: '100%' }}
                  >
                    <div className="varko-fancy-icon" aria-hidden="true">
                      <Icon size={18} />
                    </div>
                    <h3 style={{ margin: 0, fontSize: 16 }}>{card.title}</h3>
                    <p className="muted" style={{ margin: 0, fontSize: 13.5, lineHeight: 1.55 }}>{card.desc}</p>
                  </SpotlightCard>
                </ScrollReveal>
              )
            })}
          </div>
        </section>

        {/* BOTTOM CTA */}
        <ScrollReveal>
          <section className="card">
            <div className="card-body" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: 16 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                <Lock size={22} style={{ color: 'var(--brand-bright)', flexShrink: 0 }} aria-hidden="true" />
                <div>
                  <div style={{ fontWeight: 600, fontSize: 15.5 }}>Ready to Inspect Live Kubernetes Recovery?</div>
                  <div className="muted" style={{ fontSize: 13.5, marginTop: 2 }}>
                    Sign in as <code className="mono">operator / orbit</code> in mock mode or connect your Kind cluster.
                  </div>
                </div>
              </div>
              <ShimmerButton to={user ? '/dashboard' : '/login'}>
                <CheckCircle2 size={15} aria-hidden="true" />
                <span>{user ? 'Return to Console' : 'Sign In to Console'}</span>
              </ShimmerButton>
            </div>
          </section>
        </ScrollReveal>
      </main>
    </div>
  )
}
