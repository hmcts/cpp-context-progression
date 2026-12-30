package uk.gov.moj.cpp.progression.query.api;

import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Stream.concat;
import static java.util.stream.Stream.of;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.getJsonArray;
import static uk.gov.justice.services.messaging.JsonObjects.getJsonObject;
import static uk.gov.justice.services.messaging.JsonObjects.getUUID;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.json.JsonObject;

/**
 * Finds the people on a hearing. The hearing context is asked, because its master defendant ids are
 * the ones the enter results screen works with.
 */
public class HearingMasterDefendantsLoader {

    private static final String QUERY_HEARING = "hearing.get.hearing";
    private static final String HEARING_ID = "hearingId";
    private static final String MASTER_DEFENDANT_ID = "masterDefendantId";

    /**
     * Runs as the user of the query. Returns no ids when the hearing is not known to the hearing context.
     */
    public Set<UUID> getMasterDefendantIds(final Requester requester, final JsonEnvelope query) {
        final JsonEnvelope request = envelopeFrom(
                metadataFrom(query.metadata()).withName(QUERY_HEARING),
                createObjectBuilder().add(HEARING_ID, query.payloadAsJsonObject().getString(HEARING_ID)));

        final Optional<JsonObject> hearing = getJsonObject(requester.request(request).payloadAsJsonObject(), "hearing");

        return hearing.stream()
                .flatMap(h -> concat(caseDefendants(h), applicationDefendants(h)))
                .map(defendant -> getUUID(defendant, MASTER_DEFENDANT_ID))
                .flatMap(Optional::stream)
                .collect(toCollection(LinkedHashSet::new));
    }

    private static Stream<JsonObject> caseDefendants(final JsonObject hearing) {
        return objects(hearing, "prosecutionCases")
                .flatMap(prosecutionCase -> objects(prosecutionCase, "defendants"));
    }

    private static Stream<JsonObject> applicationDefendants(final JsonObject hearing) {
        return objects(hearing, "courtApplications")
                .flatMap(application -> concat(
                        of("subject", "applicant").map(party -> getJsonObject(application, party)).flatMap(Optional::stream),
                        objects(application, "respondents")))
                .map(party -> getJsonObject(party, "masterDefendant"))
                .flatMap(Optional::stream);
    }

    private static Stream<JsonObject> objects(final JsonObject parent, final String arrayName) {
        return getJsonArray(parent, arrayName).stream()
                .flatMap(array -> array.getValuesAs(JsonObject.class).stream());
    }
}
