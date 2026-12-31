package uk.gov.moj.cpp.progression.helper;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.lang.String.format;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static uk.gov.moj.cpp.progression.helper.RestHelper.pollForResponse;

import com.jayway.jsonpath.ReadContext;
import org.hamcrest.Matcher;

public class HearingDefendantCustodialEstablishmentHelper {

    private static final String HEARING_DEFENDANT_CUSTODIAL_ESTABLISHMENTS = "application/vnd.progression.query.hearing-defendant-custodial-establishments+json";

    private HearingDefendantCustodialEstablishmentHelper() {
    }

    @SafeVarargs
    public static void pollHearingDefendantCustodialEstablishments(final String hearingId, final Matcher<? super ReadContext>... matchers) {
        pollForResponse(format("/hearings/%s", hearingId), HEARING_DEFENDANT_CUSTODIAL_ESTABLISHMENTS, matchers);
    }

    public static Matcher<? super ReadContext> hasMasterDefendant(final int index, final String masterDefendantId) {
        return withJsonPath(format("$.defendantCustodialEstablishments[%d].masterDefendantId", index), is(masterDefendantId));
    }

    public static Matcher<? super ReadContext> hasCustodialEstablishment(final int index, final String custodialEstablishmentName) {
        return withJsonPath(format("$.defendantCustodialEstablishments[%d].custodialEstablishment.name", index), is(custodialEstablishmentName));
    }

    public static Matcher<? super ReadContext> hasNoCustodialEstablishment(final int index) {
        return withoutJsonPath(format("$.defendantCustodialEstablishments[%d].custodialEstablishment", index));
    }

    public static Matcher<? super ReadContext> hasLastUpdated(final int index) {
        return withJsonPath(format("$.defendantCustodialEstablishments[%d].lastUpdated", index), is(notNullValue()));
    }

    public static Matcher<? super ReadContext> hasNoLastUpdated(final int index) {
        return withoutJsonPath(format("$.defendantCustodialEstablishments[%d].lastUpdated", index));
    }
}
