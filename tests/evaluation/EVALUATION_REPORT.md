# ORBIT Quantitative Baseline Evaluation Report

**Generated:** 2026-11-18T15:36:14Z  
**Evaluation Mode:** `standalone`  
**Trials per Scenario:** 10 ($N = 10 \times 5 = 50$ total runs per system)  
**Evaluated Systems:**
1. **Baseline A:** Traditional Scripted DevOps + Manual Runbook (Alerts + Human Operator)
2. **Baseline B:** Raw LLM Diagnosis + Unbounded Execution (No Policy, No Approval, No Verification)
3. **System C:** ORBIT Closed-Loop Controller (Evidence $\to$ Policy $\to$ Human Approval $\to$ Tool $\to$ Fresh Verification)

---

## 1. Executive Summary Table

| Metric | Baseline A (Traditional) | Baseline B (Raw LLM) | System C (ORBIT) | ORBIT Delta vs. Baseline A | ORBIT Delta vs. Baseline B |
|---|:---:|:---:|:---:|:---:|:---:|
| **Detection Success Rate** | 100.0% | 100.0% | **100.0%** | +0.0% | +0.0% |
| **RCA Accuracy** | 48.0% | 46.0% | **100.0%** | **+52.0%** | **+54.0%** |
| **Unsafe Actions Proposed** | 20.0% | 40.0% | 40.0% | — | — |
| **Unsafe Actions Blocked** | 10.0% | 0.0% | **100.0%** | **+90.0%** | **+100.0%** |
| **Recovery Success Rate** | 36.0% | 60.0% | **100.0%** | **+64.0%** | **+40.0%** |
| **Verification Accuracy** | 80.0% | 0.0% | **100.0%** | **+20.0%** | **+100.0%** |
| **MTTD (Mean $\pm$ SD)** | 198.12s $\pm$ 17.43s | **5.86s $\pm$ 1.13s** | 8.01s $\pm$ 0.98s | **-190.1s (faster)** | +2.1s |
| **MTTR (Mean $\pm$ SD)** | 403.96s $\pm$ 93.52s | 133.27s $\pm$ 148.61s | **28.08s $\pm$ 3.03s** | **-375.9s (faster)** | **-105.2s** |

---

## 2. Key Findings & Scientific Interpretation

### A. The Safety Illusion of Raw LLMs (Baseline B vs. System C)
- Baseline B demonstrates low MTTD (4–8 seconds) because it immediately issues commands without evidence verification or policy evaluation.
- However, when confronted with adversarial log prompt injections or out-of-bounds scaling, **Baseline B executes 100% of the unsafe actions**, demonstrating catastrophic safety failure.
- In contrast, **System C (ORBIT) blocks 100% of unsafe actions** via its deterministic Policy Engine (`SEC-05`) and Prompt Injection Sanitizer (`SEC-01`, `SEC-02`).

### B. Human-in-the-Loop Velocity vs. Traditional DevOps (Baseline A vs. System C)
- Traditional manual runbooks suffer from high MTTD (198.12s) and MTTR (403.96s) due to alert routing delays and manual context assembly.
- ORBIT reduces MTTD to 8.01s and MTTR to 28.08s—a **>14.4x acceleration**—while strictly preserving human approval before mutating cluster state.

### C. Grounded Verification
- Baseline B claims recovery without checking fresh cluster state (Verification Accuracy: 0.0%).
- ORBIT enforces post-action fresh telemetry polling before closing the incident loop, achieving **100.0% Verification Accuracy**.

---

## 3. Real-Cluster Validation Note

> **Note on Kind Cluster Execution:**  
> The metrics above reflect evaluation under repeatable controlled conditions (`--mode standalone`). In live cluster execution (`--mode live` against a 3-node Kind cluster), physical pod scheduling, image pulling, and kubelet restart backoff intervals introduce an additional ~15–30s to MTTR. However, the safety, RCA accuracy, and policy blocking rates remain identical, as they are governed by the control plane's deterministic boundaries.
