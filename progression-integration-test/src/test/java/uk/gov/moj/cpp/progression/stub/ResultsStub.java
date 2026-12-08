package uk.gov.moj.cpp.progression.stub;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.MediaType.APPLICATION_JSON;
import static org.apache.http.HttpStatus.SC_OK;
import static uk.gov.justice.services.common.http.HeaderConstants.ID;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import org.apache.http.HttpHeaders;

/**
 * Stubs cpp-context-results queries.
 *
 * <p>CAAG asks Results for all the SJP decision ids and session ids of a case in one call
 * ({@code results.get-hearing-details-by-hearing-ids}, {@code ?hearingIds=<id>,<id>,...}). A call that includes any of a
 * case's stubbed ids gets all the hearings stubbed for that case; progression keeps only the ids it asked for.
 */
public class ResultsStub {

    private static final String HEARING_DETAILS_BY_HEARING_IDS_URL = "/results-service/query/api/rest/results/hearingDetails";
    private static final String HEARING_DETAILS_BY_HEARING_IDS_MEDIA_TYPE = "results.hearing-details-by-hearing-ids+json";
    private static final String HEARING_IDS = "hearingIds";
    private static final String SJP_DECISION_PAYLOAD = "stub-data/results.get-hearing-details-internal.sjp-decision.json";
    private static final String SJP_APPLICATION_FLOW_PAYLOAD = "stub-data/results.get-hearing-details-internal.sjp-application-flow.json";
    private static final int FALLBACK_PRIORITY = 10;

    /** The hearings stubbed for each case: case id to hearing id to stored payload. */
    private static final Map<String, Map<String, String>> HEARINGS_BY_CASE = new ConcurrentHashMap<>();

    /**
     * Stubs Results' answer when it has no stored results for any of the ids asked for: no hearings.
     */
    public static void stubNoStoredResults() {
        stubFor(get(urlPathEqualTo(HEARING_DETAILS_BY_HEARING_IDS_URL))
                .withHeader(HttpHeaders.ACCEPT, containing(HEARING_DETAILS_BY_HEARING_IDS_MEDIA_TYPE))
                .atPriority(FALLBACK_PRIORITY)
                .willReturn(ok("{\"hearings\":[]}")));
    }

    /**
     * Stubs the payload Results stored for an SJP decision ({@code public.events.hearing.hearing-resulted}): a fine on
     * the case's offence, costs for the defendant and a guilty verdict, decided and shared on the given dates.
     */
    public static void stubSjpDecisionResults(final String decisionId, final String caseId, final String defendantId,
                                              final String orderedDate, final String sharedTime, final String fineAmount) {
        final String body = getPayload(SJP_DECISION_PAYLOAD)
                .replace("DECISION_ID", decisionId)
                .replace("CASE_ID", caseId)
                .replace("DEFENDANT_ID", defendantId)
                .replace("ORDERED_DATE", orderedDate)
                .replace("SHARED_TIME", sharedTime)
                .replace("FINE_AMOUNT", fineAmount);

        stubHearing(caseId, decisionId, body);
    }

    /**
     * Stubs the payload Results stored for a case decision made in the SJP session that granted an application: SJP
     * publishes it under the session id, as the application's hearing, with a fine on the case's offence under
     * {@code courtApplications[].courtApplicationCases[]} and a "Reopening granted" result on the application.
     */
    public static void stubSjpApplicationFlowResults(final String sessionId, final String applicationId, final String caseId,
                                                     final String orderedDate, final String sharedTime, final String fineAmount) {
        final String body = getPayload(SJP_APPLICATION_FLOW_PAYLOAD)
                .replace("SESSION_ID", sessionId)
                .replace("APPLICATION_ID", applicationId)
                .replace("CASE_ID", caseId)
                .replace("ORDERED_DATE", orderedDate)
                .replace("SHARED_TIME", sharedTime)
                .replace("FINE_AMOUNT", fineAmount);

        stubHearing(caseId, sessionId, body);
    }

    /**
     * Results was never asked for the hearing: no call to Results included its id.
     */
    public static void verifySjpDecisionResultsNotQueried(final String decisionId) {
        verify(0, getRequestedFor(urlPathEqualTo(HEARING_DETAILS_BY_HEARING_IDS_URL))
                .withQueryParam(HEARING_IDS, containing(decisionId)));
    }

    /**
     * Adds the hearing to the case's stubbed hearings, and stubs every id of the case to answer with all of them. The
     * stubs added last win, so each id answers with the case's latest list.
     */
    private static void stubHearing(final String caseId, final String hearingId, final String body) {
        final Map<String, String> caseHearings = HEARINGS_BY_CASE.computeIfAbsent(caseId, id -> new LinkedHashMap<>());
        caseHearings.put(hearingId, body);
        final String response = "{\"hearings\":[" + String.join(",", caseHearings.values()) + "]}";
        caseHearings.keySet().forEach(caseHearingId -> stubFor(get(urlPathEqualTo(HEARING_DETAILS_BY_HEARING_IDS_URL))
                .withQueryParam(HEARING_IDS, containing(caseHearingId))
                .withHeader(HttpHeaders.ACCEPT, containing(HEARING_DETAILS_BY_HEARING_IDS_MEDIA_TYPE))
                .willReturn(ok(response))));
    }

    private static ResponseDefinitionBuilder ok(final String body) {
        return aResponse().withStatus(SC_OK)
                .withHeader(ID, randomUUID().toString())
                .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                .withBody(body);
    }
}
