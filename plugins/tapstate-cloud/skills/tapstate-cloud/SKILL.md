---
name: tapstate-cloud
description: >-
  Work with a hosted Tapstate Cloud Cluster over OAuth 2.1 MCP: inspect Sources,
  connection profiles, Pipelines, and Pipeline drafts; create or update
  profile-backed snapshot Sources; and draft, preview, and publish Pipelines for
  Console review. Use when the user asks to connect to Tapstate Cloud, inspect a
  Cloud Cluster, manage Cloud snapshot Sources, or author and publish Cloud
  Pipelines over MCP.
---

# Tapstate Cloud

Operate a hosted Tapstate Cloud Cluster through the session's MCP tools. Ground
every claim about Cluster state in a tool result from this session.

Stay read-only until the user asks to create, update, or publish a resource.

## 1. Connection, OAuth Scope, and Tool Discovery

This plugin connects to `https://cloud.tapstate.com/mcp` using OAuth 2.1. Do not
ask the user for manual API keys, bearer tokens, or passwords.

Each OAuth grant is bound to a single selected Cluster and one scope level:

- `workload:read` for inspecting Sources, profiles, Pipelines, and drafts.
- `workload:read workload:write` for authoring Sources and Pipeline drafts and
  publishing drafts. Write access requires an Organization owner or admin role
  and explicit consent during OAuth authorization.

Always inspect the session's exposed MCP tool inventory first. Do not invent
tool names or assume a fixed server name or tool prefix.

- **No Tapstate Cloud tools are exposed:** tell the user that the
  `tapstate-cloud` MCP server (`https://cloud.tapstate.com/mcp`) is not
  connected in this session, and stop instead of guessing Cluster state.
- **Write call denied on a read-only grant:** explain that the current OAuth
  session only holds `workload:read` and that write operations require an
  Organization owner or admin to re-authorize with `workload:write` consent.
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

## 3. Inspect Cluster Inventory (Read-Only)

Use the read tools exposed in the session to inspect the bound Cluster before
proposing changes:

- `source_list` and `source_get` for configured Sources.
- `source_profile_list` for approved snapshot connection profiles available to
  MCP authoring.
- `pipeline_list` and `pipeline_get` for published Pipelines.
- `pipeline_draft_list` and `pipeline_draft_get` for unpublished Pipeline
  drafts and their current revisions.

Report exact resource IDs, statuses, and revisions from the tool responses.

## 4. Author Snapshot Sources (`workload:write`)

When the user asks to add or adjust a snapshot Source in Tapstate Cloud:

1. Call `source_profile_list` to discover approved snapshot connection profiles.
2. Call `source_create` using an approved profile from `source_profile_list`.
3. To modify safe fields or table selectors on an existing Source, read the
   current Source with `source_get` first, then call `source_update` with its
   `expectedContentHash` for optimistic compare-and-swap (CAS).
4. If `source_update` reports a content-hash conflict, re-read the Source with
   `source_get`, review the concurrent change with the user, and retry with the
   fresh `expectedContentHash`. Never drop `expectedContentHash` to force an
   overwrite.

Never invent, ask for, or pass raw database credentials, passwords, secret keys,
or custom connection strings over MCP. If the user needs a custom connection or
credential configuration outside approved profiles, direct them to configure the
Source in the Cluster Console.

## 5. Draft, Preview, and Publish Pipelines (`workload:write`)

Cloud Pipeline authoring is draft-first. Follow this sequence:

1. **Create or update a draft:**
   - Use `pipeline_draft_create` to start a new Pipeline draft.
   - Use `pipeline_draft_replace` to update an existing draft, always passing
     `expectedRevision` from `pipeline_draft_get` (or the prior draft response)
     for optimistic CAS.
   - On a revision conflict, re-read the draft with `pipeline_draft_get` and
     reconcile rather than overwriting concurrent edits made in the Cluster
     Console.
2. **Validate and compile before publishing:**
   - Call `pipeline_draft_preview` on the draft to validate and compile it.
   - If preview reports errors or diagnostics, fix the draft and preview again
     until validation succeeds.
3. **Publish an explicit reviewed revision:**
   - Confirm the target draft and reviewed revision with the user, then call
     `pipeline_draft_publish` for that explicit revision.

## 6. Human Review Handoff in the Cluster Console

First published Pipelines land in a stopped state and return a `consoleUrl`.

- Share that exact `consoleUrl` with the user so they can review the published
  Pipeline and start it in the Cluster Console.
- Keep drafted, previewed, published, and running distinct: publishing a draft
  does not start the Pipeline, so never claim it is running or delivering data.
