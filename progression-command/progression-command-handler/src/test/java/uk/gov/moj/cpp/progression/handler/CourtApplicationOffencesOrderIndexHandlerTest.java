package uk.gov.moj.cpp.progression.handler;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence;
import static uk.gov.justice.core.courts.Defendant.defendant;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.core.courts.ProsecutionCase.prosecutionCase;
import static uk.gov.justice.core.courts.ProsecutionCaseCreated.prosecutionCaseCreated;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.progression.courts.AssignCourtOrderOffencesOrderIndex.assignCourtOrderOffencesOrderIndex;
import static uk.gov.justice.progression.courts.CourtApplicationProceedingsInitiationHeld.courtApplicationProceedingsInitiationHeld;
import static uk.gov.justice.progression.courts.OffenceOrderIndexes.offenceOrderIndexes;
import static uk.gov.justice.progression.courts.UpdateCourtApplicationOffencesOrderIndex.updateCourtApplicationOffencesOrderIndex;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory.createEnveloperWithEvents;
import static uk.gov.justice.services.test.utils.core.helper.EventStreamMockHelper.verifyAppendAndGetArgumentFrom;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMatcher.isHandler;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMethodMatcher.method;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMatcher.jsonEnvelope;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMetadataMatcher.metadata;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeStreamMatcher.streamContaining;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationProceedingsInitiated;
import uk.gov.justice.progression.courts.CourtApplicationOffencesOrderIndexReceived;
import uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned;
import uk.gov.justice.progression.courts.UpdateCourtApplicationOffencesOrderIndex;
import uk.gov.justice.services.core.aggregate.AggregateService;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.eventsourcing.source.core.EventSource;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.aggregate.ApplicationAggregate;
import uk.gov.moj.cpp.progression.aggregate.CaseAggregate;

import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class CourtApplicationOffencesOrderIndexHandlerTest {

    private static final String UPDATE_COMMAND = "progression.command.update-court-application-offences-order-index";
    private static final String ASSIGN_COMMAND = "progression.command.assign-court-order-offences-order-index";

    private final UUID applicationId = randomUUID();
    private final UUID hearingId = randomUUID();
    private final UUID caseId = randomUUID();
    private final UUID defendantId = randomUUID();
    private final UUID offenceId = randomUUID();

    @Mock
    private EventSource eventSource;

    @Mock
    private EventStream eventStream;

    @Mock
    private AggregateService aggregateService;

    @Spy
    private final Enveloper enveloper = createEnveloperWithEvents(
            CourtApplicationOffencesOrderIndexReceived.class,
            CourtApplicationProceedingsInitiated.class,
            CourtOrderOffencesOrderIndexAssigned.class);

    @InjectMocks
    private CourtApplicationOffencesOrderIndexHandler handler;

    @Test
    public void shouldHandleCommands() {
        assertThat(handler, isHandler(COMMAND_HANDLER)
                .with(method("updateCourtApplicationOffencesOrderIndex").thatHandles(UPDATE_COMMAND))
                .with(method("assignCourtOrderOffencesOrderIndex").thatHandles(ASSIGN_COMMAND)));
    }

    @Test
    public void shouldReleaseHeldProceedingsWithReceivedOrderIndexes() throws Exception {
        final ApplicationAggregate applicationAggregate = new ApplicationAggregate();
        applicationAggregate.apply(courtApplicationProceedingsInitiationHeld()
                .withApplicationId(applicationId)
                .withExpectedOrderIndexAssignments(1)
                .withCourtApplication(courtApplication())
                .withIsSJP(false)
                .build());
        when(eventSource.getStreamById(applicationId)).thenReturn(eventStream);
        when(aggregateService.get(eventStream, ApplicationAggregate.class)).thenReturn(applicationAggregate);

        handler.updateCourtApplicationOffencesOrderIndex(envelopeFrom(metadataWithRandomUUID(UPDATE_COMMAND), updateCommand()));

        final Stream<JsonEnvelope> envelopeStream = verifyAppendAndGetArgumentFrom(eventStream);
        assertThat(envelopeStream, streamContaining(
                jsonEnvelope(
                        metadata().withName("progression.event.court-application-offences-order-index-received"),
                        payload().isJson(allOf(
                                withJsonPath("$.applicationId", is(applicationId.toString())),
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.caseId", is(caseId.toString())),
                                withJsonPath("$.offenceOrderIndexes[0].offenceId", is(offenceId.toString())),
                                withJsonPath("$.offenceOrderIndexes[0].orderIndex", is(500))))),
                jsonEnvelope(
                        metadata().withName("progression.event.court-application-proceedings-initiated"),
                        payload().isJson(allOf(
                                withJsonPath("$.courtApplication.id", is(applicationId.toString())),
                                withJsonPath("$.courtApplication.courtOrder.courtOrderOffences[0].offence.orderIndex", is(500)))))));
    }

    @Test
    public void shouldOnlyRecordOrderIndexesWhenProceedingsAreNotInitiatedYet() throws Exception {
        when(eventSource.getStreamById(applicationId)).thenReturn(eventStream);
        when(aggregateService.get(eventStream, ApplicationAggregate.class)).thenReturn(new ApplicationAggregate());

        handler.updateCourtApplicationOffencesOrderIndex(envelopeFrom(metadataWithRandomUUID(UPDATE_COMMAND), updateCommand()));

        final Stream<JsonEnvelope> envelopeStream = verifyAppendAndGetArgumentFrom(eventStream);
        assertThat(envelopeStream, streamContaining(jsonEnvelope(
                metadata().withName("progression.event.court-application-offences-order-index-received"),
                payload().isJson(allOf(
                        withJsonPath("$.applicationId", is(applicationId.toString())),
                        withJsonPath("$.caseId", is(caseId.toString())),
                        withJsonPath("$.offenceOrderIndexes[0].orderIndex", is(500)))))));
    }

    @Test
    public void shouldRaiseOrderIndexAssignedOnProsecutionCase() throws Exception {
        final CaseAggregate caseAggregate = new CaseAggregate();
        caseAggregate.apply(prosecutionCaseCreated()
                .withProsecutionCase(prosecutionCase()
                        .withId(caseId)
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN("TESTURN01").build())
                        .withDefendants(singletonList(defendant()
                                .withId(defendantId)
                                .withMasterDefendantId(defendantId)
                                .withProsecutionCaseId(caseId)
                                .withOffences(singletonList(offence().withId(offenceId).withOrderIndex(1).build()))
                                .build()))
                        .build())
                .build());
        when(eventSource.getStreamById(caseId)).thenReturn(eventStream);
        when(aggregateService.get(eventStream, CaseAggregate.class)).thenReturn(caseAggregate);

        handler.assignCourtOrderOffencesOrderIndex(envelopeFrom(metadataWithRandomUUID(ASSIGN_COMMAND),
                assignCourtOrderOffencesOrderIndex()
                        .withApplicationId(applicationId)
                        .withHearingId(hearingId)
                        .withCaseId(caseId)
                        .withOffenceIds(singletonList(offenceId))
                        .build()));

        final Stream<JsonEnvelope> envelopeStream = verifyAppendAndGetArgumentFrom(eventStream);
        assertThat(envelopeStream, streamContaining(jsonEnvelope(
                metadata().withName("progression.event.court-order-offences-order-index-assigned"),
                payload().isJson(allOf(
                        withJsonPath("$.applicationId", is(applicationId.toString())),
                        withJsonPath("$.hearingId", is(hearingId.toString())),
                        withJsonPath("$.caseId", is(caseId.toString())),
                        withJsonPath("$.defendantOffenceOrderIndexes[0].defendantId", is(defendantId.toString())),
                        withJsonPath("$.defendantOffenceOrderIndexes[0].offenceId", is(offenceId.toString())),
                        withJsonPath("$.defendantOffenceOrderIndexes[0].orderIndex", is(500)))))));
    }

    private UpdateCourtApplicationOffencesOrderIndex updateCommand() {
        return updateCourtApplicationOffencesOrderIndex()
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withCaseId(caseId)
                .withOffenceOrderIndexes(singletonList(offenceOrderIndexes()
                        .withOffenceId(offenceId)
                        .withOrderIndex(500)
                        .build()))
                .build();
    }

    private CourtApplication courtApplication() {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withCourtOrder(courtOrder()
                        .withId(randomUUID())
                        .withCourtOrderOffences(singletonList(courtOrderOffence()
                                .withProsecutionCaseId(caseId)
                                .withOffence(offence().withId(offenceId).withOrderIndex(1).build())
                                .build()))
                        .build())
                .build();
    }
}
