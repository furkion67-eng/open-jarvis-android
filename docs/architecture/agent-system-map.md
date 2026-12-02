# JARVIS Agent System — Ownership and Integration Map

**Status:** target architecture and current implementation audit, 2026-12-02  
**Purpose:** route supported requests through one durable task pipeline and one specialist capability. Planned agents are not presented as executable until their real executors and evidence paths exist.

## Product contract

A capability is executable only when intent classification, registry entry, real executor, permission/approval policy, durable state/idempotency, truthful evidence contract and integrated-SHA tests all exist. Unknown work returns `NOT_CONFIGURED` / `NOT_EXECUTED`, never success from a generated plan.

## Shared platform — single source of truth

- **Command router:** normalize Turkish typed/recognized speech into typed intents; never accept raw package names, arbitrary URLs or free-form privileged actions.
- **Task orchestrator:** classify, plan, route, request plan review, separately enforce side-effect approval, claim execution once, persist status/evidence, and handle cancel/retry/recovery.
- **Capability registry:** one ordered registry; specialist matches precede generic plan fallback.
- **Approval gate:** plan acceptance is not approval for SMS, calls, uploads, purchases, account changes, deletion or public posting.
- **State/idempotency:** one task database/repository; stable keys at device/API boundaries; reconcile unknown outcomes before retry.
- **Evidence contract:** status, summary, artifact/source references, error, approval state, execution mode, cost and retry semantics.
- **Memory/context:** one user-controlled local interface; minimum necessary context; credentials never enter prompts, logs or source.
- **Observability:** structured task timeline, capability, permission decisions, attempts, evidence and safe errors.

## Specialist ownership

| Specialist | Responsibility | Owns / may edit | Must not own |
|---|---|---|---|
| Chief Orchestrator | Intent routing, task graph, delegation, shared contracts, quality gate | shared orchestration contracts, registry coordination, architecture docs | renderer internals, CI scripts, platform-specific side effects |
| Device Agent | App launch, contacts, SMS, calls, WhatsApp composition, SAF/files, Android permissions | Feature-owned device-access/device-actions packages and assigned task adapters | social publishing, renderer, generic CI |
| Research Agent | Web research, source/claim verification, provenance, summaries | assigned research capability package and tests | device actions, social publishing, renderer |
| Creative / Shorts Agent | Script, sourced visuals, attribution, TTS, MP4/SRT/cover | `features/video-mvp/**` | task engine, player UI, device access, CI |
| Social Publishing Agent | Drafts, calendar, official OAuth/API adapters, upload reconciliation, analytics | separately assigned social package and tests | renderer; public posting without per-post approval |
| Commerce Agent | Product/catalog/supplier/store workflow and order preparation | separately assigned commerce package and tests | purchase/payment/order/account mutation without approval |
| Marketing Agent | Campaign strategy, audience insights, creative variants, measurement | separately assigned marketing package and tests | campaign launch, paid promotion or budget/bid changes without approval |
| Infrastructure / QA Agent | CI, generic patch runner, release gates, independent tests | `.github/workflows/**`, `ci/**`, generic scripts/security tests | product behavior/business logic |

Specialists are capabilities behind the shared orchestrator, not independent apps with duplicate schedulers or databases.

## Current implementation truth (PR #235 candidate; exact-SHA CI pending)

| Capability | Evidence | Status |
|---|---|---|
| Task persistence, plan review, idempotency, safe interruption | `features/task-engine/**` | Foundation implemented |
| Generic fallback | `LocalPlanPreviewCapability` | Planning only; no executor |
| Video generation | `VideoStoryTaskCapability` + `VideoStoryTaskExecutor` | Local render path for supported story packs; no automatic upload |
| App launch | `AppLaunchTaskCapability`, `AppLaunchTaskExecutor`, `AndroidAppLaunchTaskPort`, registered in `JarvisTaskRepository.createDefaultRegistry` | Implemented in PR #235; CI pending; Android acceptance pending |
| SMS/call/WhatsApp composition | `DeviceActionCoordinator` | Existing direct device-action flow; not yet unified as task executors |
| SAF/files | `StorageAccessPanel` and Feature code | Exists; API 33/34 instrumentation failures remain unresolved |
| Research | no registered task executor evidenced | Not configured |
| Social publishing | share handoff only; no verified OAuth/upload executor | Not configured |
| Commerce | no registered task executor evidenced | Not configured |
| Marketing | no registered task executor evidenced | Not configured |

## Integration rules

1. One task repository, registry and execution-result contract.
2. Add one specialist capability/executor at a time; generic fallback must not report execution success.
3. Preserve source ownership: Shorts owns renderer/story; Feature owns device/task/player; Infrastructure owns CI/generic scripts.
4. Every candidate descends from the latest integrated branch; no sibling PR is considered integrated.
5. CI counts only for the exact source SHA tested.
6. Keep PRs Draft until review, Debug/Release/JVM, API 33/34 instrumentation, APK integrity and artifact inspection pass.
7. Physical TECNO Spark 20 Pro / Android 13 acceptance is a separate manual gate.
8. Communications, deletion, purchases, account changes and public posting require action-specific approval.

## Ordered delivery sequence

1. Fix SAF and video-player instrumentation failures without weakening tests.
2. Validate PR #235 app-launch adapter through the production registry on the exact CI SHA.
3. Adapt SMS/call/WhatsApp flows into task executors, preserving exact-recipient/message preview and confirmation.
4. Unify SAF file operations under scoped-URI and destructive-confirmation policies.
5. Add source-backed research capability with provenance and offline/error handling.
6. Add creative task contracts while retaining the existing renderer as the only rendering implementation.
7. Add social draft/preflight, then official OAuth upload adapters and unknown-outcome reconciliation; publication remains per-post approval gated.
8. Add commerce and marketing as separate capability packages with transaction/spend approval gates.
9. Pass all release gates on one exact integration SHA and complete physical-device acceptance.

## Acceptance definition

A request is complete only when the correct capability is selected, the real executor runs, output is verified, result/evidence is persisted, permission/approval rules are honored, and relevant automated/device tests pass.
