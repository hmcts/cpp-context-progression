# Tasks: CAD-2009 — Public confirmation event payload

- [x] Confirm with FE/case-management owner whether `leadCase` (full
      `ProsecutionCase`) is already consumed from today's event — resolved:
      not consumed, free to trim (see proposal.md Open Question 1)
- [x] Extract `leadDefendantName`-style derivation (person vs legal-entity
      fallback) out of `BulkCivilCaseSummonsNotificationService` into a
      shared helper usable from `GroupCreatedFromMovedCasesProcessor`
      (`SummonsPayloadUtil.getDefendantDisplayName`)
- [x] Update `GroupCreatedFromMovedCasesProcessor.processEvent(...)` to
      publish a trimmed payload (`groupId`, `leadCaseId`,
      `leadDefendantName`, `caseIds`) instead of `event.payloadAsJsonObject()`
      unchanged
- [x] Update `public.progression.group-created-from-moved-cases.json`
      schema: remove `leadCase`, add `leadCaseId` (uuid) and
      `leadDefendantName` (string), update `required`
- [x] Update/add unit tests in `GroupCreatedFromMovedCasesProcessorTest`
      covering the new payload shape and both defendant-name derivations
      (person and legal entity) — 2 new tests added, 3 existing tests
      updated; `BulkCivilCaseSummonsNotificationServiceTest` (14 tests)
      still green after the delegation
- [x] Check integration test assertions (if any) that currently assert on
      `leadCase` in the public event payload and update them —
      `MoveGroupCasesIT` updated to assert `leadCaseId`/`leadDefendantName`
      (not run against a live stack in this session — no Docker available;
      compiles clean)

---

## Task detail

### Extract `leadDefendantName` derivation

**File**: `progression-event/progression-event-processor/src/main/java/uk/gov/moj/cpp/progression/processor/summons/BulkCivilCaseSummonsNotificationService.java:204-212`

Current logic (person vs legal-entity fallback) is private to this class:

```java
private String getLeadDefendantName(final Defendant leadDefendant) {
    if (nonNull(leadDefendant.getPersonDefendant()) && nonNull(leadDefendant.getPersonDefendant().getPersonDetails())) {
        final Person person = leadDefendant.getPersonDefendant().getPersonDetails();
        ...
    }
    if (nonNull(leadDefendant.getLegalEntityDefendant()) && nonNull(leadDefendant.getLegalEntityDefendant().getOrganisation())) {
        final LegalEntityDefendant legalEntityDefendant = leadDefendant.getLegalEntityDefendant();
        ...
    }
}
```

Pull this out to a shared utility (e.g. a `DefendantNameHelper` alongside the
existing `DuplicateOffencesHelper`/`ReportingRestrictionHelper` util classes
in `progression-event-processor`) so both this class and
`GroupCreatedFromMovedCasesProcessor` can call it without duplicating the
fallback.

### Update the processor

**File**: `progression-event/progression-event-processor/src/main/java/uk/gov/moj/cpp/progression/processor/GroupCreatedFromMovedCasesProcessor.java:102-105`

Replace:

```java
final GroupCreatedFromMovedCases groupCreatedFromMovedCases = jsonObjectConverter.convert(event.payloadAsJsonObject(), GroupCreatedFromMovedCases.class);
final UUID leadCaseId = groupCreatedFromMovedCases.getLeadCase().getId();

sender.send(enveloper.withMetadataFrom(event, PUBLIC_GROUP_CREATED_FROM_MOVED_CASES).apply(event.payloadAsJsonObject()));
```

with a trimmed payload built from `groupCreatedFromMovedCases` (`groupId`,
`leadCaseId`, `leadDefendantName`, `caseIds`) instead of a verbatim republish
of `event.payloadAsJsonObject()`.

### Update the schema

**File**: `progression-event/progression-event-processor/src/yaml/json/schema/public.progression.group-created-from-moved-cases.json`

Remove the `leadCase` `$ref`; add `leadCaseId` (same uuid `$ref` as
`groupId`) and `leadDefendantName` (`"type": "string"`); update `required`
to `["groupId", "leadCaseId", "leadDefendantName", "caseIds"]`.

## Verification

```bash
mvn test -pl progression-event/progression-event-processor -Dtest=GroupCreatedFromMovedCasesProcessorTest
```
