# Tapstate Skills

Installable Agent Skills for authoring and operating Tapstate resources.

## Install

Install every Skill globally for agents that support global Skill installation:

```sh
npx --yes skills add tapstate/tapstate-skills -a claude-code codex cursor antigravity-cli -g -y
```

Install only the DSL authoring Skill globally:

```sh
npx --yes skills add tapstate/tapstate-skills --skill dsl-authoring -a claude-code codex cursor antigravity-cli -g -y
```

List the Skills that the installer can discover:

```sh
npx --yes skills add tapstate/tapstate-skills --list
```

The named agents use the shared `~/.agents/skills` global store. The explicit
agent list avoids installers that cannot install Skills globally, including
PromptScript. The `skills` command fetches this Git repository. This repository
is not an npm package and intentionally has no `package.json`. Git commits and
tags identify published revisions.

Start with `tapstate-getting-started`: with the agent connected to a Tapstate
server over MCP, ask "How do I work with Tapstate?". The Skill checks the
connection, explains what the server is running, shows a real document, and
offers next steps such as building a pipeline, which it hands to
`dsl-authoring`. It stays read-only until you pick a step.

The collection also includes `tapstate-cli-auth-compat`, which invokes the
versioned `tools/verify-cli-auth-compat.sh` script from a Tapstate checkout to
verify a legacy CLI against a candidate server. It does not bundle a second
copy of the verifier.

## Native plugin

Use the native marketplace when host-specific plugin updates are preferred:

```sh
# Claude Code: install, then `claude plugin update tapstate-skills`
/plugin marketplace add tapstate/tapstate-skills
/plugin install tapstate-skills@tapstate-skills

# Codex: install
codex plugin marketplace add tapstate/tapstate-skills
codex plugin add tapstate-skills@tapstate-skills

# Codex: refresh and reinstall after a marketplace release
codex plugin marketplace upgrade tapstate-skills
codex plugin add tapstate-skills@tapstate-skills
```

The Codex marketplace resolves the repository-native
`.agents/plugins/marketplace.json` entry and the root
`.codex-plugin/plugin.json` manifest. The plugin uses the repository's existing
`skills/` directory. Refresh to 1.1.12 using the commands above for the latest
`dsl-authoring` flows, including Tapstate 0.10.1 target matching,
`create_match_index`, and saved-Source reuse.

### Tapstate Cloud plugin

Install the separate `tapstate-cloud` plugin from the same marketplace to
connect to Tapstate Cloud over MCP:

```sh
# Claude Code: install, then `claude plugin update tapstate-cloud`
/plugin marketplace add tapstate/tapstate-skills
/plugin install tapstate-cloud@tapstate-skills

# Codex: install
codex plugin marketplace add tapstate/tapstate-skills
codex plugin add tapstate-cloud@tapstate-skills
```

`tapstate-cloud` lives under `plugins/tapstate-cloud/` and bundles the hosted
`https://cloud.tapstate.com/mcp` OAuth 2.1 MCP endpoint together with the
`tapstate-cloud` Skill covering read-only Cluster inventory, schemas,
connectors, data previews, and Pipeline observability alongside direct Source
authoring and deletion, connection testing, schema discovery, Pipeline draft
authoring and deletion, and Pipeline lifecycle control (`start`, `stop`,
`pause`, `resume`, and deletion). `tapstate-skills` stays local-only with no
bundled MCP server, so local users are never prompted for Tapstate Cloud login.

## DSL authoring boundary

`dsl-authoring` understands the complete `tapstate/v1` resource model. It can
draft, modify, explain, review, repair, and validate Sources, Pipelines,
Transforms, Views, and Serve resources, including references and data-flow
semantics.

Connector-specific members inside `source.config` are the only dynamic DSL
boundary. For a known connector, the Skill uses live MCP `source_draft` to
validate structured config and return canonical Source YAML without persisting an
artifact. The returned document is written to
`<workspace-root>/source/<id>.tap.yml`. This is a Tapstate workspace convention,
not an installed-Skill path or a repository-relative path. The first resource
creates its workspace and kind directory as needed, just as `tapstate new` does.
Only a later complete-workspace apply creates online artifacts. The Skill does
not infer configuration keys, defaults, or secret values from model memory or
examples. When editing an existing Source, it preserves `source.config` by
default. Replacing it requires explicit user intent and a current contract from
MCP.

Without MCP, the Skill can produce a config-free draft and validate its offline
DSL semantics. That draft is not runnable. Offline validation also does not
prove current runtime support, connector availability, credential validity, or
online Pipeline state.

For On-Prem deployments, servers also support direct remote Streamable HTTP
`/mcp` connections using revocable Bearer machine tokens (with no local CLI or
sidecar required and no server-side `${ENV_VAR}` expansion). Create or update
Sources directly with `source_create` / `source_update` (or reference Sources
configured in the On-Prem Web Console by `id`), delete Sources, Pipelines, or
authoring drafts with optimistic concurrency via `source_delete` /
`pipeline_delete` / `pipeline_draft_delete`, control Pipeline lifecycle via
`pipeline_start` / `pipeline_stop` / `pipeline_pause` / `pipeline_resume`,
refresh and inspect schemas via `source_discover_schema` and `source_schema`,
and run bounded no-write Pipeline transformation previews with
`pipeline_preview`; local `tapstate mcp` stdio remains supported for local
`${ENV_VAR}` workflows.

## Compatibility

[`upstream.lock`](upstream.lock) records the Tapstate commit, DSL version,
generated schema checksum, CLI version, and verified release-archive checksum
used to test the Skill. The vendored schema is copied byte-for-byte from that
Tapstate commit and remains the machine-readable grammar authority.

`tapstate-skills` 1.1.12 updates `dsl-authoring` to the Tapstate 0.10.1 schema
and runtime contract: optional `serve.sync[].create_match_index` (upsert-only),
open non-unique top-level scalar `match_fields` (plain upsert by `after`), and
proven-unique key changes split into `DELETE(old) + UPSERT(new)` through
standard connector writes, building on the 1.1.11 lifecycle controls
(`pipeline_start`, `pipeline_stop`, `pipeline_pause`, `pipeline_resume`) and
optimistic-concurrency deletion (`source_delete`, `pipeline_delete`,
`pipeline_draft_delete`, `artifact_delete`), while `tapstate-cloud` remains at
1.1.4. Use the native plugin refresh commands above to update an existing
installation. Both the published 0.10.1 CLI and the source build pinned in
`upstream.lock` print 0.10.1 and validate all six bundled examples, including
the three `match-*` examples and `create_match_index`. Older CLI releases such
as 0.9.0 reject `match_fields` and `create_match_index` with `TS0010002`.
Verify provenance before editing an existing Pipeline or interpreting an
unknown-field diagnostic.

The lock also records a second, independent Tapstate pin for the character check this
repository runs over its own tracked files and commit messages: that check and
the list of characters English typesetting here may use are both vendored
byte-for-byte from Tapstate, so one rule is spelled once rather than once per
repository. It is pinned separately because it moves for different reasons than
the schema does.

## Contributing

Keep all tracked files, comments, commit messages, and pull request text in
English with zero CJK characters. Never add connector configuration or secrets
to examples. Run the validation workflow locally where practical before opening
a pull request.
