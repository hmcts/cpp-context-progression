# Spec: Group Move Confirmation Event

## Capability

When cases are split out of an existing civil case group into a brand-new
group (`progression.move-group-cases`), external consumers — specifically a
case-management UI — need a public signal that the split has completed
successfully, carrying enough identifying information to display a
confirmation page, without needing to fetch or parse a full
`ProsecutionCase`.

**Event**: `public.progression.group-created-from-moved-cases`
**Raised by**: `GroupCreatedFromMovedCasesProcessor`, on receipt of the
private `progression.event.group-created-from-moved-cases` event
**Schema**: `public.progression.group-created-from-moved-cases.json`

---

## Field Contract

| Field | Type | Nullable | Description |
|---|---|---|---|
| `groupId` | UUID | No | Identifier of the newly-created group |
| `leadCaseId` | UUID | No | Identifier of the new group's lead case |
| `leadDefendantName` | string | No | Display name of the lead case's first defendant — person's full name, or organisation name for a legal-entity defendant |
| `caseIds` | array of UUID | No | Every case moved into the new group |

---

## Timing contract

Raised once the group split has committed: the old group's membership has
shrunk, the new `GroupCaseAggregate` exists, and — by virtue of being in the
same originating transaction — civil fees have already been cloned onto the
new group.

**Does NOT wait for hearing mirroring.** The new group's hearing may still
be in the process of being created/listed when this event is raised.
Consumers must not infer hearing/listing state from this event.

---

## Acceptance Criteria

### AC1 — Successful move publishes the confirmation
**Given** a `move-group-cases` command that splits cases into a new group
**When** the command and its event-processor side-effects complete
**Then** `public.progression.group-created-from-moved-cases` is published
with `groupId`, `leadCaseId`, `leadDefendantName`, and `caseIds` populated

### AC2 — Lead defendant name for a person
**Given** the new group's lead case's first defendant is a person
**When** the confirmation event is built
**Then** `leadDefendantName` is that person's full name (same derivation as
`BulkCivilCaseSummonsNotificationService.getLeadDefendantName`)

### AC3 — Lead defendant name for a legal entity
**Given** the new group's lead case's first defendant is a legal entity
(organisation)
**When** the confirmation event is built
**Then** `leadDefendantName` is the organisation's name

### AC4 — No `leadCase` in the payload
**Given** any successful move
**When** the confirmation event is published
**Then** the payload does NOT contain a `leadCase` object — only
`leadCaseId`

### AC5 — Rejected move does not publish this event
**Given** a `move-group-cases` command that would leave the old group with
zero members
**When** the command is rejected
**Then** `public.progression.group-created-from-moved-cases` is NOT
published (only the existing rejection event is)

### AC6 — Fires before hearing mirroring
**Given** a successful move where the new group's lead case has a current
hearing to mirror
**When** the confirmation event is published
**Then** it is published before (or independent of) the hearing-mirroring
command being sent — consumers must not assume the new hearing already
exists at the moment they receive this event

---

## Related Changes

- [CAD-2009: Public confirmation event for move-group-cases](../changes/group-move-confirmation-event/proposal.md) — the change that implements this spec
- [CAD-1863: move-group-cases](../changes/move-group-cases/proposal.md) — the parent feature this confirmation event belongs to
- Downstream: case-management FE confirmation page, tracked separately
