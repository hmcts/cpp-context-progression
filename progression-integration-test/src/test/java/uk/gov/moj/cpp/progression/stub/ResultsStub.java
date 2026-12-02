package uk.gov.moj.cpp.progression.stub;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.MediaType.APPLICATION_JSON;
import static org.apache.http.HttpStatus.SC_OK;
import static uk.gov.justice.services.common.http.HeaderConstants.ID;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;

import org.apache.http.HttpHeaders;

/**
 * Stubs cpp-context-results queries.
 */
public class ResultsStub {

    private static final String HEARING_DETAILS_INTERNAL_URL = "/results-service/query/api/rest/results/hearingDetails/internal/";
    private static final String HEARING_DETAILS_INTERNAL_MEDIA_TYPE = "results.hearing-details-internal+json";
    private static final String SJP_DECISION_PAYLOAD = "stub-data/results.get-hearing-details-internal.sjp-decision.json";
    private static final String SJP_APPLICATION_FLOW_PAYLOAD = "stub-data/results.get-hearing-details-internal.sjp-application-flow.json";
    private static final int FALLBACK_PRIORITY = 10;

    /**
     * Stubs Results' answer for a hearing it has no stored results for: an empty payload. CAAG asks Results for every
     * SJP decision id and session id of a case, and most session ids have no stored results.
     */
    public static void stubNoStoredResults() {
        stubFor(get(urlPathMatching(HEARING_DETAILS_INTERNAL_URL + ".*"))
                .withHeader(HttpHeaders.ACCEPT, containing(HEARING_DETAILS_INTERNAL_MEDIA_TYPE))
                .atPriority(FALLBACK_PRIORITY)
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody("{}")));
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

        stubHearing(decisionId, body);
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

        stubHearing(sessionId, body);
    }

    private static void stubHearing(final String hearingId, final String body) {
        stubFor(get(urlPathEqualTo(HEARING_DETAILS_INTERNAL_URL + hearingId))
                .withHeader(HttpHeaders.ACCEPT, containing(HEARING_DETAILS_INTERNAL_MEDIA_TYPE))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(body)));
    }

    public static void verifySjpDecisionResultsNotQueried(final String decisionId) {
        verify(0, getRequestedFor(urlPathEqualTo(HEARING_DETAILS_INTERNAL_URL + decisionId)));
    }
}
