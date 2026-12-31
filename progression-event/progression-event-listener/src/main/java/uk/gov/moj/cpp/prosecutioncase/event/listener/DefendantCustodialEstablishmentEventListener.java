package uk.gov.moj.cpp.prosecutioncase.event.listener;

import static java.time.ZoneOffset.UTC;
import static java.time.ZonedDateTime.now;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.moj.cpp.progression.events.DefendantCustodialEstablishmentRemoved;
import uk.gov.moj.cpp.progression.events.DefendantCustodialInformationUpdateRequested;
import uk.gov.moj.cpp.prosecutioncase.event.service.DefendantCustodialEstablishmentService;

import java.time.ZonedDateTime;

import javax.inject.Inject;

@ServiceComponent(EVENT_LISTENER)
public class DefendantCustodialEstablishmentEventListener {

    @Inject
    private DefendantCustodialEstablishmentService defendantCustodialEstablishmentService;

    @Handles("progression.event.defendant-custodial-information-update-requested")
    public void custodialInformationUpdateRequested(final Envelope<DefendantCustodialInformationUpdateRequested> event) {
        final DefendantCustodialInformationUpdateRequested payload = event.payload();
        defendantCustodialEstablishmentService.setCustodialEstablishment(payload.getMasterDefendantId(), payload.getCustodialEstablishment(), createdAt(event));
    }

    @Handles("progression.event.defendant-custodial-establishment-removed")
    public void custodialEstablishmentRemoved(final Envelope<DefendantCustodialEstablishmentRemoved> event) {
        defendantCustodialEstablishmentService.clearCustodialEstablishment(event.payload().getMasterDefendantId(), createdAt(event));
    }

    private static ZonedDateTime createdAt(final Envelope<?> event) {
        return event.metadata().createdAt().orElseGet(() -> now(UTC));
    }
}
