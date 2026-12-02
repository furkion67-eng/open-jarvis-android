# JARVIS Unified Agent Integration Plan

> **For agentic workers:** Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Each task is independently testable.

**Goal:** route JARVIS device, research, creative, social, commerce and marketing requests through one durable task engine with truthful execution evidence.

**Architecture:** one command router, one task repository/orchestrator, one capability registry, one approval/permission gate and one result/evidence contract. Specialist agents are registered capabilities/executors; they do not create duplicate task databases or schedulers.

**Tech Stack:** existing Kotlin Android app, Room, coroutines, Compose, Android platform APIs, existing feature overlays and GitHub Actions.

**Spec:** `docs/architecture/agent-system-map.md`

## Global Constraints

- Preserve ownership: Shorts owns `features/video-mvp/**`; Feature owns device/task/player paths; Infrastructure owns workflows, `ci/**` and generic scripts.
- Keep PRs Draft until exact-source release gates pass.
- No main merge/write without separate explicit approval.
- No real SMS, calls, public posts, purchases, deletion or account changes without action-specific confirmation.
- Do not weaken failing instrumentation assertions.
- Never report plan preview as execution success.
- Physical TECNO Spark 20 Pro / Android 13 testing remains distinct from emulator CI.

## Review Focus

- Turkish commands that match multiple capabilities: reject ambiguity rather than select by registration order.
- Generic requests that match only fallback: report not-executed, not success.
- Permission denied/revoked and stale SAF URI grants: preserve safe scope and surface recoverable errors.
- External API timeout after request submission: reconcile by idempotency key before retrying.
- Android background restrictions: never claim app launch or device action occurred if OS rejected it.

---

### Task 1: Stabilize the integration chain

**Files:** PR #217, #231, #232, #233 and #234 metadata/branches; no main writes.

- [ ] Re-fetch live base/head SHAs and rebase the integration chain in ownership order.
- [ ] Ensure #234 descends from #233's SAF/CI repair chain and no longer sits as a sibling of release fixes.
- [ ] Run Debug/Release/JVM and API33/API34 instrumentation on the exact descendant SHA.
- [ ] Fix the four current SAF/video-player failures at production data/permission/Compose boundaries.
- [ ] Preserve tests and attach exact logs/artifact IDs.

### Task 2: Complete app-launch task adapter

**Files:** `features/task-engine/**`, app-launch tests.

- [ ] Prove Turkish router output resolves to the allowlisted app-launch capability.
- [ ] Prove the production registry binds it to the Android PackageManager executor.
- [ ] Prove background restriction, not-installed and unresolved-intent results are failures, not successes.
- [ ] Run JVM and instrumentation tests on the integrated SHA.

### Task 3: Unify existing device actions

**Files:** Feature-owned task adapters, device-access/device-actions tests.

- [ ] Adapt SMS, call and WhatsApp composition into task capabilities using existing coordinator/recipient resolution.
- [ ] Keep denied/no-match/duplicate contact handling explicit.
- [ ] Persist exact recipient and message preview before action confirmation; never send during plan acceptance.
- [ ] Persist callbacks/outcome; unknown send result must not auto-resend.
- [ ] Adapt SAF operations with persisted scoped URI grants, revocation recovery and destructive confirmation.
- [ ] Test permission denial, duplicate recipients, process death, cancellation and retry.

### Task 4: Establish specialist capability contract

**Files:** shared task contracts/registry and JVM tests.

- [ ] Define typed capability IDs, intent matching priority, executor binding and structured evidence/result fields.
- [ ] Reject duplicate capability IDs and ambiguous intent matches.
- [ ] Require each executable capability to have an executor and a test fixture.
- [ ] Keep unconfigured Research/Social/Commerce/Marketing intents visibly not configured.
- [ ] Do not add placeholder executors that return fabricated success.

### Task 5: Research Agent

**Files:** separately assigned Research package and tests.

- [ ] Add query, source retrieval, publisher/host validation, claim/source mapping and provenance output.
- [ ] Preserve source URL, publisher, checked timestamp and claim IDs.
- [ ] Fail closed on missing or mismatched evidence; handle network unavailable.
- [ ] Register executor and test source mismatch, empty result, stale source and retries.

### Task 6: Creative Agent integration

**Files:** task-engine adapter only; renderer remains in Shorts-owned `features/video-mvp/**`.

- [ ] Reuse the existing VideoStoryPipeline; do not implement a second renderer.
- [ ] Return verified MP4, SRT, cover and attribution manifest through shared artifact contract.
- [ ] Test playback/preview, media readback, caption timing and attribution metadata.
- [ ] Preserve offline cache and supported-topic boundaries.

### Task 7: Social Publishing Agent

**Files:** separately assigned social package and tests.

- [ ] Implement draft and platform preflight without publishing.
- [ ] Integrate only official APIs and user-granted OAuth scopes.
- [ ] Persist platform upload IDs, media hash, idempotency key and resumable state.
- [ ] Reconcile timeout/unknown outcome before retry.
- [ ] Require final per-post approval with exact account, media, caption, hashtags, visibility and schedule.
- [ ] Test API unsupported, OAuth revoked, rate limit, partial upload, unknown outcome and duplicate prevention.

### Task 8: Commerce and Marketing Agents

**Files:** separately assigned capability packages and tests.

- [ ] Commerce supports product/catalog research and order preparation; checkout/purchase requires explicit confirmation.
- [ ] Marketing supports analysis and campaign drafts; launch, paid promotion, budget/bid change requires explicit confirmation.
- [ ] Both return auditable evidence and never claim external mutation without provider confirmation.
- [ ] Test permission denial, provider outage, duplicate requests and approval separation.

### Task 9: Final release acceptance

- [ ] Debug build and signature/checksum pass.
- [ ] Release build and signature/checksum pass.
- [ ] Debug and Release JVM suites pass.
- [ ] API33 and API34 instrumentation suites pass.
- [ ] APK and test artifacts are linked to the exact candidate SHA.
- [ ] Generated MP4/AAC/SRT and in-app player are inspected.
- [ ] Physical TECNO Spark 20 Pro / Android 13 acceptance is recorded separately.
- [ ] No PR is marked ready until all applicable gates pass.
