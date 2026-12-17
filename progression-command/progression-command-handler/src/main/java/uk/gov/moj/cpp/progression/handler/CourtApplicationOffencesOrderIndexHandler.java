package uk.gov.moj.cpp.progression.handler;

import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;

import uk.gov.justice.progression.courts.AssignCourtOrderOffencesOrderIndex;
import uk.gov.justice.progression.courts.UpdateCourtApplicationOffencesOrderIndex;
import uk.gov.justice.services.core.aggregate.AggregateService;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.eventsourcing.source.core.EventSource;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.moj.cpp.progression.aggregate.ApplicationAggregate;
import uk.gov.moj.cpp.progression.aggregate.CaseAggregate;

import java.util.stream.Stream;

import javax.inject.Inject;

@ServiceComponent(COMMAND_HANDLER)
public class CourtApplicationOffencesOrderIndexHandler extends AbstractCommandHandler {

    @Inject
    private EventSource eventSource;

    @Inject
    private AggregateService aggregateService;

    @Handles("progression.command.update-court-application-offences-order-index")
    public void updateCourtApplicationOffencesOrderIndex(final Envelope<UpdateCourtApplicationOffencesOrderIndex> envelope) throws EventStreamException {
        final UpdateCourtApplicationOffencesOrderIndex payload = envelope.payload();

        final EventStream eventStream = eventSource.getStreamById(payload.getApplicationId());
        final ApplicationAggregate applicationAggregate = aggregateService.get(eventStream, ApplicationAggregate.class);
        final Stream<Object> events = applicationAggregate.updateCourtApplicationOffencesOrderIndex(
                payload.getApplicationId(), payload.getHearingId(), payload.getCaseId(), payload.getOffenceOrderIndexes());
        appendEventsToStream(envelope, eventStream, events);
    }

    @Handles("progression.command.assign-court-order-offences-order-index")
    public void assignCourtOrderOffencesOrderIndex(final Envelope<AssignCourtOrderOffencesOrderIndex> envelope) throws EventStreamException {
        final AssignCourtOrderOffencesOrderIndex payload = envelope.payload();

        final EventStream eventStream = eventSource.getStreamById(payload.getCaseId());
        final CaseAggregate caseAggregate = aggregateService.get(eventStream, CaseAggregate.class);
        final Stream<Object> events = caseAggregate.assignCourtOrderOffencesOrderIndex(
                payload.getApplicationId(), payload.getHearingId(), payload.getCaseId(), payload.getOffenceIds());
        appendEventsToStream(envelope, eventStream, events);
    }
}
