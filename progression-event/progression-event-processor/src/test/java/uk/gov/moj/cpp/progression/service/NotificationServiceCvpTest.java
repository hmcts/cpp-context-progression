package uk.gov.moj.cpp.progression.service;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.quality.Strictness.LENIENT;
import static uk.gov.justice.core.courts.SendNotificationForAutoApplicationInitiated.sendNotificationForAutoApplicationInitiated;
import static uk.gov.justice.core.courts.SummonsTemplateType.NOT_APPLICABLE;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUIDAndName;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.ContactNumber;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.DocumentCategory;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Material;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.SendNotificationForAutoApplicationInitiated;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory;
import uk.gov.moj.cpp.progression.common.BookingTypeDetails;
import uk.gov.moj.cpp.progression.common.CourtApplicationPartyType;
import uk.gov.moj.cpp.progression.domain.PostalAddressee;
import uk.gov.moj.cpp.progression.domain.PostalNotification;
import uk.gov.moj.cpp.progression.material.client.MaterialUrlGenerator;
import uk.gov.moj.cpp.progression.service.dto.CvpBooking;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.json.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;

/**
 * The CVP booking reaches the notice; the email keeps the court name, blanks the address and has no joining details.
 */
@MockitoSettings(strictness = LENIENT)
@ExtendWith(MockitoExtension.class)
class NotificationServiceCvpTest {

    private static final String APPLICATION_TEMPLATE_ID = "47705b45-fbdc-44ec-9fe5-ff89b707e6ce";
    private static final String NUMBER = "00000 000000";
    private static final String LINK = "https://example.invalid/cvp/room-1";
    private static final String PIN = "000000";
    private static final String APPLICANT_EMAIL = "applicant@example.invalid";

    private final JsonEnvelope envelope = envelopeFrom(metadataWithRandomUUIDAndName(), createObjectBuilder().build());
    private final ZonedDateTime hearingDateTime = ZonedDateTime.of(LocalDate.of(2027, 1, 18), LocalTime.of(10, 0), ZoneId.of("UTC"));
    private final CourtCentre courtCentre = CourtCentre.courtCentre().withId(randomUUID()).withName("Test Court Centre").withAddress(Address.address()
            .withAddress1("Test Address 1").withAddress2("Test Address 2").withAddress3("Test Address 3").withPostcode("AA1 1AA").build()).build();
    private final UUID applicationId = randomUUID();

    @Spy
    private Enveloper enveloper = EnveloperFactory.createEnveloper();
    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;
    @Mock
    private Sender sender;
    @Mock
    private SystemIdMapperService systemIdMapperService;
    @Mock
    private ApplicationParameters applicationParameters;
    @Mock
    private PostalService postalService;
    @Mock
    private DocumentGeneratorService documentGeneratorService;
    @Mock
    private MaterialUrlGenerator materialUrlGenerator;
    @Mock
    private DefenceService defenceService;
    @Mock
    private ProgressionService progressionService;
    @Mock
    private CourtApplicationService courtApplicationService;
    @InjectMocks
    private NotificationService notificationService;

    @Captor
    private ArgumentCaptor<JsonEnvelope> sentCaptor;

    @BeforeEach
    void setUp() {
        setField(objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());
        when(applicationParameters.getApplicationTemplateId()).thenReturn(APPLICATION_TEMPLATE_ID);
        when(postalService.getPostalNotificationForCourtApplicationParty(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(PostalNotification.builder()
                .withApplicantName("test")
                .withAddressee(PostalAddressee.builder().withCourtApplicationPartyId(randomUUID()).withCourtApplicationPartyType(CourtApplicationPartyType.PERSON).build())
                .build());
        final UUID materialId = randomUUID();
        when(documentGeneratorService.generateDocument(any(), any(JsonObject.class), eq(PostalService.POSTAL_NOTIFICATION), any(), any(), any(UUID.class), anyBoolean())).thenReturn(materialId);
        when(materialUrlGenerator.pdfFileStreamUrlFor(materialId)).thenReturn("http://localhost:8080/material/asPdf");
        when(postalService.courtDocument(any(), any(), any(), any())).thenReturn(courtDocument());
    }

    @Test
    void shouldPassTheTelephoneCvpBookingToTheNoticeAndSendTheEmailWithoutTheCourtAddress() {
        notificationService.sendNotificationForAutoApplication(envelope, autoNotification("TELCVP",
                BookingTypeDetails.bookingTypeDetails().withTelephoneNumber(NUMBER).withPin(PIN).build()));

        verify(postalService).getPostalNotificationForCourtApplicationParty(eq(envelope), anyString(), anyString(), any(), any(), any(), any(), any(),
                eq(courtCentre), any(), eq(JurisdictionType.MAGISTRATES), any(), any(), anyString(), any(), any(), any(),
                argThat((CvpBooking cvp) -> cvp != null && "TELCVP".equals(cvp.getBookingType()) && NUMBER.equals(cvp.getTelephoneNumber())
                        && PIN.equals(cvp.getPin()) && cvp.getJoiningLink() == null));

        final JsonObject notification = singleEmailNotification();
        assertThat(notification.getString("templateId"), is(APPLICATION_TEMPLATE_ID));
        assertThat(notification.getString("materialUrl"), is("http://localhost:8080/material/asPdf"));
        assertRemoteHearingEmail(notification.getJsonObject("personalisation"));
    }

    @Test
    void shouldSendTheVideoCvpEmailWithoutTheCourtAddressOrTheLink() {
        notificationService.sendNotificationForAutoApplication(envelope, autoNotification("VIDCVP",
                BookingTypeDetails.bookingTypeDetails().withJoiningLink(LINK).withPin(PIN).build()));

        final JsonObject notification = singleEmailNotification();
        assertThat(notification.getString("templateId"), is(APPLICATION_TEMPLATE_ID));
        assertRemoteHearingEmail(notification.getJsonObject("personalisation"));
    }

    @Test
    void shouldKeepTheFaceToFaceNoticeAndEmailWhenThereIsNoBookingType() {
        notificationService.sendNotificationForAutoApplication(envelope, autoNotification(null, null));

        verify(postalService).getPostalNotificationForCourtApplicationParty(eq(envelope), anyString(), anyString(), any(), any(), any(), any(), any(),
                eq(courtCentre), any(), any(), any(), any(), anyString(), any(), any(), any(), isNull());
        final JsonObject notification = singleEmailNotification();
        assertThat(notification.getString("templateId"), is(APPLICATION_TEMPLATE_ID));
        final JsonObject personalisation = notification.getJsonObject("personalisation");
        assertThat(personalisation.getString("courtCentreName"), is("Test Court Centre"));
        assertThat(personalisation.getString("address1"), is("Test Address 1"));
        assertThat(personalisation.getString("address2"), is("Test Address 2"));
        assertThat(personalisation.getString("address3"), is("Test Address 3 AA1 1AA"));
    }

    @Test
    void shouldPassTheCvpBookingToTheCreationPathNoticeAndBlankTheAddressOnItsEmail() {
        final CvpBooking cvpBooking = CvpBooking.of("TELCVP", BookingTypeDetails.bookingTypeDetails().withTelephoneNumber(NUMBER).withPin(PIN).build()).orElseThrow();

        notificationService.sendNotification(envelope, courtApplication(), false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false, cvpBooking);

        verify(postalService).getPostalNotificationForCourtApplicationParty(eq(envelope), anyString(), anyString(), any(), any(), any(), any(), any(),
                eq(courtCentre), any(), any(), any(), any(), anyString(), any(), any(), any(), eq(cvpBooking));
        final JsonObject notification = singleEmailNotification();
        assertThat(notification.getString("templateId"), is(APPLICATION_TEMPLATE_ID));
        assertRemoteHearingEmail(notification.getJsonObject("personalisation"));
    }

    @Test
    void shouldNotTreatANonCvpBookingTypeAsRemote() {
        assertThat(CvpBooking.of("INTER", BookingTypeDetails.bookingTypeDetails().withPin(PIN).build()).isPresent(), is(false));
        assertThat(CvpBooking.of("TELCVP", null).isPresent(), is(false));
        assertThat(CvpBooking.of("VIDCVP", BookingTypeDetails.bookingTypeDetails().withJoiningLink(LINK).withPin(PIN).build()).orElseThrow().getTelephoneNumber(), nullValue());
    }

    /**
     * Court name kept, address lines blank, no joining details.
     */
    private static void assertRemoteHearingEmail(final JsonObject personalisation) {
        assertThat(personalisation.getString("application_reference"), is("APPREF0001"));
        assertThat(personalisation.getString("courtCentreName"), is("Test Court Centre"));
        assertThat(personalisation.getString("address1"), is(""));
        assertThat(personalisation.getString("address2"), is(""));
        assertThat(personalisation.getString("address3"), is(""));
        assertThat(personalisation.toString(), not(containsString("Test Address")));
        assertThat(personalisation.toString(), not(containsString(NUMBER)));
        assertThat(personalisation.toString(), not(containsString(LINK)));
        assertThat(personalisation.containsKey("pin"), is(false));
    }


    private JsonObject singleEmailNotification() {
        final List<JsonEnvelope> emails = emailCommands();
        assertThat(emails, hasSize(1));
        return emails.get(0).payloadAsJsonObject().getJsonArray("notifications").getJsonObject(0);
    }

    private List<JsonEnvelope> emailCommands() {
        verify(sender, atLeastOnce()).send(sentCaptor.capture());
        return sentCaptor.getAllValues().stream()
                .filter(sent -> "progression.command.email".equals(sent.metadata().name()))
                .collect(Collectors.toList());
    }

    private SendNotificationForAutoApplicationInitiated autoNotification(final String bookingType, final BookingTypeDetails details) {
        return sendNotificationForAutoApplicationInitiated()
                .withCourtApplication(courtApplication())
                .withIsWelshTranslationRequired(false)
                .withCourtCentre(courtCentre)
                .withJurisdictionType(JurisdictionType.MAGISTRATES)
                .withIsAmended(false)
                .withHearingStartDateTime(hearingDateTime.toString())
                .withIssueDate(LocalDate.now())
                .withHearingId(randomUUID())
                .withBookingType(bookingType)
                .withBookingTypeDetails(details)
                .build();
    }

    private CourtApplication courtApplication() {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("APPREF0001")
                .withType(CourtApplicationType.courtApplicationType().withCode("MC80527").withType("Statutory declaration")
                        .withSummonsTemplateType(NOT_APPLICABLE).withAppealFlag(false).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withId(randomUUID())
                        .withPersonDetails(Person.person().withFirstName("Test").withLastName("Applicant")
                                .withContact(ContactNumber.contactNumber().withPrimaryEmail(APPLICANT_EMAIL).build())
                                .build())
                        .build())
                .build();
    }

    private static CourtDocument courtDocument() {
        return CourtDocument.courtDocument()
                .withCourtDocumentId(randomUUID())
                .withDocumentTypeId(randomUUID())
                .withDocumentTypeDescription("Test document")
                .withMaterials(singletonList(Material.material().withId(randomUUID()).withUploadDateTime(ZonedDateTime.now()).withName(PostalService.POSTAL_NOTIFICATION).build()))
                .withDocumentCategory(DocumentCategory.documentCategory().build())
                .withName(PostalService.POSTAL_NOTIFICATION)
                .withMimeType("application/pdf")
                .build();
    }
}
