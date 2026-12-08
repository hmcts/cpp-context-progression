package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static java.util.Objects.isNull;
import static java.util.stream.Collectors.joining;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.core.annotation.Component.QUERY_VIEW;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisionHearing;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonArray;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the SJP decision payloads that cpp-context-results stored from {@code public.events.hearing.hearing-resulted}
 * ({@code results.get-hearing-details-by-hearing-ids}), by hearing id: an SJP decision id or session id. Results leaves out
 * the ids it has no hearing for.
 *
 * <p>The ids go in the URL of a GET ({@code ?hearingIds=<id>,<id>,...}), so they are sent in batches of at most
 * {@link #MAX_HEARING_IDS_PER_REQUEST} to keep the URL well within what servers, proxies and gateways accept.
 */
public class ResultsQueryService implements SjpDecisionResultsSource {

    static final String RESULTS_GET_HEARING_DETAILS_BY_HEARING_IDS = "results.get-hearing-details-by-hearing-ids";

    /**
     * The longest {@code hearingIds} value sent in one request. URLs longer than 2,048 characters are commonly refused;
     * this leaves over 500 characters for the scheme, host, path and parameter name.
     */
    static final int MAX_HEARING_IDS_PARAMETER_LENGTH = 1_500;

    /**
     * A hearing id and the comma after it, with the comma percent-encoded ({@code %2C}), as the longest it can be sent.
     */
    private static final int HEARING_ID_AND_SEPARATOR_LENGTH = 36 + 3;

    /** 38 ids: 38 x 39 = 1,482 characters. */
    static final int MAX_HEARING_IDS_PER_REQUEST = MAX_HEARING_IDS_PARAMETER_LENGTH / HEARING_ID_AND_SEPARATOR_LENGTH;

    private static final Logger LOGGER = LoggerFactory.getLogger(ResultsQueryService.class);
    private static final String HEARING_IDS = "hearingIds";
    private static final String HEARINGS = "hearings";
    private static final String HEARING = "hearing";
    private static final String SHARED_TIME = "sharedTime";
    private static final String JUDICIAL_RESULT_ID = "judicialResultId";
    private static final String LAST_SHARED_DATE_TIME = "lastSharedDateTime";

    @Inject
    @ServiceComponent(QUERY_VIEW)
    private Requester requester;

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Override
    public List<SjpDecisionHearing> getDecisionHearings(final JsonEnvelope envelope, final List<UUID> hearingIds) {
        final List<UUID> distinctHearingIds = hearingIds.stream().distinct().toList();
        final Map<UUID, SjpDecisionHearing> hearingsById = new HashMap<>();
        for (int from = 0; from < distinctHearingIds.size(); from += MAX_HEARING_IDS_PER_REQUEST) {
            final List<UUID> batch = distinctHearingIds.subList(from, Math.min(from + MAX_HEARING_IDS_PER_REQUEST, distinctHearingIds.size()));
            getStoredHearings(envelope, batch).forEach(decisionHearing -> hearingsById.putIfAbsent(decisionHearing.hearing().getId(), decisionHearing));
        }
        return distinctHearingIds.stream()
                .map(hearingsById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private List<SjpDecisionHearing> getStoredHearings(final JsonEnvelope envelope, final List<UUID> hearingIds) {
        final String ids = hearingIds.stream().map(UUID::toString).collect(joining(","));
        final JsonEnvelope request = envelopeFrom(metadataFrom(envelope.metadata()).withName(RESULTS_GET_HEARING_DETAILS_BY_HEARING_IDS),
                createObjectBuilder().add(HEARING_IDS, ids).build());
        final JsonEnvelope response = requester.requestAsAdmin(request);
        if (isNull(response) || !(response.payload() instanceof JsonObject) || !response.payloadAsJsonObject().containsKey(HEARINGS)) {
            LOGGER.debug("No stored results in Results for SJP hearings {}", ids);
            return emptyList();
        }
        return response.payloadAsJsonObject().getJsonArray(HEARINGS).getValuesAs(JsonObject.class).stream()
                .filter(payload -> payload.containsKey(HEARING))
                .map(this::toDecisionHearing)
                .toList();
    }

    private SjpDecisionHearing toDecisionHearing(final JsonObject payload) {
        final JsonObject hearingJson = payload.containsKey(SHARED_TIME)
                ? (JsonObject) withLastSharedDateTime(payload.getJsonObject(HEARING), payload.get(SHARED_TIME))
                : payload.getJsonObject(HEARING);
        final Hearing hearing = jsonObjectToObjectConverter.convert(hearingJson, Hearing.class);
        final ZonedDateTime sharedTime = payload.containsKey(SHARED_TIME) ? ZonedDateTime.parse(payload.getString(SHARED_TIME)) : null;
        return new SjpDecisionHearing(hearing, sharedTime);
    }

    /**
     * SJP does not set {@code lastSharedDateTime} on the results it publishes, so CAAG would show no "Shared on" (BR5).
     * Sets it to the decision's {@code sharedTime} on every judicial result (offence, defendant and case level) that has none.
     */
    static JsonValue withLastSharedDateTime(final JsonValue value, final JsonValue sharedTime) {
        if (value instanceof JsonObject jsonObject) {
            final JsonObjectBuilder builder = createObjectBuilder();
            jsonObject.forEach((key, child) -> builder.add(key, withLastSharedDateTime(child, sharedTime)));
            if (jsonObject.containsKey(JUDICIAL_RESULT_ID) && isMissing(jsonObject, LAST_SHARED_DATE_TIME)) {
                builder.add(LAST_SHARED_DATE_TIME, sharedTime);
            }
            return builder.build();
        }
        if (value instanceof JsonArray jsonArray) {
            final JsonArrayBuilder builder = createArrayBuilder();
            jsonArray.forEach(child -> builder.add(withLastSharedDateTime(child, sharedTime)));
            return builder.build();
        }
        return value;
    }

    private static boolean isMissing(final JsonObject jsonObject, final String key) {
        return !jsonObject.containsKey(key) || jsonObject.isNull(key);
    }
}
