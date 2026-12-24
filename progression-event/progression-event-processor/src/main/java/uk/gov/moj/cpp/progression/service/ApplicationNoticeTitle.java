package uk.gov.moj.cpp.progression.service;

import static java.lang.String.format;
import static java.util.Objects.requireNonNull;

import uk.gov.moj.cpp.progression.common.ApplicationNoticeChannel;
import uk.gov.moj.cpp.progression.common.ApplicationNoticeRole;

/**
 * Builds the stored title of an application hearing notice from the recipient's role on the
 * application and the channel the notice went by (CHD-3431), for example
 * "Respondent application hearing notice - by Email".
 *
 * <p>The PDF template name ({@link PostalService#POSTAL_NOTIFICATION}) is not affected.
 *
 * <p>A Welsh notice is stored, not sent, so its title names the role only and does not refer to email
 * or post, for example "Applicant application hearing notice" (CHD-3431 BR7, OQ-2).
 */
public final class ApplicationNoticeTitle {

    private static final String WELSH_TITLE_FORMAT = "%s application hearing notice";
    private static final String TITLE_FORMAT = WELSH_TITLE_FORMAT + " - %s";

    private ApplicationNoticeTitle() {
    }

    public static String title(final ApplicationNoticeRole role, final ApplicationNoticeChannel channel) {
        requireNonNull(role, "role");
        requireNonNull(channel, "channel");
        if (channel == ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED) {
            return format(WELSH_TITLE_FORMAT, roleText(role));
        }
        return format(TITLE_FORMAT, roleText(role), channelText(channel));
    }

    private static String roleText(final ApplicationNoticeRole role) {
        switch (role) {
            case APPLICANT:
                return "Applicant";
            case RESPONDENT:
                return "Respondent";
            case THIRD_PARTY:
                return "Third party";
            case PROSECUTOR:
                return "Prosecutor";
            default:
                throw new IllegalArgumentException("Unknown application notice role " + role);
        }
    }

    private static String channelText(final ApplicationNoticeChannel channel) {
        switch (channel) {
            case EMAIL:
                return "by Email";
            case POST:
                return "by Post";
            default:
                throw new IllegalArgumentException("Unknown application notice channel " + channel);
        }
    }
}
