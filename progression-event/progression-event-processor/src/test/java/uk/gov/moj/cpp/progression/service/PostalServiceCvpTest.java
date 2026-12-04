package uk.gov.moj.cpp.progression.service;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.quality.Strictness.LENIENT;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory;
import uk.gov.moj.cpp.progression.common.BookingTypeDetails;
import uk.gov.moj.cpp.progression.domain.PostalAddressee;
import uk.gov.moj.cpp.progression.domain.PostalNotification;
import uk.gov.moj.cpp.progression.service.dto.CvpBooking;

import java.time.LocalDate;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;

/**
 * The render payload carries the CVP booking; without one it is unchanged.
 */
@MockitoSettings(strictness = LENIENT)
@ExtendWith(MockitoExtension.class)
class PostalServiceCvpTest {

    private static final String NUMBER = "00000 000000";
    private static final String LINK = "https://example.invalid/cvp/room-1";
    private static final String PIN = "000000-pin";

    @Spy
    private final ObjectToJsonObjectConverter objectToJsonObjectConverter = new ObjectToJsonObjectConverter(new ObjectMapperProducer().objectMapper());
    @Spy
    private Enveloper enveloper = EnveloperFactory.createEnveloper();
    @Mock
    private Sender sender;
    @Mock
    private DocumentGeneratorService documentGeneratorService;
    @Mock
    private RefDataService referenceDataService;
    @InjectMocks
    private PostalService postalService;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPutTheTelephoneCvpBookingOnHearingCourtDetails(final boolean isWelsh) {
        final JsonObject hearingCourtDetails = hearingCourtDetails(isWelsh, telephoneCvp());

        assertThat(hearingCourtDetails.getString("bookingType"), is("TELCVP"));
        assertThat(hearingCourtDetails.getString("telephoneNumber"), is(NUMBER));
        assertThat(hearingCourtDetails.getString("pin"), is(PIN));
        assertThat(hearingCourtDetails.containsKey("joiningLink"), is(false));
        // the template hides the address for a remote hearing; progression keeps the payload additive
        assertThat(hearingCourtDetails.containsKey("courtAddress"), is(true));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPutTheVideoCvpBookingOnHearingCourtDetails(final boolean isWelsh) {
        final JsonObject hearingCourtDetails = hearingCourtDetails(isWelsh,
                CvpBooking.of("VIDCVP", BookingTypeDetails.bookingTypeDetails().withJoiningLink(LINK).withPin(PIN).build()).orElseThrow());

        assertThat(hearingCourtDetails.getString("bookingType"), is("VIDCVP"));
        assertThat(hearingCourtDetails.getString("joiningLink"), is(LINK));
        assertThat(hearingCourtDetails.getString("pin"), is(PIN));
        assertThat(hearingCourtDetails.containsKey("telephoneNumber"), is(false));
    }

    @Test
    void shouldLeaveHearingCourtDetailsAsTodayWithNoBookingType() {
        final JsonObject hearingCourtDetails = hearingCourtDetails(false, null);

        assertThat(hearingCourtDetails.containsKey("bookingType"), is(false));
        assertThat(hearingCourtDetails.containsKey("telephoneNumber"), is(false));
        assertThat(hearingCourtDetails.containsKey("joiningLink"), is(false));
        assertThat(hearingCourtDetails.containsKey("pin"), is(false));
    }

    private static CvpBooking telephoneCvp() {
        return CvpBooking.of("TELCVP", BookingTypeDetails.bookingTypeDetails().withTelephoneNumber(NUMBER).withPin(PIN).build()).orElseThrow();
    }

    private JsonObject hearingCourtDetails(final boolean isWelsh, final CvpBooking cvpBooking) {
        return objectToJsonObjectConverter.convert(build(isWelsh, cvpBooking)).getJsonObject("hearingCourtDetails");
    }

    private PostalNotification build(final boolean isWelsh, final CvpBooking cvpBooking) {
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(randomUUID())
                .withApplicationReference("APPREF0001")
                .withType(CourtApplicationType.courtApplicationType().withCode("MC80527").withType("Statutory declaration").build())
                .withApplicant(CourtApplicationParty.courtApplicationParty().withId(randomUUID())
                        .withPersonDetails(Person.person().withFirstName("Test").withLastName("Applicant").build()).build())
                .build();
        final CourtCentre courtCentre = CourtCentre.courtCentre().withId(randomUUID()).withName("Test Court Centre")
                .withAddress(Address.address().withAddress1("Test Address 1").withPostcode("AA1 1AA").build()).build();

        return postalService.buildPostalNotification("2027-01-18", "10:00 AM", courtApplication.getApplicationReference(),
                courtApplication.getType().getType(), null, null, null, courtCentre, isWelsh ? "Canolfan Llys Prawf" : null, isWelsh,
                createObjectBuilder().build(), courtApplication.getApplicant(), JurisdictionType.MAGISTRATES, null, courtApplication, "Test Applicant",
                "", PostalAddressee.builder().build(), false, LocalDate.now(), cvpBooking);
    }
}
