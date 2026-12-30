package uk.gov.moj.cpp.progression.helper;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.lang.String.format;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static uk.gov.moj.cpp.progression.helper.RestHelper.pollForResponse;

import com.jayway.jsonpath.ReadContext;
import org.hamcrest.Matcher;

public class HearingDefendantPrisonHelper {

    private static final String HEARING_DEFENDANT_PRISONS = "application/vnd.progression.query.hearing-defendant-prisons+json";

    private HearingDefendantPrisonHelper() {
    }

    @SafeVarargs
    public static void pollHearingDefendantPrisons(final String hearingId, final Matcher<? super ReadContext>... matchers) {
        pollForResponse(format("/hearings/%s", hearingId), HEARING_DEFENDANT_PRISONS, matchers);
    }

    public static Matcher<? super ReadContext> hasMasterDefendant(final int index, final String masterDefendantId) {
        return withJsonPath(format("$.defendantPrisons[%d].masterDefendantId", index), is(masterDefendantId));
    }

    public static Matcher<? super ReadContext> hasPrison(final int index, final String prisonName) {
        return withJsonPath(format("$.defendantPrisons[%d].prison.name", index), is(prisonName));
    }

    public static Matcher<? super ReadContext> hasNoPrison(final int index) {
        return withoutJsonPath(format("$.defendantPrisons[%d].prison", index));
    }

    public static Matcher<? super ReadContext> hasLastUpdated(final int index) {
        return withJsonPath(format("$.defendantPrisons[%d].lastUpdated", index), is(notNullValue()));
    }

    public static Matcher<? super ReadContext> hasNoLastUpdated(final int index) {
        return withoutJsonPath(format("$.defendantPrisons[%d].lastUpdated", index));
    }
}
