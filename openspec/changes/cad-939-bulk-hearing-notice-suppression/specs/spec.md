# Spec: Bulk Civil Hearing Notice Suppression

Status: **Implemented on `dev/CAD-939`** (unit- and integration-tested, see tasks.md).

## Capability

When a hearing notice is due, cases that belong to a bulk civil case get no
hearing notice, while every other case on the same hearing (including a case
extracted from the bulk) is notified as normal.

**Applies to**: the new-hearing and amended-hearing notices sent by
`HearingNotificationHelper.sendHearingNotificationsToRelevantParties`, from
`HearingConfirmedEventProcessor`, `HearingUpdatedEventProcessor`,
`ListHearingRequestedProcessor` and `RelatedHearingEventProcessor`.

## Definitions

- **Bulk civil case**: a `ProsecutionCase` with `isCivil == true` and
  (`isGroupMaster == true` or `isGroupMember == true`), as read from the viewstore
  when the notice is processed.
- **Extracted case**: a case removed from its group; both group flags are false.

## Rules

1. The decision is made **per case**. The one hearing-level shortcut is CAD-1269's: a
   confirmed group-proceeding hearing whose cases are all bulk civil cases is stopped
   before any lookup (same outcome as deciding per case).
2. For a bulk civil case, no defendant copy and no prosecutor copy are generated,
   filed as a court document or sent.
3. For any other case, behaviour is unchanged (including the existing CPS and
   ex-parte rules).
4. A bulk civil case is not subject to the ex-parte rule: its ex-parte offences do not
   withhold the defendant copy of any other case on the hearing. A case extracted from
   the bulk is a single civil case, so its own ex-parte offences still apply.
5. A criminal group case (`isCivil` false) is not suppressed.
6. The user's "send notification to parties" choice still applies first: if it is
   false, nothing is sent for any case.

## Acceptance criteria

```
Scenario: bulk hearing listed or confirmed (AC1)
  Given a hearing whose cases are all bulk civil cases
  And notification to parties is requested
  When the hearing is confirmed
  Then no hearing notice is generated or sent to any defendant or prosecutor

Scenario: bulk hearing re-scheduled (AC2)
  Given a confirmed hearing whose cases are all bulk civil cases
  When it is allocated or re-allocated with notification requested
  Then no amended hearing notice is generated or sent

Scenario: bulk case adjourned to a next hearing (AC3)
  Given a bulk civil case is resulted and adjourned
  When the next hearing is confirmed with notification requested
  Then no hearing notice is generated or sent for the bulk civil cases

Scenario: ad hoc hearing from Case at a Glance (AC4, notice part only)
  Given a bulk civil case
  When it is listed in, or added to, an ad hoc hearing with notification requested
  Then no hearing notice is generated or sent for it

Scenario: mixed bulk and extracted hearing (AC6, AC8)
  Given a hearing holding bulk civil cases and a case extracted from the bulk
  When a hearing notice is due
  Then only the extracted case's defendant and its prosecutor copy are generated and sent
  And nothing is generated or sent for the bulk civil cases

Scenario: extracted case on its own (AC5, AC7, AC9)
  Given a case extracted from the bulk
  When it is re-scheduled, adjourned or listed in an ad hoc hearing with notification requested
  Then its hearing notice is generated and sent to the defendant and prosecutor as for a single case

Scenario: ex-parte bulk case on a mixed hearing
  Given a hearing holding an ex-parte bulk civil case and a non ex-parte case extracted from the bulk
  When a hearing notice is due
  Then the extracted case's defendant and prosecutor copies are generated and sent

Scenario: ex-parte extracted case
  Given a case extracted from the bulk with an ex-parte civil offence
  When a hearing notice is due
  Then its defendant copy is generated and filed but not sent
  And its prosecutor copy is generated and sent

Scenario: criminal group case
  Given a group case that is not civil
  When a hearing notice is due
  Then it is generated and sent as normal
```

## Out of scope

Listing all bulk cases into a Case at a Glance ad hoc hearing and flagging it
`isGroupProceedings` (rest of AC4); NOW/EDT suppression (CAD-1269); UI changes.
