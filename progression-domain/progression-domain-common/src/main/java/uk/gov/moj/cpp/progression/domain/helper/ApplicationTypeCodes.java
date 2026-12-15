package uk.gov.moj.cpp.progression.domain.helper;

import static java.util.Objects.nonNull;

import java.util.Locale;
import java.util.Set;

public final class ApplicationTypeCodes {

    public static final String STATUTORY_DECLARATION_CODE = "MC80527";
    public static final String STATUTORY_DECLARATION_SJP_CODE = "MC80528";
    public static final String REOPEN_CASE_CODE = "MC80524";
    public static final String APPEAL_AGAINST_CONVICTION_CODE = "MC80802";
    public static final String APPEAL_AGAINST_SENTENCE_CODE = "MC80803";
    public static final String APPEAL_AGAINST_CONVICTION_AND_SENTENCE_CODE = "MC80801";

    private static final Set<String> STAT_DEC_OR_REOPEN_CODES = Set.of(
            STATUTORY_DECLARATION_CODE,
            STATUTORY_DECLARATION_SJP_CODE,
            REOPEN_CASE_CODE);

    private static final Set<String> APPEAL_CODES = Set.of(
            APPEAL_AGAINST_CONVICTION_CODE,
            APPEAL_AGAINST_SENTENCE_CODE,
            APPEAL_AGAINST_CONVICTION_AND_SENTENCE_CODE);

    private ApplicationTypeCodes() {
    }

    /**
     * STAT DEC (MC80527, MC80528) and REOPEN (MC80524) are the only application types whose offences keep the
     * plea and verdict of an SJP case.
     */
    public static boolean isStatDecOrReopen(final String applicationTypeCode) {
        return isOneOf(applicationTypeCode, STAT_DEC_OR_REOPEN_CODES);
    }

    /**
     * The criminal-court copy of an SJP case keeps the SJP plea and verdict for STAT DEC, REOPEN and appeal
     * (MC80802, MC80803, MC80801) applications.
     */
    public static boolean isStatDecReopenOrAppeal(final String applicationTypeCode) {
        return isStatDecOrReopen(applicationTypeCode) || isOneOf(applicationTypeCode, APPEAL_CODES);
    }

    private static boolean isOneOf(final String applicationTypeCode, final Set<String> codes) {
        return nonNull(applicationTypeCode) && codes.contains(applicationTypeCode.toUpperCase(Locale.ROOT));
    }
}
