# Spec: no emails in Progression notification logs

Status: **Implemented on `dev/CAD-2041`** (unit- and integration-tested, see tasks.md).

## Rules

1. The statements in scope (see proposal.md) write no email address, personalisation value
   or payload, at any log level.
2. Each statement still says what happened and carries an ID where one is available.
3. Emails are sent exactly as before: same recipients, payloads and commands.
4. Commands, public events and calls to other services keep their full payload.
5. The API subscription key is never logged.

## Scenarios

- **CPS email found**: given a CPS email from the prosecutor, court centre or organisation
  unit, when the notification is prepared, then the log has the court centre ID and not the
  address.
- **Email command sent**: given a recipient, when `progression.command.email` is sent, then
  the command has the address, and the log has the IDs and not the address.
- **Email passed to Notification Notify**: given a recipient, when
  `notificationnotify.send-email-notification` is sent, then the command has the address, and
  the log has the notification ID and not the address.
- **Hearing or application processed**: given an applicant with an email address, when the
  hearing or application is confirmed, listed, referred to box work or sent to a caseworker
  system, then the log has the hearing or application ID and not the address.
- **VEJ hearing deleted**: when the VEJ service is called, then the call has the subscription
  key and the log does not.
- **NCES notification requested**: the log has the material ID and not the request payload.
