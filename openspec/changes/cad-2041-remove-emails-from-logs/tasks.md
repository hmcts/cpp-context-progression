# Tasks: CAD-2041 remove emails from logs

- [x] Log-capture test helper (`LogCapture`), with `slf4j-simple` as a test dependency of
      `progression-event-processor` (the module had no logging provider in tests)
- [x] Unit tests extended and seen failing (11 failures, each on a logged address or missing ID)
- [x] Log statements changed (11)
- [x] `progression-event-processor` module suite green
- [x] All modules and wars build (tests were run for `progression-event-processor` and the
      modules it depends on, not for every module)
- [x] `NotificationIT` green; the server log shows IDs and no recipient
- [x] Code review: no blocking findings

## Applicant's email and subscription key (added 2026-12-30)

- [x] Unit tests extended and seen failing on a logged address, key or payload
- [x] Log statements changed (22 for emails, 1 for the subscription key)
- [x] `progression-event-processor` and `progression-refdata-service` suites green, wars build
- [x] Code review of the hearing and application changes in the event processor: no blocking
      findings. The last four statements (`UnscheduledHearingListingRequestedEventProcessor`,
      the subscription key and the two in `progression-refdata-service`) came after it
- [x] Integration tests green on the final build: `NotificationIT`, `ReferBoxWorkApplicationIT`,
      `ReferApplicationToCourtIT`, `HearingConfirmedForCourtApplicationsIT`,
      `StandaloneApplicationIT`, `SendNotificationForApplicationIT`. The server log had no email
      address and no subscription key. `ReferBoxWorkApplicationIT` fails when it runs after
      `SendNotificationForApplicationIT`; it does the same without this change

## Follow-up

- [ ] Other statements that log whole payloads, to be raised as a separate ticket
