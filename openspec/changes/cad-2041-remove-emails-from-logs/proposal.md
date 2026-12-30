# Remove emails (PII) from Progression log statements (CAD-2041)

## Problem

The Secure Coding scan (DTSSE-9122) flagged seven INFO statements in
`progression-event-processor` that write email addresses, or whole email payloads
(address, reply-to address and personalisation), to the application logs.

Four more statements log the same kind of data. `NotificationNotifyService` logs the
notification that `NotificationService` sent, one hop later, so fixing only the flagged
lines would leave the same addresses in the logs.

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

## Non-goals

- Other payload logging (postal, CPS API, prison court register, command handlers, court
  documents, and court applications in `HearingConfirmedEventProcessor`). Some of it can
  hold names or email addresses; see the follow-up list in tasks.md.
- Logs that have already been written.
- Any change to the emails, commands or events themselves.

## Spec

[remove-emails-from-logs](specs/spec.md)
