package uk.gov.moj.cpp.progression.query.view.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.progression.query.view.service.exception.ReferenceDataServiceException;

import javax.inject.Inject;
import javax.json.JsonArray;
import javax.json.JsonObject;
import java.util.List;
import java.util.Optional;

import static java.util.Collections.emptyList;
import static java.util.Objects.isNull;
import static java.util.Optional.ofNullable;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.core.annotation.Component.QUERY_VIEW;
import static uk.gov.justice.services.messaging.Envelope.metadataBuilder;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;

public class ReferenceDataService {

    static final String REFERENCEDATA_GET_PROSECUTOR = "referencedata.query.prosecutor";

    public static final String REFERENCEDATA_QUERY_LANGUAGES = "referencedata.query.languages";
    private static final String REFERENCEDATA_GET_HEARINGTYPES = "referencedata.query.hearing-types";
    static final String REFERENCEDATA_GET_APPLICATION_TYPE_GROUPS = "referencedata.query.application-type-groups";
    static final String REFERENCEDATA_GET_VERDICT_TYPES = "referencedata.query.verdict-types-jurisdiction";
    private static final String VERDICT_TYPES = "verdictTypes";


    private static final Logger LOGGER = LoggerFactory.getLogger(ReferenceDataService.class);

    @Inject
    @ServiceComponent(QUERY_VIEW)
    private Requester requester;


    public Optional<JsonObject> getProsecutor(final String prosecutorId) {
        final JsonObject payload = createObjectBuilder().add("id", prosecutorId).build();
        final JsonEnvelope requestEnvelope = envelopeFrom(
                metadataBuilder().
                        withId(randomUUID()).
                        withName(REFERENCEDATA_GET_PROSECUTOR),
                payload);

        final JsonEnvelope jsonResultEnvelope = requester.requestAsAdmin(requestEnvelope);

        return ofNullable(jsonResultEnvelope.payloadAsJsonObject());
    }


    public JsonObject getLanguages() {
        final JsonObject request = createObjectBuilder().build();

        final JsonEnvelope requestEnvelope = envelopeFrom(
                metadataBuilder().
                        withId(randomUUID()).
                        withName(REFERENCEDATA_QUERY_LANGUAGES),
                request);

        final Envelope<JsonObject> response = requester.requestAsAdmin(requestEnvelope, JsonObject.class);

        if (isNull(response.payload())) {
            throw new ReferenceDataServiceException("Failed to get languages from reference Data");
        }
        LOGGER.info("Got languages from reference data context");
        return response.payload();
    }

    public JsonArray getHearingTypes(final JsonEnvelope event) {
        final Metadata metadata = metadataFrom(event.metadata())
                .withName(REFERENCEDATA_GET_HEARINGTYPES)
                .build();
        final JsonEnvelope jsonEnvelop = requester.request(envelopeFrom(metadata, createObjectBuilder().build()));

        return jsonEnvelop.payloadAsJsonObject().getJsonArray("hearingTypes");
    }

    /**
     * @return the verdict types of the jurisdiction, for example {@code MAGISTRATES}; empty if reference data has none
     */
    public List<JsonObject> getVerdictTypes(final String jurisdiction) {
        final JsonObject payload = createObjectBuilder().add("jurisdiction", jurisdiction).build();
        final JsonEnvelope requestEnvelope = envelopeFrom(
                metadataBuilder().
                        withId(randomUUID()).
                        withName(REFERENCEDATA_GET_VERDICT_TYPES),
                payload);

        final JsonEnvelope jsonResultEnvelope = requester.requestAsAdmin(requestEnvelope);
        if (isNull(jsonResultEnvelope) || !(jsonResultEnvelope.payload() instanceof JsonObject)
                || isNull(jsonResultEnvelope.payloadAsJsonObject().getJsonArray(VERDICT_TYPES))) {
            return emptyList();
        }
        return jsonResultEnvelope.payloadAsJsonObject().getJsonArray(VERDICT_TYPES).getValuesAs(JsonObject.class);
    }

    public Optional<JsonObject> getApplicationTypeGroups(final String groups) {
        final JsonObject payload = createObjectBuilder().add("groups", groups).build();
        final JsonEnvelope requestEnvelope = envelopeFrom(
                metadataBuilder().
                        withId(randomUUID()).
                        withName(REFERENCEDATA_GET_APPLICATION_TYPE_GROUPS),
                payload);

        final JsonEnvelope jsonResultEnvelope = requester.requestAsAdmin(requestEnvelope);

        return ofNullable(jsonResultEnvelope.payloadAsJsonObject());
    }
}
