package uk.gov.moj.cpp.progression.applications;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.Matchers.hasSize;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.addBreachApplicationForExistingHearing;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.initiateCourtProceedingsForCourtApplication;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.pollForCourtApplication;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseToCrownCourt;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseToCrownCourtWithOneGrownDefendantAndTwoOffences;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollCaseAndGetHearingForDefendant;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.updateMasterDefendant;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryProsecutorData;

import uk.gov.moj.cpp.progression.AbstractIT;

import java.util.List;

import io.restassured.path.json.JsonPath;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class BreachApplicationIT extends AbstractIT {

    @BeforeAll
    public static void setUpClass() {
        stubQueryProsecutorData("/restResource/referencedata.query.prosecutor.json", randomUUID());
    }

    @Test
    public void shouldCreateLinkedApplicationWithBreachOrder() throws Exception {
        final String applicationId = randomUUID().toString();

        initiateCourtProceedingsForCourtApplication(applicationId, "applications/progression.initiate-court-proceedings-for-breach-application.json");

        final Matcher[] applicationMatchers = {
                withJsonPath("$.courtApplication.id", is(applicationId)),
                withJsonPath("$.courtApplication.type.code", is("AS14518")),
                withJsonPath("$.courtApplication.type.linkType", is("LINKED")),
                withJsonPath("$.courtApplication.type.breachType", is("GENERIC_BREACH")),
                withJsonPath("$.courtApplication.applicationStatus", is("DRAFT")),
                withJsonPath("$.courtApplication.applicant.id", notNullValue()),
                withJsonPath("$.courtApplication.subject.id", notNullValue()),
                withJsonPath("$.courtApplication.courtApplicationCases[0].prosecutionCaseId", notNullValue()),
                withJsonPath("$.courtApplication.courtApplicationCases[0].prosecutionCaseIdentifier.caseURN", is("TFL4359536")),
                withJsonPath("$.courtApplication.outOfTimeReasons", is("Out time reasons for Breach order"))
        };

        pollForCourtApplication(applicationId, applicationMatchers);
    }

    @Test
    public void shouldCreateApplicationWithBreachOrderFromExistingHearing() throws Exception {


        final String caseId = randomUUID().toString();
        final String masterDefendantId = randomUUID().toString();


        addProsecutionCaseToCrownCourt(caseId, masterDefendantId);

        final String hearingId = pollCaseAndGetHearingForDefendant(caseId, masterDefendantId);
        // the breached court order has an offence on each of two cases of the same person: each case assigns its offence's order index
        final String offenceId = new JsonPath(pollProsecutionCasesProgressionFor(caseId)).getString("prosecutionCase.defendants[0].offences[0].id");
        final String secondCaseId = randomUUID().toString();
        final String secondDefendantId = randomUUID().toString();
        final String secondOffenceId = randomUUID().toString();
        addProsecutionCaseToCrownCourtWithOneGrownDefendantAndTwoOffences(secondCaseId, secondDefendantId, fromString(secondOffenceId));
        pollProsecutionCasesProgressionFor(secondCaseId);
        // a referred defendant is its own master defendant and a defendant id belongs to one case only (search_prosecution_case key),
        // so the second case's defendant is matched to the first case's master defendant instead of reusing its id
        updateMasterDefendant(secondCaseId, secondDefendantId, masterDefendantId);
        pollProsecutionCasesProgressionFor(secondCaseId, withJsonPath("$.prosecutionCase.defendants[0].masterDefendantId", is(masterDefendantId)));

        addBreachApplicationForExistingHearing(hearingId, masterDefendantId, caseId, offenceId, secondCaseId, secondOffenceId,
                "applications/progression.add-breach-application-with-two-cases.json");
        final String applicationId = pollLinkedApplicationIds(caseId, 1).get(0);

        // each case assigns its own cloned offence the next order index after the seed (499): the payload's indexes are replaced
        pollForCourtApplication(applicationId, breachApplicationMatchers(applicationId, offenceId, secondOffenceId, 500));

        // a second breach of the same court order: each case moves on from the order index it assigned last
        addBreachApplicationForExistingHearing(hearingId, masterDefendantId, caseId, offenceId, secondCaseId, secondOffenceId,
                "applications/progression.add-breach-application-with-two-cases.json");
        final String secondApplicationId = pollLinkedApplicationIds(caseId, 2).stream()
                .filter(id -> !id.equals(applicationId))
                .findFirst()
                .orElseThrow();

        pollForCourtApplication(secondApplicationId, breachApplicationMatchers(secondApplicationId, offenceId, secondOffenceId, 501));
    }

    private static List<String> pollLinkedApplicationIds(final String caseId, final int expectedNumberOfApplications) {
        final String casePayload = pollProsecutionCasesProgressionFor(caseId, withJsonPath("$.linkedApplicationsSummary", hasSize(expectedNumberOfApplications)));
        return new JsonPath(casePayload).getList("linkedApplicationsSummary.applicationId", String.class);
    }

    private static Matcher[] breachApplicationMatchers(final String applicationId, final String offenceId, final String secondOffenceId,
                                                       final int expectedOrderIndex) {
        return new Matcher[]{
                withJsonPath("$.courtApplication.id", is(applicationId)),
                withJsonPath("$.courtApplication.type.code", is("CJ03506")),
                withJsonPath("$.courtApplication.type.linkType", is("LINKED")),
                withJsonPath("$.courtApplication.type.breachType", is("COMMISSION_OF_NEW_OFFENCE_BREACH")),
                withJsonPath("$.courtApplication.applicationStatus", is("DRAFT")),
                withJsonPath("$.courtApplication.applicant.id", notNullValue()),
                withJsonPath("$.courtApplication.subject.id", notNullValue()),
                withJsonPath("$.courtApplication.respondents[0].id", notNullValue()),
                withJsonPath("$.courtApplication.courtOrder", notNullValue()),
                withJsonPath("$.courtApplication.courtOrder.courtOrderOffences[0].offence.id", is(offenceId)),
                withJsonPath("$.courtApplication.courtOrder.courtOrderOffences[0].offence.orderIndex", is(expectedOrderIndex)),
                withJsonPath("$.courtApplication.courtOrder.courtOrderOffences[1].offence.id", is(secondOffenceId)),
                withJsonPath("$.courtApplication.courtOrder.courtOrderOffences[1].offence.orderIndex", is(expectedOrderIndex)),
                withJsonPath("$.courtApplication.applicationParticulars", is("Failing to comply with the community requirements of a suspended sentence order"
                        + " made by Lavender Hill Magistrates' Court on 22/01/2021 for the offences of 09/02/2020 - Use / install a television set without a licence,"
                        + " 15/03/2020 - Theft from a shop (Original URN: 52SB000002, 52SB000005)."
                        + " In accordance with Part 2 of Schedule 12 to the Criminal Justice Act 2003.")),
        };
    }

    @Test
    public void shouldCreateStandaloneApplicationWithBreachOrder() throws Exception {
        final String applicationId = randomUUID().toString();

        initiateCourtProceedingsForCourtApplication(applicationId, "applications/progression.initiate-court-proceedings-for-stand-alone-breach-application.json");

        final Matcher[] applicationMatchers = {
                withJsonPath("$.courtApplication.id", is(applicationId)),
                withJsonPath("$.courtApplication.type.code", is("AS14518")),
                withJsonPath("$.courtApplication.type.linkType", is("STANDALONE")),
                withJsonPath("$.courtApplication.type.breachType", is("GENERIC_BREACH")),
                withJsonPath("$.courtApplication.applicationStatus", is("DRAFT")),
                withJsonPath("$.courtApplication.applicant.id", notNullValue()),
                withJsonPath("$.courtApplication.subject.id", notNullValue()),
                withJsonPath("$.courtApplication.outOfTimeReasons", is("Out time reasons for Breach order"))
        };

        pollForCourtApplication(applicationId, applicationMatchers);
    }
}
