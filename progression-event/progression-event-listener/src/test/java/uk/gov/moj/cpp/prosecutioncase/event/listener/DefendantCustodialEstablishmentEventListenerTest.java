package uk.gov.moj.cpp.prosecutioncase.event.listener;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.mockito.Mockito.verify;
import static uk.gov.moj.cpp.progression.events.CustodialEstablishment.custodialEstablishment;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.moj.cpp.progression.events.DefendantCustodialEstablishmentRemoved.defendantCustodialEstablishmentRemoved;
import static uk.gov.moj.cpp.progression.events.DefendantCustodialInformationUpdateRequested.defendantCustodialInformationUpdateRequested;

import uk.gov.moj.cpp.progression.events.CustodialEstablishment;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.prosecutioncase.event.service.DefendantCustodialEstablishmentService;

import java.time.ZonedDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DefendantCustodialEstablishmentEventListenerTest {

    private static final UUID MASTER_DEFENDANT_ID = randomUUID();
    private static final ZonedDateTime CREATED_AT = ZonedDateTime.of(2026, 12, 29, 10, 15, 30, 0, UTC);

    @Mock
    private DefendantCustodialEstablishmentService defendantCustodialEstablishmentService;

    @InjectMocks
    private DefendantCustodialEstablishmentEventListener defendantCustodialEstablishmentEventListener;

    @Test
    void shouldSetTheCustodialEstablishment() {
        final CustodialEstablishment custodialEstablishment = custodialEstablishment().withId(randomUUID()).withName("HMP Example").withCustody("Prison").build();

        defendantCustodialEstablishmentEventListener.custodialInformationUpdateRequested(envelopeFrom(
                metadata("progression.event.defendant-custodial-information-update-requested"),
                defendantCustodialInformationUpdateRequested()
                        .withProsecutionCaseId(randomUUID())
                        .withDefendantId(randomUUID())
                        .withMasterDefendantId(MASTER_DEFENDANT_ID)
                        .withCustodialEstablishment(custodialEstablishment)
                        .build()));

        verify(defendantCustodialEstablishmentService).setCustodialEstablishment(MASTER_DEFENDANT_ID, custodialEstablishment, CREATED_AT);
    }

    @Test
    void shouldPassOnAMissingEstablishment() {
        defendantCustodialEstablishmentEventListener.custodialInformationUpdateRequested(envelopeFrom(
                metadata("progression.event.defendant-custodial-information-update-requested"),
                defendantCustodialInformationUpdateRequested()
                        .withProsecutionCaseId(randomUUID())
                        .withDefendantId(randomUUID())
                        .withMasterDefendantId(MASTER_DEFENDANT_ID)
                        .build()));

        verify(defendantCustodialEstablishmentService).setCustodialEstablishment(MASTER_DEFENDANT_ID, null, CREATED_AT);
    }

    @Test
    void shouldClearTheCustodialEstablishment() {
        defendantCustodialEstablishmentEventListener.custodialEstablishmentRemoved(envelopeFrom(
                metadata("progression.event.defendant-custodial-establishment-removed"),
                defendantCustodialEstablishmentRemoved()
                        .withProsecutionCaseId(randomUUID())
                        .withDefendantId(randomUUID())
                        .withMasterDefendantId(MASTER_DEFENDANT_ID)
                        .build()));

        verify(defendantCustodialEstablishmentService).clearCustodialEstablishment(MASTER_DEFENDANT_ID, CREATED_AT);
    }

    private static Metadata metadata(final String name) {
        return metadataBuilder().withId(randomUUID()).withName(name).createdAt(CREATED_AT).build();
    }
}
