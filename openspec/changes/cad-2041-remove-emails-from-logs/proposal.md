# Remove emails (PII) from Progression log statements (CAD-2041)

## Problem

The Secure Coding scan (DTSSE-9122) flagged seven INFO statements in
`progression-event-processor` that write email addresses, or whole email payloads
(address, reply-to address and personalisation), to the application logs.

Four more statements log the same kind of data. `NotificationNotifyService` logs the
notification that `NotificationService` sent, one hop later, so fixing only the flagged
lines would leave the same addresses in the logs.

Statements that log a whole hearing or court application also write the applicant's email
address. They were added to the scope on 2026-12-30, after an integration run showed the
addresses in the server log. The API subscription key logged by `VejCaseworkerProcessor` was
added the same day.

## Scope

| Class | Statements | Flagged by the scan |
|---|---|---|
| `CPSEmailNotificationProcessor.getCPSEmail` | 2 | yes |
| `ProsecutionCaseDefendantUpdatedProcessor.getCPSEmail` | 2 | yes |
| `CpsEmailNotificationService.getCPSEmail` | 1 | yes |
| `NotificationService.sendEmail` (both overloads) | 2 | yes |
| `NotificationNotifyService.sendEmailNotification` (both overloads) | 2 | no |
| `EmailNowNotificationChannel.notify` | 1 | no |
| `NCESNotificationRequestedEventProcessor` | 1 | no |
| `HearingConfirmedEventProcessor` | 1 | no |
| `CourtApplicationProcessor` | 2 | no |
| `SlotsBookedForApplicationEventProcessor` | 1 | no |
| `UnscheduledHearingListingRequestedEventProcessor` | 1 | no |
| `ProbationCaseworkerProcessor` | 4 | no |
| `VejCaseworkerProcessor` | 6, and 1 for the subscription key | no |
| `ListingService` | 2 | no |
| `ProgressionService` (event processor) | 3 | no |
| `ProgressionService.getApplication` (`progression-refdata-service`) | 1 | no |
| `RefDataService.getOrganisationUnitById` (`progression-refdata-service`, CPS email) | 1 | no |

## Non-goals

- Other statements that log whole payloads; to be raised as a separate ticket.
- Logs that have already been written.
- Any change to the emails, commands or events themselves.

## Spec

[remove-emails-from-logs](specs/spec.md)
