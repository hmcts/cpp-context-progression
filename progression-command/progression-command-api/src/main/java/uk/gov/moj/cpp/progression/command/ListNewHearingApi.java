package uk.gov.moj.cpp.progression.command;

import static uk.gov.justice.services.core.annotation.Component.COMMAND_API;
import static uk.gov.justice.services.core.enveloper.Enveloper.envelop;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.command.service.WeekCommencingSessionService;

import javax.inject.Inject;
import javax.json.JsonObject;

@ServiceComponent(COMMAND_API)
public class ListNewHearingApi {

    private static final String LIST_NEW_HEARING = "listNewHearing";

    @Inject
    private Sender sender;

    @Inject
    private WeekCommencingSessionService weekCommencingSessionService;

    @Handles("progression.list-new-hearing")
    public void handle(final JsonEnvelope envelope) {
        sender.send(envelop(enrichWithWeekCommencingDate(envelope.payloadAsJsonObject()))
                        .withName("progression.command.list-new-hearing")
                        .withMetadataFrom(envelope));
    }

    private JsonObject enrichWithWeekCommencingDate(final JsonObject payload) {
        return createObjectBuilder(payload)
                .add(LIST_NEW_HEARING, weekCommencingSessionService.withWeekCommencingDate(payload.getJsonObject(LIST_NEW_HEARING)))
                .build();
    }
}
