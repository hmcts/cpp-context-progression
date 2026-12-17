package uk.gov.moj.cpp.progression.processor;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;
import static uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned.courtOrderOffencesOrderIndexAssigned;
import static uk.gov.justice.progression.courts.DefendantOffenceOrderIndexes.defendantOffenceOrderIndexes;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMatcher.isHandler;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMethodMatcher.method;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned;
import uk.gov.justice.progression.courts.DefendantOffenceOrderIndexes;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;

import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class CourtOrderOffencesOrderIndexProcessorTest {

    private final UUID applicationId = randomUUID();
    private final UUID hearingId = randomUUID();
    private final UUID caseId = randomUUID();
    private final UUID firstOffenceId = randomUUID();
    private final UUID secondOffenceId = randomUUID();

    @Mock
    private Sender sender;

    @Spy
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectToObjectConverter(new ObjectMapperProducer().objectMapper());

    @Spy
    private final ObjectToJsonObjectConverter objectToJsonObjectConverter = new ObjectToJsonObjectConverter(new ObjectMapperProducer().objectMapper());

    @Captor
    private ArgumentCaptor<Envelope<?>> envelopeCaptor;

    @InjectMocks
    private CourtOrderOffencesOrderIndexProcessor processor;

    @Test
    public void shouldHandleEvents() {
        assertThat(processor, isHandler(EVENT_PROCESSOR)
                .with(method("processCourtOrderOffencesOrderIndexAssigned")
                        .thatHandles("progression.event.court-order-offences-order-index-assigned")));
    }

    @Test
    public void shouldSendUpdateCourtApplicationOffencesOrderIndexCommandForAssignedOrderIndexes() {
        final CourtOrderOffencesOrderIndexAssigned assigned = courtOrderOffencesOrderIndexAssigned()
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withCaseId(caseId)
                .withDefendantOffenceOrderIndexes(asList(
                        defendantOffenceOrderIndex(firstOffenceId, 500),
                        defendantOffenceOrderIndex(secondOffenceId, 501)))
                .build();
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("progression.event.court-order-offences-order-index-assigned"),
                objectToJsonObjectConverter.convert(assigned));

        processor.processCourtOrderOffencesOrderIndexAssigned(event);

        verify(sender).send(envelopeCaptor.capture());
        final Envelope<?> command = envelopeCaptor.getValue();
        assertThat(command.metadata().name(), is("progression.command.update-court-application-offences-order-index"));
        assertCausedBy(command.metadata(), event.metadata());
        final JsonObject payload = (JsonObject) command.payload();
        assertThat(payload.getString("applicationId"), is(applicationId.toString()));
        assertThat(payload.getString("hearingId"), is(hearingId.toString()));
        assertThat(payload.getString("caseId"), is(caseId.toString()));
        assertThat(payload.getJsonArray("offenceOrderIndexes").size(), is(2));
        assertThat(payload.getJsonArray("offenceOrderIndexes").getJsonObject(0).getString("offenceId"), is(firstOffenceId.toString()));
        assertThat(payload.getJsonArray("offenceOrderIndexes").getJsonObject(0).getInt("orderIndex"), is(500));
        assertThat(payload.getJsonArray("offenceOrderIndexes").getJsonObject(1).getString("offenceId"), is(secondOffenceId.toString()));
        assertThat(payload.getJsonArray("offenceOrderIndexes").getJsonObject(1).getInt("orderIndex"), is(501));
        assertThat(payload.containsKey("defendantOffenceOrderIndexes"), is(false));
    }

    @Test
    public void shouldSendUpdateCourtApplicationOffencesOrderIndexCommandWithNoOrderIndexesWhenNoOffenceWasFoundOnTheCase() {
        final CourtOrderOffencesOrderIndexAssigned assigned = courtOrderOffencesOrderIndexAssigned()
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withCaseId(caseId)
                .withDefendantOffenceOrderIndexes(emptyList())
                .build();
        final JsonObject eventPayload = objectToJsonObjectConverter.convert(assigned);
        // the list is required: an empty one must still be written so the event and the command pass their schemas
        assertThat(eventPayload.getJsonArray("defendantOffenceOrderIndexes").isEmpty(), is(true));
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("progression.event.court-order-offences-order-index-assigned"), eventPayload);

        processor.processCourtOrderOffencesOrderIndexAssigned(event);

        verify(sender).send(envelopeCaptor.capture());
        final Envelope<?> command = envelopeCaptor.getValue();
        assertThat(command.metadata().name(), is("progression.command.update-court-application-offences-order-index"));
        final JsonObject payload = (JsonObject) command.payload();
        assertThat(payload.getString("caseId"), is(caseId.toString()));
        assertThat(payload.getJsonArray("offenceOrderIndexes").isEmpty(), is(true));
    }

    private static void assertCausedBy(final Metadata actual, final Metadata cause) {
        assertThat(actual.causation().contains(cause.id()), is(true));
    }

    private static DefendantOffenceOrderIndexes defendantOffenceOrderIndex(final UUID offenceId, final int orderIndex) {
        return defendantOffenceOrderIndexes()
                .withDefendantId(randomUUID())
                .withOffenceId(offenceId)
                .withOrderIndex(orderIndex)
                .build();
    }
}
