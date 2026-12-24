package uk.gov.moj.cpp.progression.service;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import uk.gov.moj.cpp.progression.common.ApplicationNoticeChannel;
import uk.gov.moj.cpp.progression.common.ApplicationNoticeRole;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class ApplicationNoticeTitleTest {

    static Stream<Arguments> titles() {
        return Stream.of(
                Arguments.of(ApplicationNoticeRole.APPLICANT, ApplicationNoticeChannel.EMAIL, "Applicant application hearing notice - by Email"),
                Arguments.of(ApplicationNoticeRole.APPLICANT, ApplicationNoticeChannel.POST, "Applicant application hearing notice - by Post"),
                Arguments.of(ApplicationNoticeRole.RESPONDENT, ApplicationNoticeChannel.EMAIL, "Respondent application hearing notice - by Email"),
                Arguments.of(ApplicationNoticeRole.RESPONDENT, ApplicationNoticeChannel.POST, "Respondent application hearing notice - by Post"),
                Arguments.of(ApplicationNoticeRole.THIRD_PARTY, ApplicationNoticeChannel.EMAIL, "Third party application hearing notice - by Email"),
                Arguments.of(ApplicationNoticeRole.THIRD_PARTY, ApplicationNoticeChannel.POST, "Third party application hearing notice - by Post"),
                Arguments.of(ApplicationNoticeRole.PROSECUTOR, ApplicationNoticeChannel.EMAIL, "Prosecutor application hearing notice - by Email"),
                Arguments.of(ApplicationNoticeRole.PROSECUTOR, ApplicationNoticeChannel.POST, "Prosecutor application hearing notice - by Post"),
                Arguments.of(ApplicationNoticeRole.APPLICANT, ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED, "Applicant application hearing notice"),
                Arguments.of(ApplicationNoticeRole.RESPONDENT, ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED, "Respondent application hearing notice"),
                Arguments.of(ApplicationNoticeRole.THIRD_PARTY, ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED, "Third party application hearing notice"),
                Arguments.of(ApplicationNoticeRole.PROSECUTOR, ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED, "Prosecutor application hearing notice")
        );
    }

    @ParameterizedTest
    @MethodSource("titles")
    public void shouldBuildTitleFromRoleAndChannel(final ApplicationNoticeRole role, final ApplicationNoticeChannel channel, final String expectedTitle) {
        assertThat(ApplicationNoticeTitle.title(role, channel), is(expectedTitle));
    }
}
