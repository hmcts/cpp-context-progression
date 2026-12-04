package uk.gov.moj.cpp.progression.aggregate;

import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.CourtApplicationType.courtApplicationType;
import static uk.gov.justice.core.courts.LinkType.LINKED;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationProceedingsInitiated;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtHearingRequest;
import uk.gov.justice.core.courts.InitiateCourtApplicationProceedings;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.SendNotificationForApplicationInitiated;
import uk.gov.justice.core.courts.SendNotificationForAutoApplicationInitiated;
import uk.gov.moj.cpp.progression.common.BookingTypeDetails;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The CVP booking is recorded per hearing id and attached only to notices for that hearing.
 */
class ApplicationAggregateCvpBookingTest {

    private static final String TELCVP = "TELCVP";
    private static final String VIDCVP = "VIDCVP";
    private static final BookingTypeDetails TELEPHONE_DETAILS = BookingTypeDetails.bookingTypeDetails()
            .withTelephoneNumber("00000 000000").withPin("000000").build();
    private static final BookingTypeDetails VIDEO_DETAILS = BookingTypeDetails.bookingTypeDetails()
            .withJoiningLink("https://example.invalid/cvp/room-1").withPin("000000").build();

    private ApplicationAggregate aggregate;
    private CourtApplication application;
    private UUID hearingId;

    @BeforeEach
    void setUp() {
        aggregate = new ApplicationAggregate();
        hearingId = randomUUID();
        application = courtApplication()
                .withId(randomUUID())
                .withType(courtApplicationType().withCode("MC80527").withLinkType(LINKED).build())
                .build();
    }

    @Test
    void shouldPutBookingTypeDetailsOnTheInitiatedEvent() {
        final List<Object> events = initiate(TELCVP, TELEPHONE_DETAILS);

        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) events.get(0);
        assertThat(initiated.getBookingTypeDetails(), is(TELEPHONE_DETAILS));
        assertThat(initiated.getCourtHearing().getBookingType(), is(TELCVP));
        assertThat(initiated.getCourtHearing().getId(), is(hearingId));
    }

    @Test
    void shouldAttachRecordedTelephoneDetailsToTheAutoNotificationForThatHearing() {
        initiate(TELCVP, TELEPHONE_DETAILS);

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(hearingId);

        assertThat(event.getHearingId(), is(hearingId));
        assertThat(event.getBookingType(), is(TELCVP));
        assertThat(event.getBookingTypeDetails(), is(TELEPHONE_DETAILS));
    }

    @Test
    void shouldAttachRecordedVideoDetailsToTheAutoNotificationForThatHearing() {
        initiate(VIDCVP, VIDEO_DETAILS);

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(hearingId);

        assertThat(event.getBookingType(), is(VIDCVP));
        assertThat(event.getBookingTypeDetails(), is(VIDEO_DETAILS));
    }

    @Test
    void shouldNotAttachDetailsToANoticeForAnotherHearing() {
        initiate(TELCVP, TELEPHONE_DETAILS);
        final UUID nextHearingId = randomUUID();

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(nextHearingId);

        assertThat(event.getHearingId(), is(nextHearingId));
        assertThat(event.getBookingType(), is(nullValue()));
        assertThat(event.getBookingTypeDetails(), is(nullValue()));
    }

    @Test
    void shouldNotAttachDetailsWhenTheHearingIdIsUnknown() {
        initiate(TELCVP, TELEPHONE_DETAILS);

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(null);

        assertThat(event.getBookingType(), is(nullValue()));
        assertThat(event.getBookingTypeDetails(), is(nullValue()));
    }

    @Test
    void shouldReadAnOldInitiatedEventWithoutDetailsAsNoBookingType() {
        aggregate.apply(CourtApplicationProceedingsInitiated.courtApplicationProceedingsInitiated()
                .withCourtApplication(application)
                .withCourtHearing(CourtHearingRequest.courtHearingRequest().withId(hearingId).withBookingType("Video").build())
                .build());

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(hearingId);

        assertThat(event.getBookingType(), is(nullValue()));
        assertThat(event.getBookingTypeDetails(), is(nullValue()));
    }

    @Test
    void shouldNotRecordDetailsWhenTheBookingTypeIsNotCvp() {
        aggregate.apply(CourtApplicationProceedingsInitiated.courtApplicationProceedingsInitiated()
                .withCourtApplication(application)
                .withCourtHearing(CourtHearingRequest.courtHearingRequest().withId(hearingId).withBookingType("Video").build())
                .withBookingTypeDetails(VIDEO_DETAILS)
                .build());

        final SendNotificationForAutoApplicationInitiated event = autoNotificationFor(hearingId);

        assertThat(event.getBookingTypeDetails(), is(nullValue()));
    }

    @Test
    void shouldAttachRecordedDetailsToTheCreationTimeNotice() {
        initiate(VIDCVP, VIDEO_DETAILS);

        final List<Object> events = aggregate.sendNotificationForApplication(SendNotificationForApplicationInitiated
                .sendNotificationForApplicationInitiated()
                .withCourtApplication(application)
                .withIsBoxWorkRequest(false)
                .build()).collect(toList());

        final SendNotificationForApplicationInitiated event = (SendNotificationForApplicationInitiated) events.get(0);
        assertThat(event.getCourtHearing().getBookingType(), is(VIDCVP));
        assertThat(event.getBookingTypeDetails(), is(VIDEO_DETAILS));
    }

    @Test
    void shouldNotAttachDetailsToTheCreationTimeNoticeWithoutCvp() {
        initiate(null, null);

        final List<Object> events = aggregate.sendNotificationForApplication(SendNotificationForApplicationInitiated
                .sendNotificationForApplicationInitiated()
                .withCourtApplication(application)
                .withIsBoxWorkRequest(false)
                .build()).collect(toList());

        assertThat(((SendNotificationForApplicationInitiated) events.get(0)).getBookingTypeDetails(), is(nullValue()));
    }

    private List<Object> initiate(final String bookingType, final BookingTypeDetails details) {
        return aggregate.initiateCourtApplicationProceedings(InitiateCourtApplicationProceedings.initiateCourtApplicationProceedings()
                        .withCourtApplication(application)
                        .withCourtHearing(CourtHearingRequest.courtHearingRequest().withId(hearingId).withBookingType(bookingType).build())
                        .withBookingTypeDetails(details)
                        .withSummonsApprovalRequired(false)
                        .build(), true, false)
                .collect(toList());
    }

    private SendNotificationForAutoApplicationInitiated autoNotificationFor(final UUID confirmedHearingId) {
        final List<Object> events = aggregate.sendNotificationForAutoApplication(application,
                        CourtCentre.courtCentre().withId(randomUUID()).build(), JurisdictionType.MAGISTRATES,
                        "2026-12-08T10:00:00.000Z", confirmedHearingId)
                .collect(toList());
        return (SendNotificationForAutoApplicationInitiated) events.get(0);
    }
}
