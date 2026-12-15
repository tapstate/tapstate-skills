# Authoring Patterns

Apply these patterns after reading `resource-model.md`. Read
`pipeline-semantics.md` for a field's meaning and `runtime-support.md` before
describing a workspace as executable.

## Contents

- Create a workspace
- Modify safely
- Repair a workspace
- Select a pattern
- Interpret validation honestly

## Create a workspace

1. Capture the intended source connector, read mode, Pipeline table set,
   transforms, output connector, and delivery surface. Treat the Source as a
   reusable connection and capture a separate Source-level table restriction
   only if the user explicitly requests one.
2. Resolve and verify the requested Tapstate workspace before any file or MCP
   operation. If the path cannot be verified, ask for it rather than probing the
   agent's current directory or an installed Skill directory. Then create kind
   directories under it as resources are added. Place each new Source in
   `<workspace-root>/source/<id>.tap.yml` and the Pipeline in
   `<workspace-root>/pipeline/<id>.tap.yml`. Use the equivalent kind directory
   for reusable Transform, View, and Serve resources. These are workspace
   directories initialized by Tapstate authoring, never paths relative to the
   installed Skill.
3. Use the saved IDs for connections the user wants to reuse. Author new read
   and target connection-supplier Sources only when the requested graph needs
   them.
4. When live MCP exposes `source_draft`, invoke it directly for each new Source
   with a known connector id and the user-supplied structured config. Write its
   canonical YAML response directly to the Source file before any other
   exploration. Do not create an empty Source first, and do not preflight with
   connector list or connector get.
5. Treat a coded `source_draft` contract error as a stop for that Source. Report
   its exact diagnostic and wait for corrected input instead of guessing keys,
   creating a config-free fallback, or moving into pipeline authoring.
6. Omit `source.config` only when that live contract is unavailable. Mark the
   resulting config-free draft as not runnable.
7. Create the Pipeline resource graph with explicit ids and `from` references.
   Put the tables to synchronize in the Pipeline wiring. Do not copy a
   Pipeline's table list into the Source unless the user said the Source itself
   must expose only that subset. If the Source has no `tables`, use the literal
   table names in the Pipeline's first upstream `from` (or an explicit regex
   when the user requested dynamic selection).
8. Choose only grammar-supported fields from `tapstate-v1.schema.json`.
9. Check the requested graph against `runtime-support.md`.
10. Use `tapstate validate path/to/workspace` when all references are available
    locally. For a Pipeline with server-only dependencies, check the draft
    against the schema and validate saved references online. When the user
    asks to run, use `connection_test` and `connection_discover_schema` for
    read Sources before artifact validation.
11. Follow the online handoff below for the selected batch. Fix validation
    diagnostics before applying.
12. For an online request, use the exposed MCP tool inventory as the capability
    probe. If a required tool is listed, call it directly; do not report an
    unreachable Server before that call. If it is absent, report the missing
    MCP capability rather than claiming a transport failure.
13. Report separately: offline validation, missing dynamic config, current
   runtime support, and online run state.

For a configured Source, the live draft response is the only starting document.
Use a CLI scaffold only for a config-free static resource and place its generated
file in the resource's kind directory before validation.

## Modify safely

Read the entire workspace before editing. Build a reference map for top-level
ids, Pipeline source ids, step ids, `from` tokens, use references, and serve
target sources.

- Preserve every existing `source.config` mapping byte-for-byte unless the user
  explicitly requests a connector configuration change.
- For a requested config replacement, require current MCP catalog metadata and
  obtain secret values from the user or a secret provider. When `source_draft`
  is available, use it to validate and render the replacement. Never infer a key
  or print a secret.
- Preserve unrelated YAML and metadata. Rename an id only after updating every
  reference to it.
- When inserting a transform, wire its `from` explicitly and update the next
  consumer if the new step is intended to replace an edge.
- Keep reusable bodies pure: change wiring at the Pipeline use site.
- Revalidate the whole workspace, not only the edited file.

If byte preservation of opaque config is important, avoid parse-and-reserialize
workflows that rewrite the source file. Patch only the intended YAML region.

## Repair a workspace

Repair in dependency order:

1. YAML shape and strict field names.
2. Top-level id uniqueness and the no-dot rule.
3. Missing source and reusable-definition references.
4. Pipeline-internal id collisions and `from` closure.
5. Source mode, SRS, schedule, and read-axis compatibility.
6. CEL syntax and result shape.
7. Runtime-support mismatch.

Do not remove an advanced construct merely because the preview runtime lacks
it. Keep a valid requested design and label its runtime status unless the user
asks for a preview-compatible rewrite.

## Select a pattern

### Straight CDC

Use one CDC source, a target connection supplier, and an inline `serve.sync`.
The `straight-cdc` asset is config-free and matches the current static topology,
but it still needs MCP-provided config and live connector checks before a run.

### Filter and map

Put filter before map when the predicate needs original field names. Use `$name`
for rename, `false` for drop, `=CEL` for computation, and an ordinary YAML value
for a literal. Remember that unlisted fields pass through; explicitly drop any
field that must not reach the sink.

The `filter-and-map` asset uses only string comparisons and string-producing CEL
to avoid the current numeric overload limitation.

### Nested documents

Model parent and child streams as aliases in `from`, select the parent with
`root.from`, and make each `embed.on` mapping point from child fields to parent
fields. Set `key` on the child. New arrays inherit that identity by default.
Preserve an existing explicit `arrayKey` when editing. Use `as: flat`
without `path` or `arrayKey` when one child row should contribute fields
directly to the parent. Flat accepts one-to-one and many-to-one relationships,
refuses one-to-many at runtime, and never resolves field collisions by
declaration order. Map child fields to disjoint public names before Nest and
drop internal join/key names after it. The `nested-document` asset combines an
array child with a many-to-one flat child.

### Destination matching

Start with a config-free example under `assets/examples/` and confirm its
assumptions against the user's discovered model before use.

- `match-filtered-orders` selects visible orders and requests target index
  creation with `create_match_index: true`. It assumes a complete non-null
  unique key on `(tenant_id, external_id)`. Map renames the second field to
  `order_no`. Keep both fields in that order for a proven unique key so two
  tenants can use the same number (a partial or reordered top-level scalar
  selection is accepted as a non-unique match key with plain upsert by `after`,
  whereas absent and container fields are rejected).
- `match-renamed-tables` assumes an `id` key on each input. The Map consumes
  `orders.id`. The live target uses `order_no` on `live_orders` and its
  default `id` on `live_customers`. The archive target overrides
  `archive_customers` and infers the key for `archive_orders`.
- `match-nested-orders` joins each item to its order by `order_id` against
  `root.key: [id]`, identifies each child row by the composite key
  `[order_id, line_no]` while omitting `arrayKey`, and matches the finished
  document by a distinct composite business key `[tenant_id, order_no]`
  (assuming `orders` has a complete non-null unique key on `(tenant_id,
  order_no)`). Compare the preserved explicit array identity in
  `nested-document`.

### Reusable logic

Promote repeated transform, view, or serve bodies to top-level resources. Keep
all upstream wiring at each use site. Use explicit ids when two instances of the
same definition appear in one Pipeline.

## Interpret validation honestly

`tapstate validate` success means the installed CLI accepted the workspace's
offline grammar, references, CEL compilation, and bundled capability checks. It
does not prove:

- that YAML is already in canonical serialized form;
- that omitted connector config exists or is correct;
- that credentials connect;
- that the server has the same connector catalog;
- that the preview runtime implements every accepted resource;
- that apply, start, status, metrics, logs, or stop succeeded.

Only report those later states after their own authoritative operation returns
success.

## Handoff to online control

For an online Pipeline using saved Source IDs, consult the stored-Source
capability check in `runtime-support.md`. When the Pipeline is the only new
draft, pass this request shape to `artifact_validate`, then to
`artifact_apply` after `valid: true` and with the user's authorization:

```json
{"drafts":[{"content":"<Pipeline YAML referencing the saved Source IDs>"}],"resolveStored":true}
```

For a complete new or legacy batch, validate and apply the same authorized
YAML closure with `resolveStored` omitted. Start only after a successful apply
and when the user asks to run.
