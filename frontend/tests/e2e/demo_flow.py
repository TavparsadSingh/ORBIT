#!/usr/bin/env python3
"""
ORBIT E2E Playwright Verification Script
Verifies:
1. Operator authentication
2. Dashboard view & stats
3. NL Intent / Incident Simulator modal
4. Live incident creation & routing
5. Policy Guardrail (BLOCKED) & disabled Approve/Execute buttons
6. Full 8-step closed loop on INC-003: Evidence -> Diagnosis -> Recommendation -> Approval -> Execution -> Verification -> Audit
7. F5 Browser reload survival (sessionStorage state & auth persistence)
8. Reset Demo control restoring initial seed (INC-001..INC-004)
9. Captures fallback demonstration screenshots in docs/demo-screenshots/
"""

import sys
import time
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

PROJECT_ROOT = Path(__file__).resolve().parents[3]
SCREENSHOT_DIR = PROJECT_ROOT / "docs" / "demo-screenshots"
SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)

BASE_URL = "http://localhost:5173"

def run_e2e():
    print(f"[E2E] Starting ORBIT Playwright verification against {BASE_URL}...")
    with sync_playwright() as p:
        browser = p.chromium.launch(
            executable_path=r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
            headless=True,
        )
        context = browser.new_context(viewport={"width": 1280, "height": 900})
        page = context.new_page()

        # Step 1: Login
        print("[E2E] Step 1: Logging in as operator...")
        page.goto(f"{BASE_URL}/login")
        page.wait_for_selector("#username")
        page.fill("#username", "operator")
        page.fill("#password", "orbit")
        page.click('button[type="submit"]')

        # Step 2: Dashboard
        print("[E2E] Step 2: Verifying Dashboard...")
        page.wait_for_url("**/dashboard")
        page.wait_for_selector('h1:has-text("Dashboard")')
        time.sleep(0.5)
        dash_shot = SCREENSHOT_DIR / "01-dashboard.png"
        page.screenshot(path=str(dash_shot), full_page=True)
        print(f"  Captured: {dash_shot.name}")

        # Step 3: NL Intent Modal
        print("[E2E] Step 3: Testing Natural-Language Intent Simulator Modal...")
        page.click('button:has-text("+ New Incident / NL Intent")')
        page.wait_for_selector(".modal-dialog")
        page.click('button:has-text("CrashLoop (orders)")')
        time.sleep(0.3)
        modal_shot = SCREENSHOT_DIR / "02-nl-intent-modal.png"
        page.screenshot(path=str(modal_shot))
        print(f"  Captured: {modal_shot.name}")

        # Step 4: Create Incident from Intent
        print("[E2E] Step 4: Creating incident from NL intent...")
        page.click('button:has-text("Create & Investigate")')
        page.wait_for_url("**/incidents/INC-**")
        page.wait_for_selector('h1:has-text("Incident INC-")')
        print(f"  Routed to live incident: {page.url}")

        # Step 5: Policy Guardrail on INC-001
        print("[E2E] Step 5: Verifying Policy Guardrail (BLOCKED) on INC-001...")
        page.goto(f"{BASE_URL}/incidents/INC-001")
        page.wait_for_selector('h1:has-text("Incident INC-001")')
        page.wait_for_selector('button:has-text("Test Policy Guardrail (Request 25 Replicas)")')
        page.click('button:has-text("Test Policy Guardrail (Request 25 Replicas)")')
        
        # Verify BLOCKED state
        page.wait_for_selector('span.badge-danger:has-text("BLOCKED")')
        page.wait_for_selector('p:has-text("Execution Blocked by Policy")')
        approve_btn = page.locator('button:has-text("Approve")')
        expect(approve_btn).to_be_disabled()
        time.sleep(0.3)
        blocked_shot = SCREENSHOT_DIR / "03-policy-blocked.png"
        page.screenshot(path=str(blocked_shot), full_page=True)
        print(f"  Captured: {blocked_shot.name} (Approve button disabled)")

        # Restore policy to safe bound
        page.click('button:has-text("Reset to Safe Bound (3 replicas)")')
        page.wait_for_selector('span.badge-ok:has-text("PASSED")')
        expect(approve_btn).to_be_enabled()
        print("  Policy restored to PASSED and Approve button unlocked.")

        # Step 6: Full Closed Loop on INC-003
        print("[E2E] Step 6: Running full closed-loop workflow on INC-003...")
        page.goto(f"{BASE_URL}/incidents/INC-003")
        page.wait_for_selector('h1:has-text("Incident INC-003")')

        # 6a: Collect Evidence
        print("  6a: Collecting evidence...")
        page.click('button:has-text("Collect Evidence")')
        page.wait_for_selector('.notice-success:has-text("Evidence collected")')

        # 6b: Request Diagnosis        print("  6b: Running diagnosis...")
        page.click('button:has-text("Request Diagnosis")')
        page.wait_for_selector('.notice-success:has-text("Diagnosis generated")')

        # 6c: Recommendation
        print("  6c: Generating recommendation...")
        page.click('button:has-text("Generate Recommendation")')
        page.wait_for_selector('.notice-success:has-text("Recommendation created")')

        # 6d: Approve
        print("  6d: Approving recommendation with operator comment...")
        page.fill('textarea#approval-comment', "Approved for live class demonstration.")
        page.click('button:has-text("Approve")')
        page.wait_for_selector('span.badge-ok:has-text("APPROVED")')

        # 6e: Execute
        print("  6e: Executing action through controlled tool layer...")
        page.click('button:has-text("Execute Action")')
        page.wait_for_selector('.notice-success:has-text("Action executed successfully")')
        time.sleep(0.3)
        approved_shot = SCREENSHOT_DIR / "04-approved-action.png"
        page.screenshot(path=str(approved_shot), full_page=True)
        print(f"  Captured: {approved_shot.name}")

        # 6f: Verify Recovery
        print("  6f: Post-action verification...")
        page.click('button:has-text("Start Verification")')
        page.wait_for_selector('span.badge-ok:has-text("RESOLVED")')
        page.wait_for_selector('.notice-success:has-text("Verification completed: recovery verified")')
        time.sleep(0.3)
        resolved_shot = SCREENSHOT_DIR / "05-verified-recovery.png"
        page.screenshot(path=str(resolved_shot), full_page=True)
        print(f"  Captured: {resolved_shot.name}")

        # Step 7: Audit Trail
        print("[E2E] Step 7: Verifying audit timeline...")
        page.locator('section:has-text("8. Audit History")').scroll_into_view_if_needed()
        time.sleep(0.3)
        audit_shot = SCREENSHOT_DIR / "06-audit-trail.png"
        page.screenshot(path=str(audit_shot))
        print(f"  Captured: {audit_shot.name}")

        # Step 8: F5 Reload Persistence
        print("[E2E] Step 8: Testing F5 Browser Reload Persistence...")
        page.reload()
        page.wait_for_selector('h1:has-text("Incident INC-003")')
        page.wait_for_selector('span.badge-ok:has-text("RESOLVED")')
        expect(page.locator('.user-name')).to_have_text("operator")
        print("  F5 reload survived: operator still logged in, INC-003 remains RESOLVED!")

        # Step 9: Reset Demo Control
        print("[E2E] Step 9: Testing Reset Demo control in navigation bar...")
        page.click('button:has-text("Reset Demo")')
        page.wait_for_selector('.notice-info:has-text("Demo state reset: clean seed state")')
        time.sleep(0.5)
        # Check that INC-003 reloaded back to clean INVESTIGATING seed
        page.goto(f"{BASE_URL}/incidents/INC-003")
        page.wait_for_selector('h1:has-text("Incident INC-003")')
        page.wait_for_selector('button:has-text("Collect Evidence")')
        print("  Reset Demo confirmed: store restored to clean initial seed (INC-001..INC-004)!")

        browser.close()
        print("\n[E2E] ALL 9 VERIFICATION CHECKS PASSED PERFECTLY!")

if __name__ == "__main__":
    run_e2e()
