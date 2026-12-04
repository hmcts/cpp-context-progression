package uk.gov.moj.cpp.progression;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.initiateCourtProceedingsForCourtApplication;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.initiateCourtProceedings;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionForCAAG;
import static uk.gov.moj.cpp.progression.stub.DefenceStub.stubForAssociatedCaseDefendantsOrganisation;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryApplicationTypeGroups;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryVerdictTypes;
import static uk.gov.moj.cpp.progression.stub.ResultsStub.stubNoStoredResults;
import static uk.gov.moj.cpp.progression.stub.ResultsStub.stubSjpApplicationFlowResults;
import static uk.gov.moj.cpp.progression.stub.ResultsStub.stubSjpDecisionResults;
import static uk.gov.moj.cpp.progression.stub.ResultsStub.verifySjpDecisionResultsNotQueried;
import static uk.gov.moj.cpp.progression.stub.SjpStub.stubSjpCaseWithDecisions;
import static uk.gov.moj.cpp.progression.stub.SjpStub.verifySjpCaseNotQueried;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;

import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.moj.cpp.progression.stub.SjpStub.SjpDecision;
import uk.gov.moj.cpp.progression.stub.SjpStub.SjpOffence;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CHD-3311: Case at a Glance shows the SJP decision of a case created from SJP (initiation code J) once an in-scope
 * application (here a statutory declaration, MC80528) is linked to it. In-scope application types are the reference
 * data statdec, appeal and reopen groups. The decisions come from SJP, their results from
 * the payloads Results stored under each decision id and session id.
 */
public class CaseAtAGlanceSjpDecisionIT extends AbstractIT {

    private static final String SJP_ORIGIN_CASE = "progression.command.initiate-court-proceedings.json";
    private static final String LINKED_APPLICATION = "applications/progression.initiate-court-proceedings-for-generic-linked-application.json";
    private static final String OUT_OF_SCOPE_APPLICATION_TYPE_CODE = "AS14518";
    private static final String OUT_OF_SCOPE_APPLICATION_TYPE_ID = "e857c8ea-cd95-47d1-842f-2d618e77a9b5";
    private static final String STATUTORY_DECLARATION_TYPE_CODE = "MC80528";
    // In the statdec group of referencedata.query.application-type-groups.json
    private static final String STATUTORY_DECLARATION_TYPE_ID = "7375727f-30fc-3f55-99f3-36adc4f0e70e";

    private static final String OFFENCE_RESULTS = "$.defendants[0].caagDefendantOffences[0].caagResults";
    private static final String DEFENDANT_RESULTS = "$.defendants[0].defendantJudicialResults";
    private static final String OFFENCE = "$.defendants[0].caagDefendantOffences[0]";
    // The offence of progression.command.initiate-court-proceedings.json and of the SJP decision results stubs
    private static final String OFFENCE_ID = "3789ab16-0bb7-4ef1-87ef-c936bf0364f1";

    private String caseId;
    private String defendantId;
    private String applicationId;

    @BeforeEach
    public void setUp() {
        caseId = randomUUID().toString();
        defendantId = randomUUID().toString();
        applicationId = randomUUID().toString();
        stubForAssociatedCaseDefendantsOrganisation("stub-data/defence.get-associated-case-defendants-organisation.json", caseId);
        stubQueryApplicationTypeGroups("/restResource/referencedata.query.application-type-groups.json");
        stubNoStoredResults();
    }

    @Test
    public void shouldShowSjpDecisionResultsWhenStatutoryDeclarationIsLinked() throws Exception {
        final String decisionId = randomUUID().toString();
        stubSjpCaseWithDecisions(caseId, singletonList(new SjpDecision(decisionId, randomUUID().toString(), "2026-01-05T10:00:00.000Z", false)));
        stubSjpDecisionResults(decisionId, caseId, defendantId, "2026-01-05", "2026-01-05T12:30:00.000Z", "100.00");

        createSjpOriginCase();
        linkApplication(STATUTORY_DECLARATION_TYPE_ID, STATUTORY_DECLARATION_TYPE_CODE);

        assertThat(pollCaagUntilApplicationIsLinked(), isJson(allOf(
                withJsonPath(OFFENCE_RESULTS + ".length()", is(1)),
                withJsonPath(OFFENCE_RESULTS + "[0].label", equalTo("Fine")),
                withJsonPath(OFFENCE_RESULTS + "[0].resultText", equalTo("Fine\nAmount of fine £100.00")),
                withJsonPath(OFFENCE_RESULTS + "[0].useResultText", is(false)),
                withJsonPath(OFFENCE_RESULTS + "[0].orderedDate", equalTo("2026-01-05")),
                withJsonPath(OFFENCE_RESULTS + "[0].lastSharedDateTime", equalTo("2026-01-05T12:30:00.000Z")),
                withJsonPath(OFFENCE_RESULTS + "[0].caagResultPrompts[0].label", equalTo("Amount of fine")),
                withJsonPath(OFFENCE_RESULTS + "[0].caagResultPrompts[0].value", equalTo("£100.00")),

                withJsonPath("$.defendants[0].caagDefendantOffences[0].verdict.verdictDate", equalTo("2026-01-05")),
                withJsonPath("$.defendants[0].caagDefendantOffences[0].verdict.verdictType.categoryType", equalTo("GUILTY_CONVICTED")),

                withJsonPath(DEFENDANT_RESULTS + ".length()", is(1)),
                withJsonPath(DEFENDANT_RESULTS + "[0].resultText", equalTo("Costs\nAmount of costs £85.00")),
                withJsonPath(DEFENDANT_RESULTS + "[0].lastSharedDateTime", equalTo("2026-01-05T12:30:00.000Z"))
        )));
    }

    @Test
    public void shouldShowTheResultsOfAllDecisionsButNotOfTheSetAside() throws Exception {
        final String originalDecisionId = randomUUID().toString();
        final String setAsideDecisionId = randomUUID().toString();
        final String reDecisionId = randomUUID().toString();
        stubSjpCaseWithDecisions(caseId, asList(
                new SjpDecision(originalDecisionId, randomUUID().toString(), "2026-01-05T10:00:00.000Z", false),
                new SjpDecision(setAsideDecisionId, randomUUID().toString(), "2026-02-01T10:00:00.000Z", true),
                new SjpDecision(reDecisionId, randomUUID().toString(), "2026-02-10T10:00:00.000Z", false)));
        stubSjpDecisionResults(originalDecisionId, caseId, defendantId, "2026-01-05", "2026-01-05T12:30:00.000Z", "100.00");
        stubSjpDecisionResults(reDecisionId, caseId, defendantId, "2026-02-10", "2026-02-10T12:30:00.000Z", "50.00");

        createSjpOriginCase();
        linkApplication(STATUTORY_DECLARATION_TYPE_ID, STATUTORY_DECLARATION_TYPE_CODE);

        assertThat(pollCaagUntilApplicationIsLinked(), isJson(allOf(
                withJsonPath(OFFENCE_RESULTS + ".length()", is(2)),
                withJsonPath(OFFENCE_RESULTS + "[0].resultText", equalTo("Fine\nAmount of fine £50.00")),
                withJsonPath(OFFENCE_RESULTS + "[0].lastSharedDateTime", equalTo("2026-02-10T12:30:00.000Z")),
                withJsonPath(OFFENCE_RESULTS + "[1].resultText", equalTo("Fine\nAmount of fine £100.00")),
                withJsonPath(OFFENCE_RESULTS + "[1].lastSharedDateTime", equalTo("2026-01-05T12:30:00.000Z")),
                withJsonPath(DEFENDANT_RESULTS + ".length()", is(2))
        )));
        verifySjpDecisionResultsNotQueried(setAsideDecisionId);
    }

    /**
     * A case decision made in the session that granted the application is published under the session id, with its
     * offence results under the application. CAAG shows those offence results, but not the application's own result.
     */
    @Test
    public void shouldShowTheReDecisionMadeInTheSessionThatGrantedTheApplication() throws Exception {
        final String originalDecisionId = randomUUID().toString();
        final String grantSessionId = randomUUID().toString();
        final String reDecisionId = randomUUID().toString();
        stubSjpCaseWithDecisions(caseId, asList(
                new SjpDecision(originalDecisionId, randomUUID().toString(), "2026-01-05T10:00:00.000Z", false),
                new SjpDecision(randomUUID().toString(), grantSessionId, "2026-02-10T10:00:00.000Z", true),
                new SjpDecision(reDecisionId, grantSessionId, "2026-02-10T10:05:00.000Z", false)));
        stubSjpDecisionResults(originalDecisionId, caseId, defendantId, "2026-01-05", "2026-01-05T12:30:00.000Z", "100.00");
        stubSjpApplicationFlowResults(grantSessionId, randomUUID().toString(), caseId, "2026-02-10", "2026-02-10T12:30:00.000Z", "50.00");

        createSjpOriginCase();
        linkApplication(STATUTORY_DECLARATION_TYPE_ID, STATUTORY_DECLARATION_TYPE_CODE);

        final String caag = pollCaagUntilApplicationIsLinked();
        assertThat(caag, isJson(allOf(
                withJsonPath(OFFENCE_RESULTS + ".length()", is(2)),
                withJsonPath(OFFENCE_RESULTS + "[0].resultText", equalTo("Fine\nAmount of fine £50.00")),
                withJsonPath(OFFENCE_RESULTS + "[0].lastSharedDateTime", equalTo("2026-02-10T12:30:00.000Z")),
                withJsonPath(OFFENCE_RESULTS + "[1].resultText", equalTo("Fine\nAmount of fine £100.00")),
                withJsonPath(DEFENDANT_RESULTS + ".length()", is(1))
        )));
        assertThat(caag.contains("Reopening granted"), is(false));
    }

    /**
     * SJP clears every offence's plea and conviction when it grants the application, and the decision made in that
     * session is published without them. CAAG shows the offence's current plea and verdict in SJP, as the SJP case page
     * does, not the plea published with the original decision.
     */
    @Test
    public void shouldShowTheOffencesCurrentPleaAndVerdictInSjpRatherThanThoseOfTheOriginalDecision() throws Exception {
        stubTheOriginalDecisionAndTheReDecisionInTheGrantSession(new SjpOffence(OFFENCE_ID, null, null, "PROVED_SJP", "2026-02-10"));

        createSjpOriginCase();
        linkApplication(STATUTORY_DECLARATION_TYPE_ID, STATUTORY_DECLARATION_TYPE_CODE);

        assertThat(pollCaagUntilApplicationIsLinked(), isJson(allOf(
                withJsonPath(OFFENCE_RESULTS + ".length()", is(2)),
                withoutJsonPath(OFFENCE + ".plea"),
                withJsonPath(OFFENCE + ".verdict.verdictDate", equalTo("2026-02-10")),
                withJsonPath(OFFENCE + ".verdict.verdictType.verdictCode", equalTo("PSJ")),
                withJsonPath(OFFENCE + ".verdict.verdictType.description", equalTo("Proved in absence (SJP)"))
        )));
    }

    @Test
    public void shouldShowThePleaEnteredInSjpAfterTheApplicationWasGranted() throws Exception {
        stubTheOriginalDecisionAndTheReDecisionInTheGrantSession(
                new SjpOffence(OFFENCE_ID, "GUILTY", "2026-02-10T10:02:00.000Z", "PROVED_SJP", "2026-02-10"));

        createSjpOriginCase();
        linkApplication(STATUTORY_DECLARATION_TYPE_ID, STATUTORY_DECLARATION_TYPE_CODE);

        assertThat(pollCaagUntilApplicationIsLinked(), isJson(allOf(
                withJsonPath(OFFENCE + ".plea.pleaValue", equalTo("GUILTY")),
                withJsonPath(OFFENCE + ".plea.pleaDate", equalTo("2026-02-10")),
                withJsonPath(OFFENCE + ".verdict.verdictDate", equalTo("2026-02-10"))
        )));
    }

    private void stubTheOriginalDecisionAndTheReDecisionInTheGrantSession(final SjpOffence offence) {
        final String originalDecisionId = randomUUID().toString();
        final String grantSessionId = randomUUID().toString();
        stubSjpCaseWithDecisions(caseId, asList(
                new SjpDecision(originalDecisionId, randomUUID().toString(), "2026-01-05T10:00:00.000Z", false),
                new SjpDecision(randomUUID().toString(), grantSessionId, "2026-02-10T10:00:00.000Z", true),
                new SjpDecision(randomUUID().toString(), grantSessionId, "2026-02-10T10:05:00.000Z", false)),
                singletonList(offence));
        stubSjpDecisionResults(originalDecisionId, caseId, defendantId, "2026-01-05", "2026-01-05T12:30:00.000Z", "100.00");
        stubSjpApplicationFlowResults(grantSessionId, randomUUID().toString(), caseId, "2026-02-10", "2026-02-10T12:30:00.000Z", "50.00");
        stubQueryVerdictTypes("/restResource/referencedata.query.verdict-types-jurisdiction.json");
    }

    @Test
    public void shouldNotQuerySjpWhenNoInScopeApplicationIsLinked() throws Exception {
        final String decisionId = randomUUID().toString();
        stubSjpCaseWithDecisions(caseId, singletonList(new SjpDecision(decisionId, randomUUID().toString(), "2026-01-05T10:00:00.000Z", false)));
        stubSjpDecisionResults(decisionId, caseId, defendantId, "2026-01-05", "2026-01-05T12:30:00.000Z", "100.00");

        createSjpOriginCase();
        linkApplication(OUT_OF_SCOPE_APPLICATION_TYPE_ID, OUT_OF_SCOPE_APPLICATION_TYPE_CODE);

        assertThat(pollCaagUntilApplicationIsLinked(), isJson(allOf(
                withoutJsonPath(OFFENCE_RESULTS + "[0]"),
                withoutJsonPath(DEFENDANT_RESULTS + "[0]")
        )));
        verifySjpCaseNotQueried(caseId);
        verifySjpDecisionResultsNotQueried(decisionId);
    }

    /**
     * Case at a Glance reads SJP and Results at query time, so once the linked application shows, its SJP decision
     * results are in the same response.
     */
    private String pollCaagUntilApplicationIsLinked() {
        return pollProsecutionCasesProgressionForCAAG(caseId,
                withJsonPath("$.linkedApplications[0].applicationId", equalTo(applicationId)));
    }

    private void createSjpOriginCase() throws Exception {
        initiateCourtProceedings(SJP_ORIGIN_CASE, caseId, defendantId, randomUUID().toString(), randomUUID().toString(),
                randomUUID().toString(), ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString(),
                ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString(), LocalDate.now().minusYears(30).toString());
        pollProsecutionCasesProgressionForCAAG(caseId, withJsonPath("$.caseId", equalTo(caseId)));
    }

    private void linkApplication(final String applicationTypeId, final String applicationTypeCode) {
        final String payload = getPayload(LINKED_APPLICATION)
                .replace("\"id\": \"" + OUT_OF_SCOPE_APPLICATION_TYPE_ID + "\"", "\"id\": \"" + applicationTypeId + "\"")
                .replace("\"code\": \"" + OUT_OF_SCOPE_APPLICATION_TYPE_CODE + "\"", "\"code\": \"" + applicationTypeCode + "\"")
                .replace("APPLICATION_ID", applicationId)
                .replace("HEARING_ID", randomUUID().toString())
                .replaceAll("CASE_ID", caseId);
        initiateCourtProceedingsForCourtApplication(payload);
    }
}
