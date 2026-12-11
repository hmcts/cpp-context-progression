package uk.gov.moj.cpp.progression.domain.helper;

import static java.util.Objects.nonNull;

import java.util.Locale;
import java.util.Set;

public final class ApplicationTypeCodes {

    public static final String STATUTORY_DECLARATION_CODE = "MC80527";
    public static final String STATUTORY_DECLARATION_SJP_CODE = "MC80528";
    public static final String REOPEN_CASE_CODE = "MC80524";

    private static final Set<String> STAT_DEC_OR_REOPEN_CODES = Set.of(
            STATUTORY_DECLARATION_CODE,
            STATUTORY_DECLARATION_SJP_CODE,
            REOPEN_CASE_CODE);

    private ApplicationTypeCodes() {
    }

    /**
     * STAT DEC (MC80527, MC80528) and REOPEN (MC80524) are the only application types that keep the plea
     * and verdict of an SJP case.
     */
    public static boolean isStatDecOrReopen(final String applicationTypeCode) {
        return nonNull(applicationTypeCode) && STAT_DEC_OR_REOPEN_CODES.contains(applicationTypeCode.toUpperCase(Locale.ROOT));
    }
}
