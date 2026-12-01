# CAD-2009: Public confirmation event for move-group-cases (trimmed payload)

## Problem

Case-management needs a reliable signal for when to display the confirmation
page after a `progression.move-group-cases` command (CAD-1863) succeeds.

A public event already exists and already does most of this:
`public.progression.group-created-from-moved-cases`, published by
`GroupCreatedFromMovedCasesProcessor` as the first thing it does on receipt
of the private `progression.event.group-created-from-moved-cases` event.
Today it republishes that private event's payload unchanged — `groupId`,
`caseIds`, and a full `leadCase` (`ProsecutionCase` POJO). That shape was
never reviewed against what a confirmation-page consumer actually needs: it
hands the FE an entire prosecution case (offences, defence orgs, etc.) to
parse just to show a group id, a lead case id, and a defendant name.

CAD-2009 is not "build a new event" — it's narrowing the payload of the one
that already ships, to exactly what a confirmation page needs.

## Jira

CAD-2009 — follow-on to CAD-1863 (move-group-cases)

## Scope

Backend only, in `cpp-context-progression`. Amends the payload of
`public.progression.group-created-from-moved-cases`.

Trimmed payload:

```json
{
  "groupId": "uuid",
  "leadCaseId": "uuid",
  "leadDefendantName": "string",
  "caseIds": ["uuid", "..."]
}
```

Timing is unchanged — publishing immediately on receipt of the private event
already satisfies "confirm once the group split has happened." See
design.md for why no new orchestration is needed for that scope.

## Non-goals

- No change to *when* this event fires. Two broader timing options were
  explored and explicitly deferred:
  - Gating on civil-fee cloning — unnecessary: fee cloning runs later in the
    same command-handler transaction as the group split, so by the time any
    subscriber can see the private event, fee cloning has already committed
    too (see design.md).
  - Gating on hearing-mirroring completion — would require new
    process-manager-style orchestration (pending-confirmation state plus a
    new listener reacting to `ProsecutionCaseDefendantListingStatusChangedV2`
    for the newly-created hearing). Out of scope here; flagged as a
    candidate follow-up ticket if the FE's actual need turns out to be
    "the entire operation including the new hearing," not just "the group
    split."
- No change to the private `progression.event.group-created-from-moved-cases`
  event or its schema — only the public republish changes.
- No change to `public.progression.case-removed-from-hearing` (the
  hearing-detachment event raised later in the same processor) — unrelated
  to this confirmation payload.

## Approach

1. In `GroupCreatedFromMovedCasesProcessor.processEvent(...)`, stop
   republishing `event.payloadAsJsonObject()` unchanged. Build a new, trimmed
   JSON payload: `groupId`, `leadCaseId` (already computed today as a local
   variable and then discarded), `leadDefendantName` (derived from the lead
   case's first defendant, reusing the person/legal-entity fallback already
   implemented in `BulkCivilCaseSummonsNotificationService.getLeadDefendantName`),
   and `caseIds`.
2. Update `public.progression.group-created-from-moved-cases.json`: remove
   `leadCase`, add `leadCaseId` (uuid) and `leadDefendantName` (string),
   update `required`.
3. Extract the person/legal-entity name-fallback logic out of
   `BulkCivilCaseSummonsNotificationService` into something both it and
   `GroupCreatedFromMovedCasesProcessor` can call, rather than duplicating it
   (both already live in `progression-event-processor`).

## Open Questions — Decisions Needed

1. **Breaking-change risk — RESOLVED: no consumers.** Confirmed: `leadCase`
   (full `ProsecutionCase`) is not consumed by case-management or anything
   else today. This event only landed a few commits back on
   `team/civil-bulk`, ahead of any FE integration. The payload trim is a
   free change — no coordinated cutover needed.
2. **Scope of "confirmation" — RESOLVED: confirmed with the FE team.**
   CAD-2009 scopes "finished successfully" to mean "the group split
   committed" (old group shrunk, new group created, civil fees cloned — all
   one transaction; see design.md), **not** "the hearing has been mirrored
   for the new group." The FE team has confirmed this is sufficient for the
   confirmation page — it does not need to wait on or reflect
   hearing/listing state. The hearing-mirroring-gated variant explored
   earlier remains a candidate follow-up ticket only if that changes.

## Spec

[group-move-confirmation-event](../../specs/group-move-confirmation-event/spec.md)

## Dependencies

- Depends on CAD-1863 (move-group-cases), already shipped.
- Downstream: case-management/FE must subscribe to
  `public.progression.group-created-from-moved-cases` and key its
  confirmation page off `groupId`/`leadCaseId`/`leadDefendantName`/`caseIds`.
  Tracked separately, not part of this backend change.
