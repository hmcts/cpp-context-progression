package uk.gov.moj.cpp.progression.processor;

import static uk.gov.justice.progression.courts.OffenceOrderIndexes.offenceOrderIndexes;
import static uk.gov.justice.progression.courts.UpdateCourtApplicationOffencesOrderIndex.updateCourtApplicationOffencesOrderIndex;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.core.enveloper.Enveloper.envelop;

import uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned;
import uk.gov.justice.progression.courts.UpdateCourtApplicationOffencesOrderIndex;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;

import javax.inject.Inject;

/**
 * Hands the order indexes assigned on a prosecution case to the court application whose cloned
 * court order offences they number. The court application holds its proceedings until the
 * indexes of every case have arrived.
 */
@ServiceComponent(EVENT_PROCESSOR)
public class CourtOrderOffencesOrderIndexProcessor {

    @Inject
    private Sender sender;

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Handles("progression.event.court-order-offences-order-index-assigned")
    public void processCourtOrderOffencesOrderIndexAssigned(final JsonEnvelope event) {
        final CourtOrderOffencesOrderIndexAssigned orderIndexAssigned =
                jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), CourtOrderOffencesOrderIndexAssigned.class);

        final UpdateCourtApplicationOffencesOrderIndex command = updateCourtApplicationOffencesOrderIndex()
                .withApplicationId(orderIndexAssigned.getApplicationId())
                .withHearingId(orderIndexAssigned.getHearingId())
                .withCaseId(orderIndexAssigned.getCaseId())
                .withOffenceOrderIndexes(orderIndexAssigned.getDefendantOffenceOrderIndexes().stream()
                        .map(defendantOffenceOrderIndex -> offenceOrderIndexes()
                                .withOffenceId(defendantOffenceOrderIndex.getOffenceId())
                                .withOrderIndex(defendantOffenceOrderIndex.getOrderIndex())
                                .build())
                        .toList())
                .build();

        sender.send(envelop(objectToJsonObjectConverter.convert(command))
                .withName("progression.command.update-court-application-offences-order-index")
                .withMetadataFrom(event));
    }
}
