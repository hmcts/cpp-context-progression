package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static java.util.Comparator.comparing;
import static java.util.Objects.isNull;
import static java.util.Optional.ofNullable;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.core.annotation.Component.QUERY_VIEW;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCase;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCaseDecision;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpOffence;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonArray;
import javax.json.JsonObject;

/**
 * Reads a case's SJP decisions, and its offences' current pleas and convictions, from SJP ({@code sjp.query.case}) for
 * Case at a Glance (CHD-3311).
 */
public class SjpQueryService {

    static final String SJP_QUERY_CASE = "sjp.query.case";

    private static final String CASE_DECISIONS = "caseDecisions";
    private static final String APPLICATION_DECISION = "applicationDecision";
    private static final String SESSION = "session";
    private static final String SESSION_ID = "sessionId";
    private static final String DEFENDANT = "defendant";
    private static final String OFFENCES = "offences";
    private static final String PLEA = "plea";
    private static final String PLEA_DATE = "pleaDate";
    private static final String CONVICTION = "conviction";
    private static final String CONVICTION_DATE = "convictionDate";

    @Inject
    @ServiceComponent(QUERY_VIEW)
    private Requester requester;

    /**
     * @return the case's decisions that are not on an application, newest first, and its offences' current pleas and
     * convictions (see {@link SjpOffence}); empty if SJP has no such case.
     */
    public SjpCase getCase(final JsonEnvelope envelope, final UUID caseId) {
        final JsonEnvelope request = envelopeFrom(metadataFrom(envelope.metadata()).withName(SJP_QUERY_CASE),
                createObjectBuilder().add("caseId", caseId.toString()).build());
        final JsonEnvelope response = requester.requestAsAdmin(request);
        if (isNull(response) || !(response.payload() instanceof JsonObject)) {
            return SjpCase.empty();
        }
        final JsonObject sjpCase = response.payloadAsJsonObject();
        return new SjpCase(getCaseDecisions(sjpCase), getOffences(sjpCase));
    }

    /**
     * Decisions on an application (for example a set-aside) are left out: their results are not shown on CAAG, and SJP
     * publishes them under their session id, so neither their id nor their session id is looked up in Results.
     *
     * @return the case's decisions that are not on an application, newest first by {@code savedAt} (the order CAAG shows
     * results in).
     */
    private static List<SjpCaseDecision> getCaseDecisions(final JsonObject sjpCase) {
        final JsonArray caseDecisions = sjpCase.getJsonArray(CASE_DECISIONS);
        if (isNull(caseDecisions)) {
            return emptyList();
        }
        return caseDecisions.getValuesAs(JsonObject.class).stream()
                .filter(caseDecision -> !isPresent(caseDecision, APPLICATION_DECISION))
                .map(SjpQueryService::toCaseDecision)
                .sorted(comparing(SjpCaseDecision::savedAt).reversed())
                .toList();
    }

    private static SjpCaseDecision toCaseDecision(final JsonObject caseDecision) {
        return new SjpCaseDecision(
                UUID.fromString(caseDecision.getString("id")),
                getSessionId(caseDecision),
                ZonedDateTime.parse(caseDecision.getString("savedAt")));
    }

    private static UUID getSessionId(final JsonObject caseDecision) {
        if (!isPresent(caseDecision, SESSION)) {
            return null;
        }
        final JsonObject session = caseDecision.getJsonObject(SESSION);
        return isPresent(session, SESSION_ID) ? UUID.fromString(session.getString(SESSION_ID)) : null;
    }

    private static List<SjpOffence> getOffences(final JsonObject sjpCase) {
        if (!isPresent(sjpCase, DEFENDANT) || !isPresent(sjpCase.getJsonObject(DEFENDANT), OFFENCES)) {
            return emptyList();
        }
        return sjpCase.getJsonObject(DEFENDANT).getJsonArray(OFFENCES).getValuesAs(JsonObject.class).stream()
                .map(SjpQueryService::toOffence)
                .toList();
    }

    private static SjpOffence toOffence(final JsonObject offence) {
        return new SjpOffence(
                UUID.fromString(offence.getString("id")),
                getString(offence, PLEA),
                ofNullable(getString(offence, PLEA_DATE)).map(ZonedDateTime::parse).orElse(null),
                getString(offence, CONVICTION),
                ofNullable(getString(offence, CONVICTION_DATE)).map(LocalDate::parse).orElse(null));
    }

    private static String getString(final JsonObject jsonObject, final String key) {
        return isPresent(jsonObject, key) ? jsonObject.getString(key) : null;
    }

    /**
     * SJP omits a field or sends it as {@code null}; for example a decision that is not on an application has no
     * {@code applicationDecision}.
     */
    private static boolean isPresent(final JsonObject jsonObject, final String key) {
        return jsonObject.containsKey(key) && !jsonObject.isNull(key);
    }
}
