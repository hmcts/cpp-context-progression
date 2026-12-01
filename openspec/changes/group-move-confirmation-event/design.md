# Design: CAD-2009 — Public confirmation event payload

## Context

CAD-1863 (move-group-cases) already ships a public confirmation event,
`public.progression.group-created-from-moved-cases`, published by
`GroupCreatedFromMovedCasesProcessor` as the first thing it does on receipt
of the private `progression.event.group-created-from-moved-cases` event —
before it goes on to detach the moved cases from their old hearing and
mirror a new hearing for the new group. Today it republishes the private
event's payload unchanged: `groupId`, `caseIds`, and a full `leadCase`
(`ProsecutionCase` POJO).

This change narrows that payload for FE consumption, and documents,
deliberately, why the existing *timing* (fire on receipt of the private
event, before hearing mirroring) already satisfies "after the group split
happened" — so no new orchestration is needed for that scope.

## Why "after group split happened" needs no new orchestration

`MoveGroupCasesHandler.handle(...)` is a single command-handler method,
invoked once per `move-group-cases` command, wrapped in one
container-managed transaction:

```
MoveGroupCasesHandler (one method call, one transaction)
 ├─ update each moved case's own group association   (CaseAggregate events)
 ├─ reassign old group's new master, if needed
 ├─ oldGroupAggregate.moveCasesToNewGroup(...)        — old group shrinks
 ├─ newGroupAggregate.createGroupFromMovedCases(...)  — new group created
 │        raises private progression.event.group-created-from-moved-cases
 ├─ civil fee cloning                 } still inside the SAME method,
 └─ fee reassignment to moved cases   } the SAME transaction
 ──────────────────────── commit ────────────────────────
                        (only now dispatched to JMS)
                              ▼
         GroupCreatedFromMovedCasesProcessor.processEvent(...)
          └─ publish PUBLIC confirmation   ◄── already fires here
```

Event-sourcing frameworks of this shape don't let a subscriber see an event
until the transaction that raised it commits. Fee cloning runs *after* the
new-group event is appended, but in the same method and the same
transaction — so either both commit, or neither does. By the time any
subscriber (including this processor) is allowed to see
`group-created-from-moved-cases`, fee cloning has already succeeded too.
There is no interleaving where the group split committed but fee cloning
failed independently.

**Conclusion: today's publish point already matches "after group split
happened," including fee cloning. No change to *when* this fires — only to
*what* is published.**

## What's explicitly NOT covered by this scope

Hearing mirroring for the new group is a *separate*, later, async step — the
same processor sends `progression.command.update-defendant-listing-status`
as a fire-and-forget command *after* publishing the confirmation. If
"finished successfully" needs to include "the new hearing exists and is
listed," that requires bridging two more async hops (a separate command
handler, then a separate viewstore-writing listener) and correlating the
eventual `ProsecutionCaseDefendantListingStatusChangedV2` event for the
newly-generated hearing id back to this specific move — effectively a small
process-manager:

```
... GroupCreatedFromMovedCasesProcessor sends update-defendant-listing-status command
                              │ (async)
                              ▼
            UpdateDefendantListingStatusHandler
             └─ raises ProsecutionCaseDefendantListingStatusChangedV2 { hearing.id }
                              │ (async)
                              ▼
     [would need] a listener keyed on hearing.id, matching against
     pending-confirmation state recorded when the command was sent,
     before it could publish a "fully finished" confirmation.
```

Deliberately out of scope for CAD-2009 (see proposal.md Open Question 2).
Revisit only if the FE confirms it needs hearing/listing state reflected
before showing its confirmation page.

## Payload field mapping

| Field | Source | Notes |
|---|---|---|
| `groupId` | `GroupCreatedFromMovedCases.getGroupId()` | unchanged, passthrough |
| `leadCaseId` | `GroupCreatedFromMovedCases.getLeadCase().getId()` | already computed today as a local variable (`leadCaseId`) in `processEvent(...)`, just needs to be put on the outgoing payload instead of discarded |
| `leadDefendantName` | `GroupCreatedFromMovedCases.getLeadCase().getDefendants().get(0)` | same person-vs-legal-entity fallback as `BulkCivilCaseSummonsNotificationService.getLeadDefendantName(Defendant)` (progression-event-processor, `processor/summons` package) — extract to a shared helper rather than duplicate |
| `caseIds` | `GroupCreatedFromMovedCases.getCaseIds()` | unchanged, passthrough |
| ~~`leadCase`~~ | — | dropped entirely; FE no longer receives the full `ProsecutionCase` |

## Risk: backward compatibility — RESOLVED

This is a payload-shape change to an event that's already merged (CAD-1863,
currently on `team/civil-bulk`). Confirmed: nothing consumes `leadCase` in
its current full-object form — the event landed ahead of any FE
integration. No version bump or coordinated cutover needed; this is a
straightforward schema change.
