package uk.gov.moj.cpp.progression.domain.helper;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.progression.domain.helper.ApplicationTypeCodes.isStatDecOrReopen;

import java.util.List;

import org.junit.jupiter.api.Test;

class ApplicationTypeCodesTest {

    @Test
    void should_returnTrue_when_codeIsStatDecOrReopen() {
        List.of("MC80527", "MC80528", "MC80524", "mc80527", "mc80528", "mc80524")
                .forEach(code -> assertThat(code, isStatDecOrReopen(code), is(true)));
    }

    @Test
    void should_returnFalse_when_codeIsNotStatDecOrReopen() {
        List.of("MC80802", "MC80803", "MC80801", "CJ03510", "")
                .forEach(code -> assertThat(code, isStatDecOrReopen(code), is(false)));
    }

    @Test
    void should_returnFalse_when_codeIsNull() {
        assertThat(isStatDecOrReopen(null), is(false));
    }
}
