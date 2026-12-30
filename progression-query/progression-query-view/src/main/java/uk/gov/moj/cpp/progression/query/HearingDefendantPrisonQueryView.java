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
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.MasterDefendantPrisonEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.MasterDefendantPrisonRepository;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

public class HearingDefendantPrisonQueryView {

    private static final String HEARING_ID = "hearingId";

    @Inject
    private MasterDefendantPrisonRepository masterDefendantPrisonRepository;

    /**
     * Returns one entry per master defendant, with their current prison when there is one.
     */
    public JsonEnvelope getHearingDefendantPrisons(final JsonEnvelope query, final Set<UUID> masterDefendantIds) {
        final Map<UUID, MasterDefendantPrisonEntity> prisons = findPrisons(masterDefendantIds);

        final JsonArrayBuilder defendantPrisons = createArrayBuilder();
        masterDefendantIds.forEach(id -> defendantPrisons.add(defendantPrison(id, prisons.get(id))));

        return envelopeFrom(query.metadata(), createObjectBuilder()
                .add(HEARING_ID, query.payloadAsJsonObject().getString(HEARING_ID))
                .add("defendantPrisons", defendantPrisons)
                .build());
    }

    private Map<UUID, MasterDefendantPrisonEntity> findPrisons(final Set<UUID> masterDefendantIds) {
        if (masterDefendantIds.isEmpty()) {
            return emptyMap();
        }
        return masterDefendantPrisonRepository.findByMasterDefendantIds(masterDefendantIds).stream()
                .collect(toMap(MasterDefendantPrisonEntity::getMasterDefendantId, identity()));
    }

    private static JsonObject defendantPrison(final UUID masterDefendantId, final MasterDefendantPrisonEntity entity) {
        final JsonObjectBuilder builder = createObjectBuilder().add("masterDefendantId", masterDefendantId.toString());
        if (nonNull(entity)) {
            if (nonNull(entity.getPrisonId())) {
                builder.add("prison", createObjectBuilder()
                        .add("id", entity.getPrisonId().toString())
                        .add("name", entity.getPrisonName()));
            }
            builder.add("lastUpdated", ZonedDateTimes.toString(entity.getLastUpdated()));
        }
        return builder.build();
    }
}
