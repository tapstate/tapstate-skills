---
name: tapstate-cloud
description: >-
  Work with a hosted Tapstate Cloud Cluster over OAuth 2.1 MCP: inspect Sources,
  connection test results, discovered schemas, connectors, read-only data
  previews, bounded no-write Pipeline output previews, Pipelines, Pipeline
  drafts, and Pipeline observability diagnostics; create, update, test, discover
  schemas for, and delete Sources; draft, preview, publish, and delete Pipeline
  drafts; and control published Pipeline lifecycle (start, stop, pause, resume)
  and deletion. Use when the user asks to connect to Tapstate Cloud, inspect or
  troubleshoot a Cloud Cluster, manage Cloud Sources, or author, run, or manage
  Cloud Pipelines over MCP.
---

# Tapstate Cloud

Operate a hosted Tapstate Cloud Cluster through the session's MCP tools. Ground
every claim about Cluster state in a tool result from this session.

Stay read-only until the user asks to create, update, publish, start, stop,
pause, resume, or delete a resource.

## 1. Connection, OAuth Scope, and Tool Discovery

This plugin connects to `https://cloud.tapstate.com/mcp` using OAuth 2.1. Do not
ask the user for manual API keys, bearer tokens, or passwords.

Each OAuth grant is bound to a single selected Cluster and one scope level:

- `workload:read` for inspecting Sources, stored connection test results,
  discovered schemas, connector metadata, read-only Source/Target data previews,
  bounded no-write Pipeline output previews, Pipelines, drafts, pre-start
  checks, and runtime observability. Sessions with only `workload:read` see only
  read-only tools in `tools/list`; write, Pipeline lifecycle, and delete tools
  are omitted and return `403 insufficient_scope` if invoked.
- `workload:read workload:write` for creating, updating, testing, discovering
  schemas for, and deleting Sources; authoring, publishing, and deleting
  Pipeline drafts; and controlling published Pipeline lifecycle
  (`pipeline_start`, `pipeline_stop`, `pipeline_pause`, `pipeline_resume`) and
  deletion (`pipeline_delete`). Write access requires an Organization owner or
  admin role and explicit consent during OAuth authorization. Raw `artifact_*`
  tools remain On-Prem-only.

Always inspect the session's exposed MCP tool inventory first. Do not invent
tool names or assume a fixed server name or tool prefix.

- **No Tapstate Cloud tools are exposed:** tell the user that the
  `tapstate-cloud` MCP server (`https://cloud.tapstate.com/mcp`) is not
  connected in this session, and stop instead of guessing Cluster state.
- **Write tool absent or denied on a read-only grant:** explain that the current
  OAuth session only holds `workload:read` (so write tools are hidden from
  `tools/list`) and that write operations require an Organization owner or admin
  to re-authorize with `workload:write` consent.
- **User asks about a different Cluster:** explain that each OAuth grant binds
  to one Cluster; they need to re-authorize and choose the target Cluster.

## 2. Storage Setup Handoff (`TS0210036`)

If any tool returns error code `TS0210036` with a `setupUrl`, the Cluster has
not finished storage initialization yet:

1. Stop retrying write or inventory calls.
2. Share the exact `setupUrl` returned by the tool and direct the user to
   complete storage initialization in the Cluster Console.
3. Wait for the user to confirm that initialization has finished, then retry
   the original operation.

## 3. Inspect Cluster Inventory, Schemas, and Data (`workload:read`)

Use the read-only tools exposed under `workload:read` to inspect the bound
Cluster before proposing changes or diagnosing issues:

- **Sources and connection status:** `source_list` (config-free summary of
  configured Sources), `source_get` (`{id}` returning a secret-redacted view
  with `configuredSecrets` field names only and `contentHash`; raw secrets are
  never returned), and `connection_test_result` (`{id}` returning the latest
  stored connection test result).
- **Schemas and connectors:** `source_schema` for discovered tables and columns
  on a configured Source (resolved server-side without exposing credentials);
  `connector_list` and `connector_get` for available connectors and connector
  metadata.
- **Read-only data preview:** `data_browser_collections`, `data_browser_find`,
  and `data_browser_stats` for bounded read-only inspection of raw Source or
  Target collections, sample documents, and collection statistics. Preview a
  small sample rather than dumping a collection.
- **No-write Pipeline data preview:** `pipeline_preview` for bounded,
  non-mutating previews of transformed output rows for a Pipeline candidate
  without writing to any target, mutating artifacts, disclosing credentials, or
  expanding server `${ENV_VAR}` placeholders. Required input: `pipelineId`.
  Optional inputs: `outputId` (required only when the Pipeline defines multiple
  previewable outputs), `rootLimit` (`1`-`100`, default `100`; prefer `5`-`20`
  for concise previews), `sampleId` (max 128 chars, to reuse sampled input rows
  across repeated previews), `drafts` (up to 256 uncommitted `tapstate/v1` YAML
  drafts `{source?, content, expectedContentHash?}`; omit or pass empty to
  preview an already-applied Pipeline using its stored definition and Sources,
  or pass `drafts: [{content: dsl}]` from `pipeline_draft_preview` to preview an
  uncommitted Cloud Builder draft), and `draftModel` (`{nodeId, revision,
  candidate?}`). Returns `status` (`"completed"`), `pipelineId`, `rowCount`,
  per-step `steps` traces (`nodeId`, `inputRows`, `outputRows`, `samples`), and
  emitted `result` (`format`, `documents`, `logicalDocuments`, `complete`,
  `rowCount`, `rootRows`, `truncated`, optional `models`), `sample`,
  `outputId`, `outputKind` (`"view"` or `"sync"`), and `identities`, or a coded
  error on refusal or failure.
- **Pipelines and drafts:** `pipeline_list` and `pipeline_get` for published
  Pipelines; `pipeline_draft_list`, `pipeline_draft_get`, and
  `pipeline_draft_preview` for unpublished Pipeline drafts, their current
  revisions, and validation/compile checks (returning compiled DSL without
  executing data rows).
- **Pipeline observability and pre-start checks:** `pipeline_start_checks`,
  `pipeline_status`, `pipeline_metrics`, `pipeline_metrics_history`,
  `pipeline_snapshot`, `pipeline_logs`, and `pipeline_explain` for readiness
  checks, live status, throughput and lag metrics, historical series, runtime
  snapshots, redacted logs, and structured diagnostics. Pipeline lifecycle
  execution (`pipeline_start`, `pipeline_stop`, `pipeline_pause`,
  `pipeline_resume`) and resource deletion (`source_delete`, `pipeline_delete`,
  `pipeline_draft_delete`) require `workload:write` and are omitted from
  `tools/list` under `workload:read`.

Report exact resource IDs, statuses, and revisions from the tool responses.

## 4. Author, Test, and Delete Sources (`workload:write`)

When the user asks to create, update, test, discover, or delete a Source in
Tapstate Cloud:

1. **Inspect connector fields first:** call `connector_get` (or `connector_list`
   when the connector id is unknown) so every `config` member matches the live
   connector contract. Never invent connector config keys or secret values from
   memory.
2. **Create a Source directly with `source_create`:** pass the same connection
   parameters as the Web form:
   - Required: `id` (string), `connector` (string), and `config` (object
     matching `connector_get`, including user-supplied credentials such as
     passwords).
   - Optional: `mode` (`snapshot`, `cdc`, `stream`, `file`, or `api`),
     `metadata` (`{labels?, description?}`), `tables` (`[{type:
     literal|regex|spec, name?, pattern?, filter?, pk?, options?}]`),
     `options`, `srs` (`{key?, retention?, schemaEvolution?: track|ignore,
     queryable?, enabled?}`), `execution` (`{parallelism?, batch?:
     {maxRecords?, maxWait?}}`), `experimental`, and `clearSecrets`
     (`string[]`).
   - Secrets are stored encrypted server-side; the response returns a
     secret-redacted view (`id`, `connector`, redacted `config` with secrets
     removed and Mongo URI userinfo `<redacted>`, `configuredSecrets` field
     names only, `contentHash`, and `callId`). Raw secrets are never returned.
   - Cloud Hosted MCP performs no server-side `${ENV_VAR}` expansion; pass
     actual user-supplied values rather than `${ENV_VAR}` placeholders.
3. **Test connectivity and discover schema over MCP:**
   - Call `connection_test` with `{id, connectorId, settings}` to test new
     settings before or after saving, or test a saved Source with `{}` or
     redacted settings (no `${ENV_VAR}` expansion).
   - Call `source_discover_schema` with `{id}` to discover and persist the
     Source's tables and columns using its stored encrypted configuration, then
     inspect the model with `source_schema`.
4. **Update an existing Source with optimistic CAS:**
   - Read the current Source with `source_get` first, then call `source_update`
     with `id` and `expectedContentHash` (from `source_get` or `source_create`),
     plus any optional fields to change (`connector`, `config`, `mode`,
     `metadata`, `tables`, `options`, `srs`, `execution`, `experimental`,
     `clearSecrets`; pass `null` to clear nullable optional blocks).
   - Omitting `config` preserves the stored config and secrets when `connector`
     is unchanged; changing `connector` requires supplying `config`. When
     supplying `config` with the same `connector`, omitted secret fields stay
     preserved unless explicitly listed in `clearSecrets`.
   - If `source_update` reports a content-hash conflict, re-read the Source
     with `source_get`, review the concurrent change with the user, and retry
     with the fresh `expectedContentHash`. Never drop `expectedContentHash` to
     force an overwrite.
5. **Delete a Source with optimistic CAS (`source_delete`):**
   - Confirm the exact Source `id` with the user first. Deletion is permanent
     and leaves no tombstone.
   - Read the current Source with `source_get` (or use the latest `contentHash`
     from `source_create` or `source_update`), then call `source_delete` with
     required `id` (string) and `expectedContentHash` (string).
   - Returns `{"deleted": true, "id": "<id>", "kind": "source",
     "expectedContentHash": "<hash>"}`.
   - Safety guards: a stale `expectedContentHash` fails with `412` (re-read with
     `source_get` and review the concurrent change with the user; never drop the
     precondition); a missing or malformed hash fails with `428`; a Source still
     referenced by any Pipeline fails with `409` (`source.in-use` -- report the
     conflict to the user instead of deleting referencing Pipelines to clear the
     way); the Cluster's managed default store cannot be deleted (`400`).

Accept user-supplied connection credentials when creating or updating a Source,
never invent credentials, and never echo raw passwords, secret keys, or
connection strings containing secrets back in chat summaries, diagnostics, or
logs.

## 5. Draft, Preview, Publish, and Delete Pipeline Drafts (`workload:write`)

Cloud Pipeline authoring is draft-first. Follow this sequence:

1. **Inspect schemas, connectors, and sample data before drafting:**
   - Call `source_schema` on participating Sources (running
     `source_discover_schema` first if a read Source has not been discovered
     yet, and `connector_get` when connector capabilities or field semantics
     matter) to verify exact table and column names instead of guessing them.
   - Use `data_browser_collections`, `data_browser_find`, or
     `data_browser_stats` when a bounded read-only sample helps confirm document
     shape, field types, or key values before authoring transforms or match
     keys.
2. **Create or update a draft:**
   - Use `pipeline_draft_create` to start a new Pipeline draft.
   - Use `pipeline_draft_replace` to update an existing draft, always passing
     `expectedRevision` from `pipeline_draft_get` (or the prior draft response)
     for optimistic CAS.
   - On a revision conflict, re-read the draft with `pipeline_draft_get` and
     reconcile rather than overwriting concurrent edits made in the Cluster
     Console.
3. **Validate, compile, and optionally preview transformed rows before publishing:**
   - Call `pipeline_draft_preview` on the draft to validate and compile it.
   - If validation or compile reports errors or diagnostics, fix the draft and
     run `pipeline_draft_preview` again until validation succeeds.
   - To inspect transformed output rows before publishing without writing to any
     target, call `pipeline_preview` with `pipelineId`, a small `rootLimit` (for
     example `5` to `20`), and `drafts: [{content: dsl}]` using the compiled DSL
     returned by `pipeline_draft_preview` (add `outputId` when the Pipeline
     defines multiple previewable outputs, and optional `sampleId` to reuse
     sampled input rows across iterations).
4. **Publish an explicit reviewed revision:**
   - Confirm the target draft and reviewed revision with the user, then call
     `pipeline_draft_publish` for that explicit revision. Publishing creates or
     updates a stopped Pipeline artifact and never starts execution
     automatically.
5. **Discard an authoring draft (`pipeline_draft_delete`):**
   - Confirm the target `pipelineId` with the user, read the current draft with
     `pipeline_draft_get`, and call `pipeline_draft_delete` with required
     `pipelineId` (string) and `expectedRevision` (integer `>= 1`).
   - Returns `{"deleted": true, "pipelineId": "<pipelineId>",
     "kind": "pipeline-draft", "expectedRevision": <int>}`.
   - Discards only the authoring draft and leaves any published Pipeline
     artifact intact. A stale revision fails with `412` (re-read with
     `pipeline_draft_get` and confirm rather than overwriting) and a missing
     draft fails with `404`.

## 6. Control Pipeline Lifecycle and Delete Pipelines (`workload:write`)

Pipeline execution control and Pipeline deletion require `workload:write` (they
are omitted from `tools/list` under `workload:read` and return
`403 insufficient_scope` if invoked without write consent). Never start, stop,
pause, resume, or delete a Pipeline without explicit user confirmation.

1. **Start a published Pipeline (`pipeline_start`):**
   - Run `pipeline_start_checks` beforehand to inspect readiness blockers.
   - Call `pipeline_start` with required `id` (string), plus optional
     `decisions` (`[{finding, action}]`) and `expectedContentHash` (required
     whenever `decisions` is non-empty, taken from `startChecks.contentHash`).
   - If `pipeline_start` returns `NEEDS_CONFIRMATION` (`409`) with a
     `startChecks` report, relay the exact findings and options to the user,
     wait for their explicit choices, and retry with their approved `decisions`
     and `expectedContentHash` from `startChecks.contentHash`. Never invent
     confirmation decisions on the user's behalf.
2. **Stop a Pipeline (`pipeline_stop`):**
   - Call `pipeline_stop` with required `id` (string) and explicit required
     `purgeState` (boolean, no default: `false` keeps resume positions and
     operator state; `true` clears them).
   - Always confirm with the user whether to preserve state
     (`purgeState: false`) or clear state (`purgeState: true`); never assume
     `purgeState: true`.
3. **Pause or resume a Pipeline (`pipeline_pause`, `pipeline_resume`):**
   - Call `pipeline_pause` with required `id` (string) to hold a running
     Pipeline without clearing state.
   - Call `pipeline_resume` with required `id` (string) to resume a paused
     Pipeline from its held position.
4. **Delete a published Pipeline (`pipeline_delete`):**
   - Confirm the exact Pipeline `id` with the user first. Check whether an
     authoring draft exists (via `pipeline_draft_get` or `pipeline_draft_list`)
     and read the Pipeline's current `contentHash` (via `pipeline_get` or
     `pipeline_list`).
   - Call `pipeline_delete` with required `id` (string) and
     `expectedContentHash` (string), plus optional `expectedDraftRevision`
     (integer `>= 1`; omit or pass `null` only when no authoring draft exists).
     If a draft exists, confirm with the user that both the published Pipeline
     and the draft should be deleted before supplying `expectedDraftRevision`.
   - Returns `{"deleted": true, "id": "<id>", "kind": "pipeline",
     "expectedContentHash": "<hash>", "draftDeleted": <bool>,
     "expectedDraftRevision": <int, present when draftDeleted is true>}`.
   - Safety guards: the Pipeline must be stopped (`409` if running or not
     stopped -- never silently call `pipeline_stop` as part of deletion;
     stopping requires the user's explicit decision and `purgeState` choice),
     must be unreferenced (`409`), and must match both `expectedContentHash`
     (`412`) and draft existence/revision (`412` if an authoring draft exists
     when `expectedDraftRevision` is omitted or `null`, or if the draft revision
     moved).

## 7. Troubleshoot Published Pipelines (`workload:read`)

When the user asks to check readiness, inspect health, or troubleshoot a
published Pipeline:

1. Call `pipeline_status` to check actual and desired state, and
   `pipeline_start_checks` to inspect pre-start blockers before starting the
   Pipeline.
2. Call `pipeline_explain` for structured diagnostics and `pipeline_logs` for
   redacted runtime log entries.
3. Call `pipeline_metrics`, `pipeline_metrics_history`, and `pipeline_snapshot`
   to review throughput, lag, historical metric trends, and current runtime
   snapshots. When you need to verify how the published Pipeline transforms live
   sample rows without starting it or writing to any target, call
   `pipeline_preview` with its `pipelineId` (omitting `drafts`) and a small
   `rootLimit` (`5`-`20`) to inspect per-step `steps` traces and `result`
   documents.
4. Ground every diagnosis in returned tool results. If the remedy requires
   starting, stopping, pausing, or resuming the Pipeline, confirm the exact
   action (and `purgeState` when stopping) with the user before calling
   `pipeline_start`, `pipeline_stop`, `pipeline_pause`, or `pipeline_resume`
   under `workload:write`; on a read-only `workload:read` session, tell the user
   to re-authorize with `workload:write` or perform the lifecycle action in the
   Cloud Cluster Console.

## 8. Review Handoff and State Distinction

First published Pipelines land in a stopped state and return a `consoleUrl`;
`pipeline_draft_publish` never starts execution automatically.

- Share that exact `consoleUrl` when the user wants to inspect the published
  Pipeline in the Cluster Console, or start it over MCP with `pipeline_start`
  after explicit user confirmation when `workload:write` is granted (checking
  `pipeline_start_checks` first).
- Keep drafted, previewed, published, and running distinct: neither
  `pipeline_preview` (no-write sampled preview) nor `pipeline_draft_publish`
  starts the Pipeline or writes to a target, and `pipeline_start` requests a
  state transition rather than proving data delivery, so never claim a Pipeline
  is running or delivering data until observability (`pipeline_status`,
  `pipeline_metrics`, `pipeline_logs`) or data preview tools confirm it.
