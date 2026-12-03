package uk.gov.moj.cpp.progression.applications.applicationHelper;

import static com.google.common.io.Resources.getResource;
import static java.lang.String.join;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.Response.Status.OK;
import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static org.hamcrest.CoreMatchers.allOf;
import static uk.gov.justice.services.common.http.HeaderConstants.USER_ID;
import static uk.gov.justice.services.test.utils.core.http.RequestParamsBuilder.requestParams;
import static uk.gov.justice.services.test.utils.core.http.RestPoller.poll;
import static uk.gov.justice.services.test.utils.core.matchers.ResponsePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.ResponseStatusMatcher.status;
import static uk.gov.moj.cpp.progression.helper.AbstractTestHelper.getReadUrl;
import static uk.gov.moj.cpp.progression.helper.AbstractTestHelper.getWriteUrl;
import static uk.gov.moj.cpp.progression.helper.RestHelper.pollForResponse;
import static uk.gov.moj.cpp.progression.helper.RestHelper.postCommand;

import java.io.IOException;
import java.nio.charset.Charset;

import com.google.common.io.Resources;
import io.restassured.response.Response;
import org.hamcrest.Matcher;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class ApplicationHelper {

    public static Response initiateCourtProceedingsForCourtApplication(final String applicationId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson(applicationId, null, null, null, fileName));
    }

    public static Response initiateCourtProceedingsForCourtApplication(final String applicationId, final String caseId, final String fileName) throws IOException {
        final String payload = getCourtApplicationJson(applicationId, caseId, null, null, fileName);
        return initiateCourtProceedingsForCourtApplication(payload);
    }

    public static Response initiateCourtProceedingsForCourtApplicationWithCourtHearing(final String applicationId, final String caseId, final String hearingId, final String fileName) throws IOException {
        final String payload = getCourtApplicationJson(applicationId, caseId, hearingId, null, fileName);
        return initiateCourtProceedingsForCourtApplication(payload);
    }

    public static Response initiateCourtProceedingsForCrownCourtApplicationWithBookedSlot(final String applicationId, final String caseId, final String courtScheduleId,
                                                                                         final String bookedSlotStartTime, final String fileName) throws IOException, JSONException {
        final JSONObject payload = new JSONObject(getCourtApplicationJson(applicationId, caseId, null, null, fileName));
        payload.getJSONObject("courtHearing")
                .put("jurisdictionType", "CROWN")
                .put("bookedSlots", new JSONArray().put(new JSONObject()
                        .put("courtScheduleId", courtScheduleId)
                        .put("startTime", bookedSlotStartTime)
                        .put("duration", 20)));
        return initiateCourtProceedingsForCourtApplication(payload.toString());
    }

    public static Response initiateCourtProceedingsForCourtApplication(final String payload) {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                payload);
    }

    public static Response editCivilFeeForCivilCourtApplication(final String payload) {
        return postCommand(getWriteUrl("/edit-application-fee"),
                "application/vnd.progression.edit-court-fee-for-civil-application+json",
                payload);
    }

    public static Response initiateCourtProceedingsForCourtApplication(final String applicationId, final String caseId_1, final String caseId_2, final String fileName, final String hearingId) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson2(applicationId, caseId_1, caseId_2, fileName, hearingId));
    }

    public static Response intiateCourtProceedingForApplication(final String applicationId, final String caseId, final String defendantId, final String masterDefendantId, final String hearingId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson3(applicationId, caseId, defendantId, masterDefendantId, hearingId, fileName));
    }

    public static Response intiateCourtProceedingForApplicationUpdate(final String applicationId, final String subjectId, final String offenceId, final String defendantId, final String caseId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson4(applicationId, subjectId, offenceId, defendantId, caseId, fileName));
    }

    public static Response intiateCourtProceedingForApplicationUpdateForRepOrder(final String applicationId, final String subjectId, final String offenceId, final String caseId, final String defendantId, final String applicationRefNumber, final String laaContractNumber, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJsonForRepOrder(applicationId, subjectId, offenceId, caseId, defendantId, applicationRefNumber, laaContractNumber, fileName));
    }

    public static Response intiateCourtProceedingForApplicationWithRespondents(final String defendantId1, final String defendantId2,
                                                                               final String applicationId, final String caseId, final String defendantId,
                                                                               final String masterDefendantId, final String address,
                                                                               final String hearingId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson3WithAddressUpdate(defendantId1, defendantId2, applicationId, caseId, defendantId, masterDefendantId, address, hearingId, fileName));
    }

    public static Response initiateCourtProceedingsForCourtApplication(final String applicationId, final String caseId, final String hearingId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/initiate-application"),
                "application/vnd.progression.initiate-court-proceedings-for-application+json",
                getCourtApplicationJson(applicationId, caseId, hearingId, null, fileName));
    }

    public static Response addBreachApplicationForExistingHearing(final String hearingId, final String masterDefendantId, final String fileName) throws IOException {
        return postCommand(getWriteUrl("/add-breach-application"),
                "application/vnd.progression.add-breach-application+json",
                getCourtApplicationJson(null, null, hearingId, masterDefendantId, fileName));
    }

    public static String pollForCourtApplication(final String applicationId, final Matcher... matchers) {
        return pollForResponse("/applications/" + applicationId, "application/vnd.progression.query.application+json",
                randomUUID().toString(),
                matchers);
    }

    public static String pollForCourtApplicationOnly(final String applicationId, final Matcher... matchers) {
        return poll(requestParams(getReadUrl("/applications/" + applicationId),
                "application/vnd.progression.query.application-only+json").withHeader(USER_ID, randomUUID()))
                .until(status().is(OK), payload().isJson(allOf(matchers)))
                .getPayload();
    }

    public static String pollCourtApplicationForLaa(final String applicationId, final Matcher... matchers) {
        return poll(requestParams(getReadUrl("/applications/" + applicationId),
                "application/vnd.progression.query.application-laa+json").withHeader(USER_ID, randomUUID()))
                .until(status().is(OK), payload().isJson(allOf(matchers))).getPayload();
    }

    public static String pollForApplicationAtAGlance(final String applicationId, final Matcher... matchers) {
        return pollForResponse("/applications/" + applicationId, "application/vnd.progression.query.application.aaag+json",
                randomUUID().toString(),
                matchers);
    }

    public static String pollForApplicationAtAGlanceForDefenceUser(final String applicationId, final Matcher... matchers) {
        return pollForResponse("/applications/" + applicationId, "application/vnd.progression.query.application.aaag-for-defence+json",
                randomUUID().toString(),
                matchers);
    }

    public static String pollForApplicationStatus(final String applicationIds, final Matcher... matchers) {
        return pollForResponse("/applications/application-status?applicationIds=" + applicationIds, "application/vnd.progression.query.application-status+json",
                randomUUID().toString(),
                matchers);
    }

    public static String getLinkedApplicationExtractPdf(final String applicationId, final String defendantId, final String hearingId) {
        String queryParam = "?hearingIds=" + hearingId;
        return pollForResponse(join("", "/applications/", applicationId, "/defendants/", defendantId, "/extract", queryParam), "application/vnd.progression.query.linked-application-extract+json");
    }

    private static String getCourtApplicationJson(final String applicationId, final String caseId, final String hearingId, final String masterDefendantId, final String fileName) throws IOException {

        String payload = Resources.toString(getResource(fileName), Charset.defaultCharset());

        if (isNotBlank(applicationId)) {
            payload = payload.replace("APPLICATION_ID", applicationId);
        }

        if (isNotBlank(caseId)) {
            payload = payload.replaceAll("CASE_ID", caseId);
        }
        if (isNotBlank(hearingId)) {
            payload = payload.replace("HEARING_ID", hearingId);
        }
        if (isNotBlank(masterDefendantId)) {
            payload = payload.replace("MASTER_DEFENDANT_ID", masterDefendantId);
        }

        return payload;
    }

    private static String getCourtApplicationJson2(final String applicationId, final String caseId_1, final String caseId_2, final String fileName, final String hearingId) throws IOException {
        String payloadJson;
        payloadJson = Resources.toString(getResource(fileName), Charset.defaultCharset())
                .replace("APPLICATION_ID", applicationId)
                .replace("CASE_ID_1", caseId_1)
                .replace("CASE_ID_2", caseId_2)
                .replace("HEARING_ID", hearingId);
        return payloadJson;
    }

    private static String getCourtApplicationJson3(final String applicationId, final String caseId, final String defendantId, final String masterDefendantId, final String hearingId, final String fileName) throws IOException {
        String payloadJson;
        payloadJson = Resources.toString(getResource(fileName), Charset.defaultCharset())
                .replace("APPLICATION_ID", applicationId)
                .replace("CASE_ID", caseId)
                .replace("DEFENDANT_ID", defendantId)
                .replace("MASTERDEFENDANTID", masterDefendantId)
                .replace("HEARING_ID", hearingId);
        return payloadJson;
    }

    private static String getCourtApplicationJson4(final String applicationId, final String subjectId, final String offenceId, final String defendantId, final String caseId, final String fileName) throws IOException {
        String payloadJson;
        payloadJson = Resources.toString(getResource(fileName), Charset.defaultCharset())
                .replaceAll("APPLICATION_ID", applicationId)
                .replaceAll("SUBJECT_ID", subjectId)
                .replaceAll("OFFENCE_ID", offenceId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replaceAll("CASE_ID", caseId);
        return payloadJson;
    }

    private static String getCourtApplicationJsonForRepOrder(final String applicationId, final String subjectId, final String offenceId, final String caseId, final String defendantId, final String applicationRefNumber, final String laaContractNumber, final String fileName) throws IOException {
        String payloadJson;
        payloadJson = Resources.toString(getResource(fileName), Charset.defaultCharset())
                .replace("APPLICATION_ID", applicationId)
                .replace("SUBJECT_ID", subjectId)
                .replace("OFFENCE_ID", offenceId)
                .replace("CASE_ID", caseId)
                .replace("DEFENDANT_ID", defendantId)
                .replace("LAA_CONTRACT_NUMBER", laaContractNumber)
                .replace("APPLICATION_REFERENCE", applicationRefNumber);
        return payloadJson;
    }

    private static String getCourtApplicationJson3WithAddressUpdate(final String defendantId1, final String defendantId2, final String applicationId, final String caseId, final String defendantId,
                                                                    final String masterDefendantId, final String address,
                                                                    final String hearingId, final String fileName) throws IOException {
        return Resources.toString(getResource(fileName), Charset.defaultCharset())
                .replace("APPLICATION_ID", applicationId)
                .replace("CASE_ID", caseId)
                .replace("DEFENDANT_ID1", defendantId1)
                .replace("MASTERDEFENDANTID1", defendantId1)
                .replace("DEFENDANT_ID2", defendantId)
                .replace("MASTERDEFENDANTID2", masterDefendantId)
                .replace("DEFENDANT_ID3", defendantId2)
                .replace("MASTERDEFENDANTID3", defendantId2)
                .replace("ADDRESS", address)
                .replace("HEARING_ID", hearingId);
    }
}
