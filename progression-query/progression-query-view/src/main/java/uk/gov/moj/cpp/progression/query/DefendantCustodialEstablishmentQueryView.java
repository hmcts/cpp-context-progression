package uk.gov.moj.cpp.progression.query;

import static java.util.Collections.emptyMap;
import static java.util.Objects.nonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.DefendantCustodialEstablishmentRepository;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

public class DefendantCustodialEstablishmentQueryView {

    private static final String HEARING_ID = "hearingId";

    @Inject
    private DefendantCustodialEstablishmentRepository defendantCustodialEstablishmentRepository;

    /**
     * Returns one entry per master defendant, with their current custodial establishment when there is one.
     */
    public JsonEnvelope getHearingDefendantCustodialEstablishments(final JsonEnvelope query, final Set<UUID> masterDefendantIds) {
        final Map<UUID, DefendantCustodialEstablishmentEntity> custodialEstablishments = findCustodialEstablishments(masterDefendantIds);

        final JsonArrayBuilder defendantCustodialEstablishments = createArrayBuilder();
        masterDefendantIds.forEach(id -> defendantCustodialEstablishments.add(defendantCustodialEstablishment(id, custodialEstablishments.get(id))));

        return envelopeFrom(query.metadata(), createObjectBuilder()
                .add(HEARING_ID, query.payloadAsJsonObject().getString(HEARING_ID))
                .add("defendantCustodialEstablishments", defendantCustodialEstablishments)
                .build());
    }

    private Map<UUID, DefendantCustodialEstablishmentEntity> findCustodialEstablishments(final Set<UUID> masterDefendantIds) {
        if (masterDefendantIds.isEmpty()) {
            return emptyMap();
        }
        return defendantCustodialEstablishmentRepository.findByMasterDefendantIds(masterDefendantIds).stream()
                .collect(toMap(DefendantCustodialEstablishmentEntity::getMasterDefendantId, identity()));
    }

    private static JsonObject defendantCustodialEstablishment(final UUID masterDefendantId, final DefendantCustodialEstablishmentEntity entity) {
        final JsonObjectBuilder builder = createObjectBuilder().add("masterDefendantId", masterDefendantId.toString());
        if (nonNull(entity)) {
            if (nonNull(entity.getCustodialEstablishmentId())) {
                builder.add("custodialEstablishment", createObjectBuilder()
                        .add("id", entity.getCustodialEstablishmentId().toString())
                        .add("name", entity.getCustodialEstablishmentName()));
            }
            builder.add("lastUpdated", ZonedDateTimes.toString(entity.getLastUpdated()));
        }
        return builder.build();
    }
}
