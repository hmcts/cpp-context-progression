# Design: log IDs instead of emails

Follows DD-34285 (`bb308df349`), which replaced logged payloads with IDs.

- CPS email lookups: keep the message, which names the source of the address, and log the
  court centre ID.
- `NotificationService.sendEmail`: log the notification IDs and the case, application and
  material IDs. The IDs can be null.
- `NotificationNotifyService` and `EmailNowNotificationChannel`: log the notification ID and
  template ID.
- `NCESNotificationRequestedEventProcessor`: log the material ID.
- Hearing and court application payloads: log the hearing ID or application ID.
- `RefDataService.getOrganisationUnitById`: log the court centre ID.
- `VejCaseworkerProcessor`: drop the subscription key and keep the URL.

Command handlers that log `envelope.payload()` are unchanged. Their payloads are generated
classes with no `toString()`, so only an object reference is logged.

The level stays at INFO. Moving the address to DEBUG was rejected: the IDs lead to the
stored event, so the address is not needed in the logs.

## Consequence

Logs can no longer be searched by email address; search by ID instead.
