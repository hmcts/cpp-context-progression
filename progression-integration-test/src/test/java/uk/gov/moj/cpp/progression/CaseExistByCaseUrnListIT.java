package uk.gov.moj.cpp.progression;

import static com.google.common.io.Resources.getResource;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.collection.IsCollectionWithSize.hasSize;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.initiateCourtProceedingsForCourtApplication;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseToCrownCourt;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseWithUrn;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.generateUrn;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.verifyCaseUrnsUsed;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.verifyCasesByCaseUrn;
import static uk.gov.moj.cpp.progression.util.ReferProsecutionCaseToCrownCourtHelper.getProsecutionCaseMatchers;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Locale;

import com.google.common.io.Resources;
import org.hamcrest.Matcher;
import org.json.JSONException;
import org.junit.jupiter.api.Test;

/**
 * progression.query.case-exist-by-caseurn-list (CAD-1997): returns the requested URNs that are already used in CP,
 * either by an existing prosecution case or by an existing court application linked to that case reference.
 */
@SuppressWarnings({"squid:S1607", "unchecked"})
public class CaseExistByCaseUrnListIT extends AbstractIT {

    private static final String LINKED_APPLICATION_FIXTURE = "applications/progression.initiate-court-proceedings-for-court-order-linked-application.json";

    @Test
    public void shouldReturnUrnUsedByAnExistingCaseIgnoringRequestCase() throws JSONException {
        final String caseUrn = generateUrn().toUpperCase(Locale.ROOT);
        final String unusedUrn = generateUrn().toUpperCase(Locale.ROOT);
        addProsecutionCaseWithUrn(randomUUID().toString(), randomUUID().toString(), caseUrn);
        verifyCasesByCaseUrn(caseUrn, new Matcher[]{withJsonPath("$.searchResults[0].reference", is(caseUrn))});

        verifyCaseUrnsUsed(caseUrn.toLowerCase(Locale.ROOT) + "," + unusedUrn,
                new Matcher[]{withJsonPath("$.caseUrns", contains(caseUrn))});
    }

    @Test
    public void shouldReturnUrnUsedOnlyByAnExistingCourtApplication() throws Exception {
        // the application's linked case reference is unique and never used by any prosecution case,
        // which is the shape of a created (pending or rejected) civil summons application
        final String caseId = randomUUID().toString();
        final String defendantId = randomUUID().toString();
        final String applicationCaseUrn = generateUrn().toUpperCase(Locale.ROOT);
        final String unusedUrn = generateUrn().toUpperCase(Locale.ROOT);

        addProsecutionCaseToCrownCourt(caseId, defendantId);
        pollProsecutionCasesProgressionFor(caseId, getProsecutionCaseMatchers(caseId, defendantId));

        initiateCourtProceedingsForCourtApplication(linkedApplicationPayload(randomUUID().toString(), caseId, applicationCaseUrn));
        pollProsecutionCasesProgressionFor(caseId, new Matcher[]{withJsonPath("$.linkedApplicationsSummary", hasSize(1))});

        verifyCaseUrnsUsed(applicationCaseUrn + "," + unusedUrn,
                new Matcher[]{withJsonPath("$.caseUrns", contains(applicationCaseUrn))});
    }

    @Test
    public void shouldReturnUrnsUsedByCaseAndByApplicationTogether() throws Exception {
        final String caseUrn = generateUrn().toUpperCase(Locale.ROOT);
        addProsecutionCaseWithUrn(randomUUID().toString(), randomUUID().toString(), caseUrn);
        verifyCasesByCaseUrn(caseUrn, new Matcher[]{withJsonPath("$.searchResults[0].reference", is(caseUrn))});

        final String caseId = randomUUID().toString();
        final String defendantId = randomUUID().toString();
        final String applicationCaseUrn = generateUrn().toUpperCase(Locale.ROOT);
        addProsecutionCaseToCrownCourt(caseId, defendantId);
        pollProsecutionCasesProgressionFor(caseId, getProsecutionCaseMatchers(caseId, defendantId));
        initiateCourtProceedingsForCourtApplication(linkedApplicationPayload(randomUUID().toString(), caseId, applicationCaseUrn));
        pollProsecutionCasesProgressionFor(caseId, new Matcher[]{withJsonPath("$.linkedApplicationsSummary", hasSize(1))});

        verifyCaseUrnsUsed(caseUrn + "," + applicationCaseUrn + "," + generateUrn().toUpperCase(Locale.ROOT),
                new Matcher[]{withJsonPath("$.caseUrns", containsInAnyOrder(caseUrn, applicationCaseUrn))});
    }

    @Test
    public void shouldReturnEmptyArrayWhenNoUrnIsUsed() {
        verifyCaseUrnsUsed(generateUrn().toUpperCase(Locale.ROOT) + "," + generateUrn().toUpperCase(Locale.ROOT),
                new Matcher[]{withJsonPath("$.caseUrns", hasSize(0))});
    }

    private static String linkedApplicationPayload(final String applicationId, final String caseId, final String applicationCaseUrn) throws IOException {
        return Resources.toString(getResource(LINKED_APPLICATION_FIXTURE), Charset.defaultCharset())
                .replace("APPLICATION_ID", applicationId)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("\"caseURN\"\\s*:\\s*\"[^\"]*\"", java.util.regex.Matcher.quoteReplacement("\"caseURN\": \"" + applicationCaseUrn + "\""));
    }
}
