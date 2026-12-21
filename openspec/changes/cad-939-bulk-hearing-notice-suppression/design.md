# Design: per-case hearing notice suppression for bulk civil cases

## Current shape (before)

```
HearingConfirmedEventProcessor ──► if sendNotificationToParties && !isBulkCivilCase(hearing)   ← hearing-wide (CAD-1269)
HearingUpdatedEventProcessor   ──► if sendNotificationToParties && isNotificationAllocationFieldUpdated
ListHearingRequestedProcessor  ──► if sendNotificationToParties
RelatedHearingEventProcessor   ──► if sendNotificationToParties
        │
        ▼
HearingNotificationHelper.sendHearingNotificationsToRelevantParties(envelope, inputData)
  reload each caseId from the viewstore (progression.query.prosecutioncase)
  hearing-wide ex-parte check (defendant copy only)
  for each case → for each requested defendant:
      defendant copy: generate, add court document, send (email / letter)
      prosecutor copy: generate, add court document, send
```

`isBulkCivilCase(ConfirmedHearing)` was `isGroupProceedings && any case isCivil`.
A hearing keeps `isGroupProceedings = true` after a case is extracted from the
bulk (the extracted case stays on the same hearing), and a next hearing created on
adjournment inherits the flag from its source hearing
(`HearingToHearingListingNeedsTransformer.createHearingListingNeeds`). A hearing-wide
check therefore cannot satisfy AC7/AC8.

## Change

1. `HearingNotificationHelper`: in the per-case loop, skip a case when
   `isBulkCivilCase(prosecutionCase)` is true, where
   `isBulkCivilCase = isCivil && (isGroupMaster || isGroupMember)`.
   For a skipped case nothing happens: no document generated, no court document
   added, no notification sent, no prosecutor lookup. Other cases on the same
   hearing are unaffected.
2. `HearingConfirmedEventProcessor`: narrow CAD-1269's hearing-wide gate rather than
   remove it. `isBulkCivilHearing` = `isGroupProceedings` and **every** confirmed case is
   a bulk civil case (from the flags on `ConfirmedProsecutionCase`). Such a hearing is
   still stopped before any lookup, with the CAD-1269 log line. A group-proceeding
   hearing that also holds an extracted case is no longer stopped; it goes to the helper,
   which skips the bulk civil cases. The summons exemption (`isBulkCase`) stays.
3. `HearingNotificationHelper`: a bulk civil case is not subject to the ex-parte rule.
   The hearing-wide ex-parte check (cases on the hearing, and cases linked to an
   application on the hearing) now counts only cases that are **not** bulk civil cases
   (`isExParteRuleCase = !isBulkCivilCase && isExParteCivilCase`). So an ex-parte bulk
   case no longer withholds the defendant copy of another case on the hearing, such as
   a case extracted from the bulk. A case extracted from the bulk is a single civil case
   again: its own ex-parte offences still count, and its defendant copy is then
   generated and filed but not sent, as for any ex-parte civil case.

```
HearingConfirmedEventProcessor
  if isBulkCivilHearing(hearing)      → no notice (CAD-1269 fast path)
  else if sendNotificationToParties   → HearingNotificationHelper (per-case skip, CAD-939)
```

## Why the flags are reliable

The helper reloads each case from the viewstore. Extraction
(`progression.command.remove-case-from-group-cases`) raises
`progression.event.case-group-info-updated` with both flags false, and
`CaseGroupInfoUpdatedEventListener` saves the updated case payload, so an
extracted case is seen as a single case once that event is processed.

## Open points

- **Ex-parte combined with bulk (decided).** Bulk civil cases are excluded from the
  ex-parte rule; extracted cases keep it (Change 3).
- **Ordering after extraction.** If a hearing change is processed before the
  extraction's `case-group-info-updated` reaches the viewstore, the extracted case
  is still treated as bulk. The window is narrow; there is no retry.
- **No record of suppression** other than an INFO log line (no court document,
  no event). Whether a suppressed notice should still be filed to case materials
  (as the ex-parte rule does) is not specified by the ticket.
