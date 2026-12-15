---
name: dsl-authoring
description: >-
  Author, modify, explain, review, repair, and validate Tapstate tapstate/v1
  workspaces, including Source, Pipeline, Transform, View, and Serve resources.
  Use when creating or changing .tap.yml files, diagnosing DSL errors, tracing
  data-flow semantics, or preparing a pipeline for conditional online execution.
---

# Tapstate DSL Authoring

Build and maintain Tapstate workspaces. An online Pipeline can reuse Sources
already saved on the connected server. Keep connector-specific configuration
behind a live metadata boundary. Treat the generated schema and
Tapstate CLI behavior as authoritative contracts; never invent fields or errors.

## Load The Required Context

Read only the references needed for the current request:

- Read `references/resource-model.md` before creating resources, changing
  identities or references, or explaining workspace structure.
- Read `references/pipeline-semantics.md` before authoring or changing Pipeline
  settings, transforms, stream wiring, Serve resources, or View resources.
- Read `references/authoring-patterns.md` for create, modify, review, and repair
  procedures and for selecting a relevant example under `assets/examples/`.
- Read `references/runtime-support.md` before claiming that any resource or
  transform can run, or before attempting apply, start, or observation steps.
- Inspect `references/tapstate-v1.schema.json` when exact fields, required
  properties, types, or enums matter. Do not reproduce the grammar from memory.

Treat the schema as grammar authority and the Markdown references as semantic
guidance. If they disagree, report the mismatch instead of silently choosing a
new contract.

## Follow The Authoring Workflow

1. Determine whether the request is to create, modify, explain, review, repair,
   validate, or run a workspace. Ask only for details that materially affect the
   resource graph or data flow.
2. Resolve the local Tapstate workspace from the request or the Tapstate CLI
   workdir settings, then inspect every participating `.tap.yml` file. Never
   resolve it relative to this installed Skill. For a new resource, create the
   required kind directory under that workspace: `<workspace-root>/source/`,
   `<workspace-root>/pipeline/`, `<workspace-root>/transform/`,
   `<workspace-root>/view/`, or `<workspace-root>/serve/`. This is the Tapstate
   workspace layout that `tapstate new` initializes, not a project-binding or
   installer destination. Do not move existing files merely to change layout.
3. Plan the complete resource graph: reusable Source connection definitions,
   the Pipeline's table selection and settings, Transform resources, and any
   Serve or View resources. Keep all static DSL semantics inside this skill.
4. Apply the connector-configuration gate below before authoring a new Source
   or changing any `source.config` member.
5. Author the remaining smallest complete change. For config-free static
   resources, use `tapstate new --kind <kind>` only when its output can be
   placed in the correct kind directory without an extra skeleton-and-rewrite
   cycle. Preserve existing names and IDs unless the requested change requires a
   migration, and update every affected reference together.
   For upserts, resolve `match_fields_by_table` and `match_fields` against final
   names, and use optional `create_match_index: true` only on `upsert` targets
   when index creation is requested. Check proven-unique vs non-unique scalar
   rules using `references/pipeline-semantics.md`. Preserve explicit selections
   on older CLIs. Before changing a running or previously started Pipeline, read
   the recovery section in `references/runtime-support.md`.
6. Choose the validation path before running the CLI. If the local workspace
   contains the complete reference graph, run `tapstate validate <workspace-path>`
   and repair its coded diagnostics. If an online Pipeline depends on Sources
   saved only on the connected server, check the draft's fields against the
   schema and use the stored-Source path below for reference validation. The
   offline CLI cannot resolve those IDs. If a check cannot run, report which
   check and why.
7. State separately what was authored, what local validation proved, what the
   current runtime supports, and whether online execution was attempted.

## Keep The First Actions Deterministic

Workspace resolution is a blocking gate for create, modify, and run requests:

1. Derive `<workspace-root>` from the path supplied by the user or from the
   Tapstate CLI workdir settings. If the user identifies a current directory,
   verify that directory itself; never substitute the installed Skill directory
   or the agent process working directory.
2. Verify the resolved root before creating files or calling MCP. If no root can
   be verified, ask for its path instead of probing unrelated directories.
3. After verification, inspect only participating workspace files. For new
   Sources, follow `source_draft -> write -> author`, then validate the local
   closure. For an online request using saved Source IDs, author the Pipeline
   and follow the stored-Source path below before attempting a CLI reference
   check.
4. Do not run generic repository discovery, `git status`, generic CLI help,
   no-op shell commands, or connector list/get calls as preflight for a known
   connector. After a successful `source_draft`, write its returned YAML to the
   final Source path immediately before continuing.
5. Never run `echo`, `printf`, `true`, `:`, or `sleep` only to narrate progress.
   Treat the shell as an implementation channel and put progress updates in the
   assistant message.
6. For multiple Sources, complete one atomic unit at a time:
   `source_draft -> write source/<id>.tap.yml -> continue`. Do not interleave
   source creation with connector discovery, pipeline authoring, or status
   narration.
7. When the user asks to run, call `connection_test` and then
   `connection_discover_schema` for every read Source before `artifact_validate`.
   When a read Source is already configured on the server (for example, created
   in the On-Prem Web Console or via `source_create`), use
   `source_discover_schema` by `id` instead of asking for saved credentials, and
   read the discovered model with `source_schema`. Do not discover a sink-only
   connection supplier or ask for saved credentials.
   After discovery succeeds, call `artifact_validate` immediately with the
   selected drafts and options. Fix its diagnostics before `artifact_apply`;
   do not insert generic shell or CLI exploration between these calls.
8. Determine tool availability from the current session's exposed MCP tool
   inventory. If a required tool is exposed, call it before reporting any
   server problem. Do not infer MCP reachability from a local CLI result, shell
   probe, file inspection, or a previous message.

This gate keeps authoring work inside the requested workspace and prevents an
exploratory command from becoming a substitute for a required authoring step.

## Handle Each Task Mode

- **Create**: Elicit source and destination intent, capture mode, the tables
  this Pipeline should consume, stream shape, transforms, and serving needs,
  then plan the full referenced graph. Reuse saved Sources when requested, and
  author only resources the user needs to create or change. Keep Source
  definitions reusable. Omit `source.tables` unless the user explicitly restricts
  that Source to a subset of tables. Put the requested table selection in Pipeline `from`
  wiring.
- **Modify**: Load the whole affected graph, retain unrelated content, preserve
  opaque connector configuration, and check downstream references after edits.
- **Explain**: Trace resources and streams in execution order. Distinguish field
  syntax, semantic effect, runtime support, and live connector requirements.
- **Review**: Check schema conformance, identity and reference integrity,
  transform and expression semantics, config provenance, secret handling, and
  unsupported runtime claims.
- **Repair**: Use validator codes and the semantic references to make the
  smallest justified correction. Never repair a missing connector contract by
  guessing configuration.
- **Validate**: Use the installed CLI for a complete local workspace. For online
  validation that depends on saved Sources, use the stored-Source path. Preserve
  the authoritative diagnostic codes and messages.

## Enforce The Source Config Boundary

Understand that `source.config` holds connector-owned fields, but do not keep a
static catalog of those member names, defaults, constraints, or secret flags.

- For a new Source, a connector change, or an explicitly requested config
  replacement, use the available live `source_draft` capability with the chosen
  connector and the user-supplied structured config. It validates against the
  current connector contract and returns canonical Source YAML without creating
  an artifact or audit record.
- A request to synchronize particular tables is Pipeline intent, not Source
  scope. Do not add those table names to the new Source just because they occur
  in the request; leave `source.tables` absent unless the user explicitly says
  that the Source itself must expose only those tables.
- Treat a coded `source_draft` contract error as an authoritative stop for that
  Source. Report the exact missing or invalid field and wait for corrected input;
  do not guess a connector key, create a config-free fallback, or continue to
  that Source's pipeline or run phase.
- When the request supplies a connector identifier, use it directly in one
  `source_draft` request. Do not first call connector list or connector get to
  confirm an already known id. Query the catalog only when the id is unknown,
  the draft operation reports a connector-contract error, or the user asks to
  compare connectors.
- Write the returned YAML directly to
  `<workspace-root>/source/<id>.tap.yml`, creating that workspace kind directory
  when needed. Do not first write a config-free Source and then revise it. The
  returned document may contain user-supplied secret values; write it to the
  requested local workspace but do not reproduce those values in chat, logs,
  diffs, or summaries.
- Never infer config keys from model memory, old examples, another connector,
  or a connector name. Never invent defaults or secret values.
- Preserve existing `source.config` by default. When editing another part of a
  file, do not normalize, reorder, or rewrite that subtree; preserve its keys
  and values exactly.
- Replace existing config only after explicit user intent and a successful live
  metadata lookup for the selected connector version.
- Never echo secret values in chat, explanations, reviews, diffs, diagnostics,
  logs, or summaries. Follow the live metadata's secret classification and the
  user's secure value mechanism.
- When a sensitive Source is already configured in the On-Prem Web Console, do
  not ask the user for database passwords or re-send `source.config`. Reference
  the stored Source by `id`: trigger server-side discovery with
  `source_discover_schema`, inspect discovered tables and columns with
  `source_schema`, and keep `source.config` omitted in partial Source drafts
  (such as the YAML returned by `artifact_get`) so `artifact_apply` preserves
  the server's encrypted configuration.

If the required live Tapstate MCP/catalog tool is not exposed in this session,
omit `source.config` instead of synthesizing it. Produce a config-free draft, run
offline validation when the CLI is available, and state clearly that the draft
is not runnable. Never use this fallback while the MCP tool is exposed but
uncalled.

## Interpret Validation Narrowly

A successful `tapstate validate` result proves only that the installed CLI
accepted the local workspace under its grammar and semantic checks. It does not
prove any of the following:

- canonical serialization or formatting;
- current runtime implementation support;
- connector registration or version compatibility;
- credential validity or external connectivity;
- successful online apply, start, or data processing.

Do not call a workspace runnable until `references/runtime-support.md` permits
the used features, live connector configuration is complete, and the relevant
online checks have actually succeeded.

## Orchestrate Online Only When Available

Attempt online work only when the user requests it and the environment exposes
authoritative Tapstate online-control capabilities. Discover the available
capabilities at runtime; do not assume an MCP server name, tool name, transport,
URL, or hosting model.

The exposed MCP tool inventory is the availability probe. A direct MCP call that
returns a transport error is the only basis for reporting that the Server is
unreachable. If a required tool is listed, invoke it directly and preserve its
structured result or error. If the tool is absent, report the missing MCP
capability, not a guessed Server outage.

- **Complete batch:** When creating a complete new graph or using a server
  confirmed to lack stored resolution, use the complete authorized YAML batch
  in `artifact_validate` and `artifact_apply`. Omit `resolveStored`. Draft new
  configured Sources through `source_draft` and validate the local closure
  before the online calls.
- **Saved Sources:** When the user supplies already saved Source IDs, use
  them in the Pipeline and submit only the Pipeline if it is the only draft
  being created. Check that the exposed `artifact_validate` and, for apply,
  `artifact_apply` schemas accept `resolveStored`. On a server that is not
  confirmed to lack it, make the first Pipeline validation call with
  `resolveStored: true`. Use this read-only call to confirm the connected
  server can accept and resolve the actual draft. On `valid: true`, apply
  the same drafts and `resolveStored: true` if the user requested creation.
  See `references/runtime-support.md` for mixed client/server versions and
  failure handling.

`source_draft`, `artifact_validate`, and `pipeline_preview` do not persist
artifacts or write to targets. `connection_discover_schema` and
`source_discover_schema` persist only the latest observed source model;
`artifact_apply` persists the requested drafts. Report the result of each
completed step and stop on authoritative coded errors without masking them.
Start and observe only when the user asks to run. If a required capability is
missing, stop after the validated offline draft, report which step is blocked
and which local checks ran, and do not describe apply, start, or observation as
completed.

### Inspect, Manage, And Discover Applied Sources

MCP exposes unified Source management and discovery tools across local stdio,
On-Prem remote Streamable HTTP `/mcp`, and Tapstate Cloud MCP:

- **`source_get`** (read-only): reads an applied Source by `id` as a
  secret-redacted view (`configuredSecrets` field names only plus
  `contentHash`); `source_list` returns config-free summaries. Raw secrets are
  never returned.
- **`source_create` and `source_update`** (write-scoped): create or update a
  Source directly with Web-form-equivalent parameters (`id`, `connector`, and
  `config` matching `connector_get`, including user-supplied credentials, plus
  optional `mode` `snapshot`|`cdc`|`stream`|`file`|`api`, `metadata`, `tables`,
  `options`, `srs`, `execution`, `experimental`, and `clearSecrets`).
  `source_update` requires `expectedContentHash` (from `source_get`,
  `source_create`, or `artifact_get`); omitting `config` keeps stored config
  and secrets when `connector` is unchanged, changing `connector` requires
  supplying `config`, and supplying `config` with the same `connector` preserves
  omitted secret fields unless listed in `clearSecrets`.
- **`source_delete`** (write-scoped): permanently deletes an applied Source by
  required `id` and `expectedContentHash` (from `source_get`, `source_create`,
  `source_update`, or `artifact_get`), returning
  `{"deleted": true, "id": "<id>", "kind": "source", "expectedContentHash": "<hash>"}`.
  Enforces optimistic CAS (`412` stale hash, `428` missing or malformed hash),
  refuses Sources still referenced by a Pipeline (`409 source.in-use`), and
  refuses the managed default store (`400`).
- **`source_schema`** (read-only): reads the discovered table and column schema
  for an applied Source by `id`. Call it before drafting Pipeline table
  selections, transforms, or match keys so field names are grounded in the
  discovered model.
- **`source_discover_schema`** (write-scoped): triggers server-side schema
  discovery by `id` using the Source's stored encrypted configuration, updating
  the server's observed source model without requiring raw credentials to be
  re-sent.
- When a Source is already configured on the server (including Sources created
  in the On-Prem Web Console or via `source_create`), do not ask for its
  password again: read it with `source_get` or `artifact_get` (which omits
  `source.config`) and either reference its saved `id` with `resolveStored: true`
  when supported or supply a config-omitted partial Source draft in
  `artifact_apply` so the server preserves its encrypted connection settings.

### Preview Source Data And Pipeline Transformations Without Target Writes

Use read-only preview tools to ground transform logic in live data before
applying or starting a Pipeline, without writing to any target:

- **Raw Source or Target data preview (`data_browser_collections`,
  `data_browser_find`, `data_browser_stats`, read-only):** inspect available
  collections, bounded sample documents, and collection statistics on a Source
  or Target to confirm real field names, value types, and key shapes. Keep
  queries small and bounded.
- **Pipeline transformation preview (`pipeline_preview`, read-only):** runs a
  bounded, no-write preview of Pipeline transformations across local
  `tapstate mcp` stdio, On-Prem remote Streamable HTTP `/mcp`, and Tapstate
  Cloud MCP without mutating artifacts, writing to targets, or disclosing
  credentials.
  - Required input: `pipelineId` (the Pipeline id to preview).
  - Optional inputs: `outputId` (target view or sync output id; required only
    when the Pipeline defines multiple previewable outputs), `rootLimit`
    (integer `1`-`100`, default `100`; prefer `5`-`20` for concise previews),
    `sampleId` (string up to 128 chars to reuse sampled input rows across
    repeated preview iterations), `drafts` (up to 256 uncommitted `tapstate/v1`
    YAML workspace drafts `{source?, content, expectedContentHash?}`), and
    `draftModel` (`{nodeId, revision, candidate?}`).
  - Omit `drafts` (or pass empty) to preview an already-applied Pipeline using
    its stored definition and Sources. Pass uncommitted workspace YAML in
    `drafts` to preview edits before `artifact_apply`, keeping `source.config`
    omitted on partial drafts for stored Console Sources.
  - A successful response returns `status` (`"completed"`), `pipelineId`,
    `rowCount`, per-step `steps` traces (`nodeId`, `inputRows`, `outputRows`,
    `samples`), and emitted `result` (`format`, `documents`, `logicalDocuments`,
    `complete`, `rowCount`, `rootRows`, `truncated`, optional `models`),
    `sample` statistics, `outputId`, `outputKind` (`"view"` or `"sync"`), and
    `identities`. Failures return a coded error without writing to any target.
  - Treat `pipeline_preview` as a bounded, best-effort transformation sample: it
    does not apply the workspace, start the Pipeline, or prove sustained target
    writes or CDC recovery behavior.

### On-Prem Remote HTTP MCP And Local Stdio Transport

On-Prem Tapstate servers support direct remote Streamable HTTP connections at
`http(s)://<server-origin>/mcp` authenticated with revocable Bearer machine
tokens (managed in the On-Prem Web Console `Connect MCP` dialog):

- Direct HTTP `/mcp` requires no local Tapstate CLI, JVM, or stdio sidecar.
- Remote HTTP `/mcp` intentionally performs no server-side `${ENV_VAR}`
  expansion (including in `source_create`, `source_update`, `connection_test`,
  and `drafts[].content` for `artifact_validate`, `artifact_apply`, and
  `pipeline_preview`), so server environment variables are never exposed to
  remote callers. Pass user-supplied values directly in `source_create` /
  `source_update` (secrets are encrypted server-side and redacted in responses)
  or reference Sources already stored in the On-Prem Web Console by `id` via
  `source_get`, `source_discover_schema`, `source_schema`, `artifact_get`,
  `pipeline_preview`, and config-omitted partial Source drafts rather than
  sending `${ENV_VAR}` placeholders over HTTP `/mcp`.
- Read-only tokens only expose read tools in `tools/list` (including
  `source_list`, `source_get`, `source_schema`, `connection_test_result`,
  `data_browser_collections`, `data_browser_find`, `data_browser_stats`, and
  `pipeline_preview`); write operations such as `source_create`,
  `source_update`, `source_delete`, `connection_test`,
  `source_discover_schema`, `artifact_apply`, `artifact_delete`,
  `pipeline_delete`, `pipeline_draft_delete`, and Pipeline lifecycle controls
  (`pipeline_start`, `pipeline_stop`, `pipeline_pause`, `pipeline_resume`)
  require a read-and-write token (and are omitted from `tools/list` and refused
  with `403 insufficient_scope` on read-only tokens and Cloud `workload:read`
  grants). Raw `artifact_*` tools remain On-Prem-only, while `source_delete`,
  `pipeline_delete`, `pipeline_draft_delete`, and Pipeline lifecycle tools are
  exposed uniformly across local stdio (`--allow-write`), On-Prem HTTP `/mcp`
  (write tokens), and Cloud Hosted MCP (`workload:write`).
- Local `tapstate mcp` stdio remains supported whenever the user needs local
  shell `${ENV_VAR}` expansion in `.tap.yml` Source files or local CLI
  workflows.

## Change Or Remove An Already-Applied Resource

Every sequence above creates resources. A resource that has already been applied
differs in one way that governs each step here: the stored version can have moved
since this session last read it, and whoever moved it is not in this
conversation. Editing and removal therefore both name the version they act on.

Availability is judged exactly as for any other online capability, from the
current session's exposed MCP tool inventory. When `artifact_get` or
`artifact_delete` is absent, report the missing capability and stop; never
describe an edit or a removal as attempted.

`artifact_get` takes an `id` and returns that resource's canonical YAML together
with the `contentHash` of exactly those bytes. That hash is the only supported
precondition value. Never compute one locally, carry one over from an earlier
session, or reuse one across resources. The two sequences are:

- edit: `artifact_get -> author -> validate -> artifact_validate -> artifact_apply`
- removal: `artifact_get -> artifact_delete`

Three rules govern them:

1. **Changing a resource that already exists requires `expectedContentHash` on
   that resource's draft**, set to the `contentHash` returned by the
   `artifact_get` just made on it. An apply without it overwrites whatever is
   stored, whoever wrote it and whenever. A draft for a resource that does not
   exist yet carries no precondition. Carrying one on an unchanged draft of the
   same closure is also correct: if that resource has moved, refusing the batch
   is the check working rather than a malfunction.
2. **`artifact_delete` requires `expectedContentHash`.** It is a required
   argument, not an optional one. The removal is permanent and leaves no
   tombstone, and the only way back is applying the resource again.
3. **Never answer `artifact.version-conflict` by dropping the precondition and
   retrying.** That code means the stored version moved after this session read
   it. An apply without the check would then overwrite precisely the change
   somebody else had just made, leaving nothing behind to say it ever existed.
   Call `artifact_get` again, redo the intended change on the version it
   returns, and send that version's hash. If the change cannot be re-expressed
   on the new version, stop and report the conflict.

### Report A Refused Change Or Removal

Stop on each code below without masking it, exactly as for any other
authoritative coded error. Each one names a next step that belongs to the user.

- **`artifact.in-use`**: another resource still references this id. Read the
  `referrers` parameter and report which resources they are. Do not remove a
  referrer to clear the way; which of the two to keep is the user's decision.
- **`artifact.pipeline-not-stopped`**: the id is a pipeline that is running or
  is about to. Read `actual` and `desired` and report both. Do not issue a stop
  as part of the removal; stopping a pipeline carries its own consequences and
  is the user's decision.
- **`artifact.not-found`**: the id is not stored. Report that the target no
  longer exists and stop. Never rewrite a precondition-bearing apply into one
  without a precondition and send it again. The first request means change the
  resource that is there, the rewritten one means create this resource, and an
  author who asked for an edit is never told it became a creation.

The last of those and rule 3 are one mistake wearing two faces: answering a
failed precondition by removing the precondition. The codes differ only in what
became of the resource meanwhile, `artifact.version-conflict` meaning somebody
changed it and `artifact.not-found` meaning somebody removed it. Neither is
repaired by retrying without the check.

### Typed Delete Tools Across On-Prem And Cloud MCP

Alongside On-Prem-only `artifact_delete`, write-scoped MCP sessions across
local `tapstate mcp --allow-write` stdio, On-Prem remote Streamable HTTP
`/mcp`, and Tapstate Cloud Hosted MCP (`workload:write`) expose typed delete
tools (strictly omitted from read-only `tools/list` and refused with
`403 insufficient_scope` on read-only grants). When `artifact_delete` is not
exposed (such as on Cloud Hosted MCP), use the matching typed delete tool with
its required precondition:

- **`source_delete`**: required `id` (string) and `expectedContentHash` (string,
  from `source_get`, `source_create`, `source_update`, or `artifact_get`).
  Returns `{"deleted": true, "id": "<id>", "kind": "source",
  "expectedContentHash": "<hash>"}`. Guards: stale hash (`412`), missing or
  malformed hash (`428`), referenced by any Pipeline (`409 source.in-use`), and
  managed default store (`400`).
- **`pipeline_delete`**: required `id` (string) and `expectedContentHash`
  (string, from `pipeline_get`, `pipeline_list`, or `artifact_get`); optional
  `expectedDraftRevision` (integer `>= 1`; omit or pass `null` only when no
  authoring draft exists). Returns `{"deleted": true, "id": "<id>",
  "kind": "pipeline", "expectedContentHash": "<hash>", "draftDeleted": <bool>,
  "expectedDraftRevision": <int, present when draftDeleted is true>}`. Guards:
  Pipeline must be stopped (`409`), unreferenced (`409`), matching artifact hash
  (`412`), and matching draft existence/revision (`412` if an authoring draft
  exists when `expectedDraftRevision` is omitted or `null`).
- **`pipeline_draft_delete`**: required `pipelineId` (string) and
  `expectedRevision` (integer `>= 1`, from `pipeline_draft_get`). Returns
  `{"deleted": true, "pipelineId": "<pipelineId>", "kind": "pipeline-draft",
  "expectedRevision": <int>}`. Discards only the authoring draft, leaving any
  published Pipeline artifact intact; guards against stale revisions (`412`) and
  missing drafts (`404`).

Apply the same safety discipline as `artifact_delete`: confirm permanent
removals with the user, never drop `expectedContentHash` or `expectedRevision`
to bypass a conflict, never delete a referencing Pipeline to clear a Source
conflict, and never silently stop a running Pipeline as part of deletion.

### Control Pipeline Lifecycle Over MCP

Local `tapstate mcp --allow-write` stdio, On-Prem remote Streamable HTTP `/mcp`
(write tokens), and Tapstate Cloud Hosted MCP (`workload:write`) expose the same
four write-scoped Pipeline lifecycle tools (omitted from read-only `tools/list`
and refused with `403 insufficient_scope` on read-only grants):

- **`pipeline_start`**: required `id` (string); optional `decisions`
  (`[{finding, action}]`) and `expectedContentHash` (required when `decisions`
  is non-empty, taken from `startChecks.contentHash`). On `NEEDS_CONFIRMATION`
  (`409`), relay the returned `startChecks` report to the user and retry only
  with their explicit `decisions` and `expectedContentHash`.
- **`pipeline_stop`**: required `id` (string) and explicit required `purgeState`
  (boolean, no default: `false` keeps resume positions and operator state;
  `true` clears them). Always confirm `purgeState` with the user.
- **`pipeline_pause`**: required `id` (string) -- holds the Pipeline without
  clearing state.
- **`pipeline_resume`**: required `id` (string) -- resumes a paused Pipeline
  from its held position.
