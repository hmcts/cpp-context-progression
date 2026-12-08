package uk.gov.moj.cpp.progression;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.collection.IsCollectionWithSize.hasSize;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseWithUrn;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.generateUrn;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.verifyCaseUrnsUsed;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.verifyCasesByCaseUrn;

import java.util.Locale;

import org.hamcrest.Matcher;
import org.json.JSONException;
import org.junit.jupiter.api.Test;

/**
 * progression.query.case-exist-by-caseurn-list (CAD-1997): returns the requested URNs that are already used in CP
 * by an existing prosecution case. Court application case references are not a source (court_application_case is
 * never written for civil group summons applications).
 */
@SuppressWarnings({"squid:S1607", "unchecked"})
public class CaseExistByCaseUrnListIT extends AbstractIT {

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
    public void shouldReturnEmptyArrayWhenNoUrnIsUsed() {
        verifyCaseUrnsUsed(generateUrn().toUpperCase(Locale.ROOT) + "," + generateUrn().toUpperCase(Locale.ROOT),
                new Matcher[]{withJsonPath("$.caseUrns", hasSize(0))});
    }

}
