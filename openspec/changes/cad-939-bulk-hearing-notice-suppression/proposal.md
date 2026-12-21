# Suppress hearing notices for bulk civil cases (CAD-939)

## Problem

Cases in a bulk civil case (a civil case group: `isCivil` with `isGroupMaster` /
`isGroupMember`) must not receive hearing notices: neither the defendant copy nor
the prosecutor copy. A case extracted from the bulk must behave as a single case
and be notified as normal, **including when it is still listed in the bulk hearing**.

Before this change, on `team/civil-bulk`:

- `HearingConfirmedEventProcessor` (from CAD-1269) suppressed the notice for the
  **whole hearing** when it was a group proceeding with any civil case. This also
  silenced cases extracted from the bulk that were still on that hearing, or that
  were adjourned to a next hearing (which inherits `isGroupProceedings`).
- `HearingUpdatedEventProcessor` (re-schedule), `ListHearingRequestedProcessor`
  (ad hoc hearing from Case at a Glance) and `RelatedHearingEventProcessor`
  (ad hoc case added to an existing hearing) had **no** bulk check, so bulk
  defendants and prosecutors were notified.

## Scope

Backend only, in `cpp-context-progression`, processor side. No contract, schema,
event or viewstore change.

CAD-1269's hearing-wide suppression is kept as a fast path: a confirmed hearing whose
cases are **all** bulk civil cases still gets no hearing notice, with no lookups. Every
other case is decided **per case** in `HearingNotificationHelper.sendHearingNotificationsToRelevantParties`,
which all four hearing-notice triggers already call:

| AC (CAD-939) | Trigger | Result |
|---|---|---|
| AC1 first listing / confirmation | `HearingConfirmedEventProcessor` | bulk civil cases skipped |
| AC2 re-schedule (allocate / re-allocate) | `HearingUpdatedEventProcessor` | bulk civil cases skipped |
| AC3 adjourned to a next hearing | `HearingConfirmedEventProcessor` (next hearing) | bulk civil cases skipped |
| AC4 ad hoc hearing from Case at a Glance | `ListHearingRequestedProcessor`, `RelatedHearingEventProcessor` | bulk civil cases skipped |
| AC5–AC9 extracted case (alone or in a mixed hearing) | all of the above | notified as a single case (its own ex-parte rule applies) |

## Non-goals

- **AC4 listing behaviour.** Listing every case of the bulk into a Case at a Glance
  ad hoc hearing, and marking that hearing `isGroupProceedings = true`, is not part
  of this change. It needs a change to the ad hoc listing request and belongs in a
  separate listing ticket. Notice suppression for such a hearing works without it.
- **Criminal group cases.** Suppression applies to civil group cases only, matching
  CAD-1269's NOW/EDT rule in `NowDocumentRequestHandler` (`isCivil` and a group flag,
  never the group flags alone).
- **NOWs and EDTs.** Already suppressed per case for bulk civil cases by CAD-1269
  (`NowDocumentRequestHandler`). Unchanged.
- **CAD-1269 behaviour.** An all-bulk civil hearing is still suppressed in
  `HearingConfirmedEventProcessor` exactly as before; its test is unchanged.
- **Summons preparation.** The bulk exemption in `HearingConfirmedEventProcessor`
  (`isBulkCase`) is unchanged.
- **Ex-parte civil suppression for other cases.** The hearing-wide ex-parte rule in
  `HearingNotificationHelper` is unchanged, except that a bulk civil case no longer
  counts towards it (see design.md, Change 3). A case extracted from the bulk is a
  single civil case and its own ex-parte offences still count.

## Spec

[bulk-hearing-notice-suppression](specs/spec.md)

## Dependencies

None. No UI change.
