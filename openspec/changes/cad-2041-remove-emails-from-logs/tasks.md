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

## Follow-up (existing logging, not changed here)

- [ ] `HearingConfirmedEventProcessor`: logs each full `CourtApplication`, which can include
      the applicant's email address
- [ ] `NotificationService`: logs the court document payload after sending an email, which can
      include the addressee's name
