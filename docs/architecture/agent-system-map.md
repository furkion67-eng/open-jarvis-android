# JARVIS Agent System — Ownership and Integration Map

**Status:** target architecture and current implementation audit, 2026-12-02  
**Purpose:** make every supported user request enter one durable task pipeline and route to one specialist capability. This document does not claim that planned agents are already executable.

## Product contract

JARVIS is one Android assistant with one command/task orchestration path and specialist capabilities. A capability is considered executable only when all of the following exist: intent classification, a registered capability, a real executor, permission/approval policy, durable task state and idempotency, a truthful result/evidence contract, and automated tests on the integrated source SHA.

Unknown or unconfigured work must return `NOT_CONFIGURED` / `NOT_EXECUTED`; it must never be reported as completed merely because a plan was generated.

## Shared platform (single source of truth)

- **Command router:** normalize typed and recognized Turkish speech into typed intents. Never accept raw package names, arbitrary URLs, or free-form external actions as privileged commands.
- **Task orchestrator:** classify, build a plan, assign one capability, request plan review, enforce separate side-effect approval, claim execution once, persist status, handle cancellation/retry/recovery, and record evidence.
- **Capability registry:** one ordered registry of intent capabilities and matching executors. Specialized matches must precede generic plan fallback.
- **Permission and approval gate:** central policy plus platform-specific adapters. Plan acceptance is not approval for SMS, calls, uploads, purchases, account changes, deletion, or public posting.
- **Durable state and idempotency:** one task database/repository; stable idempotency key forwarded to API/device boundaries; unknown external outcomes are reconciled before retry.
- **Evidence/result contract:** status, summary, artifact references, source/provenance, error code, approval state, execution mode, cost and retry semantics. Success requires evidence appropriate to the capability.
- **Memory/context:** one user-controlled local context interface. Specialists read only the minimum required context; credentials never enter task prompts, logs or repository files.
- **Observability:** structured per-task timeline, agent/capability, permission decisions, attempts, evidence and safe error summaries.

## Specialist ownership

| Specialist | Responsibility | Owns / may edit | Must not own |
|---|---|---|---|
| Chief Orchestrator | Intent routing, task graph, delegation, state, shared contracts and acceptance | shared orchestration contracts, registry coordination, architecture docs | renderer internals, CI scripts, platform-specific side effects |
| Device Agent | App launch, contacts, SMS, calls, WhatsApp composition, SAF/files, Android permissions | Feature-owned device-access/device-actions packages and assigned task adapters | social publishing, renderer, generic CI |
| Research Agent | Web research, claim/source verification, provenance, summaries | assigned research capability package and tests | device actions, social publishing, renderer internals |
| Creative / Shorts Agent | Script, sourced visuals, attribution, TTS, MP4/SRT/cover generation | `features/video-mvp/**` renderer/story/narration/assets and tests | task engine, player UI, device access, CI |
| Social Publishing Agent | Drafts, calendar, official OAuth/API adapters, upload reconciliation, analytics | separately assigned social package and tests | public publishing without per-post approval; Shorts renderer |
| Commerce Agent | Product/catalog/supplier/store workflow and order preparation | separately assigned commerce package and tests | purchase, payment, order submission or account changes without explicit approval |
| Marketing Agent | Campaign strategy, audience insights, creative variants, measurement and optimization proposals | separately assigned marketing package and tests | campaign launch, paid promotion, budget/bid changes without explicit approval |
| Infrastructure / QA Agent | CI, generic patch runner, release gates, test evidence | `.github/workflows/**`, `ci/**`, generic scripts and security tests | product behavior and feature-specific business logic |

Specialists are logical agents/capabilities behind the shared orchestrator, not independent apps with duplicate schedulers or databases.

## Current implementation truth

| Capability | Existing code evidence | Current status |
|---|---|---|
| Local task persistence, plan review, idempotency, safe interruption | `features/task-engine/**` | Implemented foundation |
| Generic fallback | `LocalPlanPreviewCapability` | Planning only; not an executor |
| Video generation | `VideoStoryTaskCapability` + `VideoStoryTaskExecutor` | Local render path exists for supported researched packs; no automatic social upload |
| App launch | `AppLaunchDispatcher` / Android platform; task adapter proposed in PR #234 | Existing dispatcher; task-registry integration pending exact-SHA CI |
| SMS, call, WhatsApp composition | `DeviceActionCoordinator` | Existing direct device-action flow; not yet unified as task-engine executors |
| SAF/files | `StorageAccessPanel` and related Feature code | UI/implementation exists; Android 13/14 instrumentation failures remain |
| Research agent | no registered task executor evidenced | Not configured |
| Social publishing | renderer has share handoff only; no verified OAuth/upload executor evidenced | Not configured |
| Commerce agent | no registered task executor evidenced | Not configured |
| Marketing agent | no registered task executor evidenced | Not configured |

## Integration rules

1. Keep one task repository, one registry and one execution-result contract.
2. Add one specialist capability and executor at a time; do not make a generic fallback appear successful.
3. Keep source ownership: Shorts owns renderer/story; Feature owns device/task/player; Infrastructure owns CI/generic scripts.
4. A feature branch must descend from the latest integrated candidate; no sibling feature PR is treated as integrated.
5. CI and instrumentation results count only for the exact source SHA tested.
6. Keep PRs Draft until code review, Debug/Release/JVM, API 33/34 instrumentation, APK integrity and required artifact inspection pass.
7. Physical TECNO Spark 20 Pro / Android 13 acceptance is a separate manual gate.
8. Real communication, deletion, purchases, account changes and public posting require explicit action-specific approval.

## Ordered delivery sequence

1. Stabilize the integration chain and fix SAF/video-player instrumentation failures without weakening tests.
2. Finish the app-launch task adapter and prove it through the production task registry.
3. Adapt existing SMS/call/WhatsApp flows into task executors while preserving exact-recipient/message preview and confirmation gates.
4. Unify SAF file operations under scoped-URI and destructive-confirmation policies.
5. Add research capability with source-backed evidence and offline/error handling.
6. Add creative pipeline task contracts; preserve the existing renderer as the single rendering implementation.
7. Add social draft/preflight first, then official OAuth upload adapters and unknown-outcome reconciliation; publication remains per-post approval gated.
8. Add commerce and marketing as separate capability packages with transaction/spend approval gates.
9. Run full release gates on one exact integration SHA and complete physical-device acceptance.

## Acceptance definition

A request is not "done" because an agent wrote a plan. It is done only when the correct capability was selected, the real executor ran, its output was verified, the result and evidence were persisted, permission/approval requirements were honored, and the relevant automated and device tests passed.
