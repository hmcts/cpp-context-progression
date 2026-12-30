package uk.gov.moj.cpp.progression.service;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.util.Collections.singletonList;
import static java.util.Objects.nonNull;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static javax.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.hamcrest.MockitoHamcrest.argThat;
import static org.mockito.quality.Strictness.LENIENT;
import static uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.core.courts.SendNotificationForAutoApplicationInitiated.sendNotificationForAutoApplicationInitiated;
import static uk.gov.justice.core.courts.SummonsTemplateType.NOT_APPLICABLE;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.spi.DefaultJsonMetadata.metadataBuilder;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMatcher.jsonEnvelope;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMetadataMatcher.metadata;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMetadataMatcher.withMetadataEnvelopedFrom;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopePayloadMatcher.payloadIsJson;
import static uk.gov.justice.services.test.utils.core.messaging.JsonEnvelopeBuilder.envelope;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUIDAndName;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.progression.domain.event.email.PartyType.CASE;
import static uk.gov.moj.cpp.progression.utils.TestUtils.TEST_PROSECUTION_AUTHORITY_ADDRESS_LINE1;
import static uk.gov.moj.cpp.progression.utils.TestUtils.TEST_PROSECUTION_AUTHORITY_ADDRESS_POSTCODE;
import static uk.gov.moj.cpp.progression.utils.TestUtils.buildCourtApplicationPartyWithLegalEntity;
import static uk.gov.moj.cpp.progression.utils.TestUtils.buildCourtApplicationPartyWithPersonDefendant;
import static uk.gov.moj.cpp.progression.utils.TestUtils.buildDefendantWithLegalEntity;
import static uk.gov.moj.cpp.progression.utils.TestUtils.buildDefendantWithPersonDefendant;
import static uk.gov.moj.cpp.progression.utils.TestUtils.verifyCompanyAddress;
import static uk.gov.moj.cpp.progression.utils.TestUtils.verifyCompanyEmail;
import static uk.gov.moj.cpp.progression.utils.TestUtils.verifyPersonAddress;
import static uk.gov.moj.cpp.progression.utils.TestUtils.verifyPersonEmail;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.CaseSubjects;
import uk.gov.justice.core.courts.CivilOffence;
import uk.gov.justice.core.courts.ContactNumber;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.DocumentCategory;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.LegalEntityDefendant;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Material;
import uk.gov.justice.core.courts.MaterialDetails;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.Personalisation;
import uk.gov.justice.core.courts.ProsecutingAuthority;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.SendNotificationForAutoApplicationInitiated;
import uk.gov.justice.core.courts.notification.EmailChannel;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory;
import uk.gov.moj.cpp.progression.material.client.MaterialUrlGenerator;
import uk.gov.moj.cpp.progression.common.CourtApplicationPartyType;
import uk.gov.moj.cpp.progression.domain.PostalAddressee;
import uk.gov.moj.cpp.progression.domain.PostalNotification;
import uk.gov.moj.cpp.progression.service.payloads.AssociatedDefenceOrganisation;
import uk.gov.moj.cpp.progression.service.payloads.DefenceOrganisationAddress;
import uk.gov.moj.cpp.progression.value.object.CPSNotificationVO;
import uk.gov.moj.cpp.progression.value.object.CaseVO;
import uk.gov.moj.cpp.progression.value.object.DefenceOrganisationVO;
import uk.gov.moj.cpp.progression.value.object.DefendantVO;
import uk.gov.moj.cpp.progression.value.object.EmailTemplateType;
import uk.gov.moj.cpp.progression.value.object.HearingVO;
import uk.gov.moj.cpp.progression.utils.LogCapture;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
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
import org.powermock.reflect.Whitebox;

@MockitoSettings(strictness = LENIENT)
@ExtendWith(MockitoExtension.class)
public class NotificationServiceTest {

    private static final String WELSH_TRANSLATION_REQUIRED = "welshTranslationRequired";
    private static final String MASTER_DEFENDANT_ID = "masterDefendantId";
    private static final String DEFENDANT_NAME = "defendantName";
    private static final String CASE_URN = "caseURN";
    private static final String PROGRESSION_COMMAND_EMAIL = "progression.command.email";
    private static final String PROGRESSION_COMMAND_COURT_DOCUMENT = "progression.command.create-court-document";
    private static final String PUBLIC_PROGRESSION_WELSH_TRANSLATION_REQUIRED = "public.progression.welsh-translation-required";
    private final JsonEnvelope envelope = envelopeFrom(metadataWithRandomUUIDAndName(), createObjectBuilder().build());

    private UUID caseId;

    private UUID materialId;

    private UUID notificationId;

    private UUID applicationId;

    @Spy
    private Enveloper enveloper = EnveloperFactory.createEnveloper();

    @Mock
    private SystemIdMapperService systemIdMapperService;

    @Mock
    private Sender sender;

    @Mock
    private ApplicationParameters applicationParameters;

    @Mock
    private CpsRestNotificationService cpsRestNotificationService;

    @InjectMocks
    private MaterialService materialService;

    @Mock
    private Requester requester;

    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @InjectMocks
    private NotificationService notificationService;

    @Captor
    private ArgumentCaptor<JsonEnvelope> envelopeArgumentCaptor;

    @Captor
    private ArgumentCaptor<String> apiNotificationArgumentCaptor;

    @Mock
    private JsonEnvelope envelope1;

    @Mock
    private DefenceService defenceService;

    @Mock
    private PostalService postalService;

    @Mock
    private MaterialUrlGenerator materialUrlGenerator;
    @Mock
    private DocumentGeneratorService documentGeneratorService;

    @Mock
    private RefDataService referenceDataService;

    @Mock
    private CourtApplicationService courtApplicationService;

    @Mock
    private ProgressionService progressionService;

    @Mock
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    private final ZonedDateTime hearingDateTime = ZonedDateTime.of(LocalDate.of(2019, 06, 18), LocalTime.of(14, 45), ZoneId.of("UTC"));

    private CourtCentre courtCentre = CourtCentre.courtCentre().withName("Test Court Centre").withAddress(Address.address()
            .withAddress1("Test Address 1")
            .withAddress2("Test Address 2")
            .withAddress3("Test Address 3")
            .withPostcode("AS1 1DF").build()).build();
    private final UUID courtApplicationPartyId = randomUUID();
    private final PostalNotification postalNotification = PostalNotification.builder()
            .withApplicantName("test")
            .withAddressee(PostalAddressee.builder().withCourtApplicationPartyId(courtApplicationPartyId).withCourtApplicationPartyType(CourtApplicationPartyType.PERSON).build()).build();

    final ProsecutingAuthority prosecutingAuthority = createProsecutorAuthority(UUID.randomUUID(), "informant@test.com");

    @BeforeEach
    public void setUp() {
        this.caseId = randomUUID();
        this.materialId = randomUUID();
        this.notificationId = randomUUID();
        this.applicationId = randomUUID();
        this.materialService = new MaterialService();
        setField(this.objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());


        when(postalService.getPostalNotificationForCourtApplicationParty(any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any())).thenReturn(postalNotification);

        when(postalService.getPostalNotificationForProsecutor(any(), any(), any())).thenReturn(postalNotification);

        final UUID materialId = UUID.randomUUID();
        when(documentGeneratorService.generateDocument(eq(envelope), any(JsonObject.class), eq(PostalService.POSTAL_NOTIFICATION), eq(sender), any(), any(UUID.class), eq(false))).thenReturn(materialId);
        final String materialUrl = "http://localhost:8080/material/asPdf";
        when(materialUrlGenerator.pdfFileStreamUrlFor(materialId)).thenReturn(materialUrl);
    }

    @Test
    public void shouldExecutePrint() {
        final UUID notificationId = randomUUID();

        doNothing().when(systemIdMapperService).mapNotificationIdToCaseId(caseId, notificationId);

        notificationService.sendLetter(envelope, notificationId, caseId, null, materialId, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName("progression.command.print"),
                payloadIsJson(allOf(
                        withJsonPath("$.caseId", equalTo(caseId.toString())),
                        withJsonPath("$.notificationId", equalTo(notificationId.toString())),
                        withJsonPath("$.materialId", equalTo(materialId.toString())))
                ))));
    }

    @Test
    public void shouldSendEmailWithNotificationIdWithoutLoggingEmailOrPersonalisation() {
        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            notificationService.sendEmail(envelope, notificationId, caseId, null, materialId, singletonList(emailChannelWithPersonalData()));
            logged = logCapture.output();
        }

        verifyEmailCommandSentWithPersonalData();
        assertThat(logged, containsString(notificationId.toString()));
        assertThat(logged, containsString(caseId.toString()));
        assertThat(logged, containsString(materialId.toString()));
        assertNoPersonalDataIn(logged);
    }

    @Test
    public void shouldSendEmailWithGeneratedNotificationIdWithoutLoggingEmailOrPersonalisation() {
        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            notificationService.sendEmail(envelope, null, applicationId, null, singletonList(emailChannelWithPersonalData()));
            logged = logCapture.output();
        }

        verifyEmailCommandSentWithPersonalData();
        final ArgumentCaptor<UUID> generatedNotificationId = ArgumentCaptor.forClass(UUID.class);
        verify(systemIdMapperService).mapNotificationIdToApplicationId(eq(applicationId), generatedNotificationId.capture());
        assertThat(logged, containsString(generatedNotificationId.getValue().toString()));
        assertThat(logged, containsString(applicationId.toString()));
        assertNoPersonalDataIn(logged);
    }

    private EmailChannel emailChannelWithPersonalData() {
        return EmailChannel.emailChannel()
                .withTemplateId(randomUUID())
                .withSendToAddress("recipient@test.com")
                .withReplyToAddress("replyto@test.com")
                .withPersonalisation(Personalisation.personalisation().withAdditionalProperty("defendantName", "Fred Smith").build())
                .build();
    }

    private void verifyEmailCommandSentWithPersonalData() {
        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(allOf(
                        withJsonPath("$.notifications[0].sendToAddress", equalTo("recipient@test.com")),
                        withJsonPath("$.notifications[0].replyToAddress", equalTo("replyto@test.com")),
                        withJsonPath("$.notifications[0].personalisation.defendantName", equalTo("Fred Smith")))))));
    }

    private void assertNoPersonalDataIn(final String logged) {
        assertThat(logged, not(containsString("recipient@test.com")));
        assertThat(logged, not(containsString("replyto@test.com")));
        assertThat(logged, not(containsString("Fred Smith")));
    }

    @Test
    public void shouldRecordPrintRecordFailure() {
        final UUID notificationId = randomUUID();
        final String failedTime = ZonedDateTimes.toString(new UtcClock().now());
        final String errorMessage = "error message";
        final int statusCode = SC_NOT_FOUND;

        final JsonEnvelope eventEnvelope = envelope()
                .with(metadataBuilder()
                        .withName("public.notificationnotify.events.notification-failed")
                        .withId(randomUUID()))
                .withPayloadOf(notificationId, "notificationId")
                .withPayloadOf(failedTime, "failedTime")
                .withPayloadOf(errorMessage, "errorMessage")
                .withPayloadOf(statusCode, "statusCode")
                .build();

        notificationService.recordNotificationRequestFailure(eventEnvelope, caseId, CASE);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(eventEnvelope).withName("progression.command.record-notification-request-failure"),
                payloadIsJson(allOf(
                        withJsonPath("$.notificationId", equalTo(notificationId.toString())),
                        withJsonPath("$.caseId", equalTo(caseId.toString())),
                        withJsonPath("$.failedTime", equalTo(failedTime)),
                        withJsonPath("$.errorMessage", equalTo(errorMessage)),
                        withJsonPath("$.statusCode", equalTo(statusCode)))
                ))));
    }

    @Test
    public void shouldRecordPrintSuccess() {

        final UUID notificationId = randomUUID();

        final String sentTime = ZonedDateTimes.toString(new UtcClock().now());
        final String completedAt = ZonedDateTimes.toString(new UtcClock().now());

        final JsonEnvelope eventEnvelope = envelope()
                .with(metadataBuilder()
                        .withName("public.notificationnotify.events.notification-sent")
                        .withId(randomUUID()))
                .withPayloadOf(notificationId, "notificationId")
                .withPayloadOf(sentTime, "sentTime")
                .withPayloadOf(completedAt, "completedAt")
                .build();

        notificationService.recordNotificationRequestSuccess(eventEnvelope, caseId, CASE);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(eventEnvelope).withName("progression.command.record-notification-request-success"),
                payloadIsJson(allOf(
                        withJsonPath("$.notificationId", equalTo(notificationId.toString())),
                        withJsonPath("$.caseId", equalTo(caseId.toString())),
                        withJsonPath("$.sentTime", equalTo(sentTime)),
                        withJsonPath("$.completedAt", equalTo(completedAt))
                        )
                ))));
    }

    @Test
    public void shouldRecordSuccess_CompletedTimeNotAvailable() {

        final UUID notificationId = randomUUID();

        final String sentTime = ZonedDateTimes.toString(new UtcClock().now());

        final JsonEnvelope eventEnvelope = envelope()
                .with(metadataBuilder()
                        .withName("public.notificationnotify.events.notification-sent")
                        .withId(randomUUID()))
                .withPayloadOf(notificationId, "notificationId")
                .withPayloadOf(sentTime, "sentTime")
                .build();

        notificationService.recordNotificationRequestSuccess(eventEnvelope, caseId, CASE);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(eventEnvelope).withName("progression.command.record-notification-request-success"),
                payloadIsJson(allOf(
                        withJsonPath("$.notificationId", equalTo(notificationId.toString())),
                        withJsonPath("$.caseId", equalTo(caseId.toString())),
                        withJsonPath("$.sentTime", equalTo(sentTime)),
                        withoutJsonPath("$.completedAt"))
                ))));
    }

    @Test
    public void shouldRecordPrintRequestAcceptedCommand() {

        final ZonedDateTime acceptedTime = ZonedDateTime.now();

        final JsonEnvelope sourceEnvelope = envelope()
                .with(metadataBuilder()
                        .withName("progression.event.print-requested")
                        .withId(randomUUID())
                        .createdAt(acceptedTime)
                )
                .withPayloadOf(notificationId, "notificationId")
                .withPayloadOf(caseId, "caseId")
                .withPayloadOf(materialId, "materialId")
                .build();

        notificationService.recordPrintRequestAccepted(sourceEnvelope);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(sourceEnvelope).withName("progression.command.record-notification-request-accepted"),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.notificationId", equalTo(notificationId.toString())),
                                withJsonPath("$.caseId", equalTo(caseId.toString())),
                                withJsonPath("$.acceptedTime", equalTo(ZonedDateTimes.toString(acceptedTime)))
                        )))));

    }

    @Test
    public void sendNotificationForTheApplicant() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);
        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com")))))));
    }

    @Test
    public void sendNotificationOnlyOneWhenTheInformantAndApplicantIsSame() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplicationParty informantCourtApplicationParty = buildCourtApplicationParty(UUID.randomUUID(), "informant@test.com");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(true)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(informantCourtApplicationParty)
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));
    }

    @Test
    public void sendNotificationOnlyOneWhenTheInformantAndRespondentsIsSame() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplicationParty informantCourtApplicationParty = buildCourtApplicationParty(UUID.randomUUID(), "informant@test.com");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(true)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withId(applicationId)
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withMasterDefendantId(UUID.randomUUID())
                                .build())
                        .build())
                .withRespondents(List.of(informantCourtApplicationParty))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));
    }

    private CourtApplicationParty buildCourtApplicationParty(final UUID prosecutionAuthorityId, String email) {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withProsecutingAuthority(createProsecutorAuthority(prosecutionAuthorityId, email))
                .build();
    }

    private static ProsecutingAuthority createProsecutorAuthority(final UUID prosecutionAuthorityId, final String email) {
        return ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withProsecutionAuthorityCode("Code_" + prosecutionAuthorityId.toString())
                .withAddress(Address.address()
                        .withAddress1(TEST_PROSECUTION_AUTHORITY_ADDRESS_LINE1)
                        .withPostcode(TEST_PROSECUTION_AUTHORITY_ADDRESS_POSTCODE)
                        .build())
                .withContact(ContactNumber.contactNumber()
                        .withPrimaryEmail(email)
                        .build())
                .build();
    }

    @Test
    public void sendNotificationForTheApplicantAmend() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplicationParty informantCourtApplicationParty = buildCourtApplicationParty(UUID.randomUUID(), "informant@test.com");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(true)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, true);

        final UUID materialId = UUID.randomUUID();
        when(documentGeneratorService.generateDocument(eq(envelope), any(JsonObject.class), eq(PostalService.POSTAL_NOTIFICATION), eq(sender), any(), any(UUID.class), eq(false))).thenReturn(materialId);
        final String materialUrl = "http://localhost:8080/material/asPdf";
        when(materialUrlGenerator.pdfFileStreamUrlFor(materialId)).thenReturn(materialUrl);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));

    }

    @Test
    public void sendNotificationForTheApplicantDefendantAndAssociatedToDefenceOrganisationEmail() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        final UUID defendantId = UUID.randomUUID();
        final AssociatedDefenceOrganisation associatedDefenceOrganisation = AssociatedDefenceOrganisation.associatedDefenceOrganisationBuilder()
                .withEmail("defence.org@test.com")
                .build();

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(defenceService.getDefenceOrganisationByDefendantId(envelope, defendantId)).thenReturn(associatedDefenceOrganisation);

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant()
                                        .withDefendantCase(singletonList(DefendantCase.defendantCase().withDefendantId(defendantId).build()))
                                        .withPersonDefendant(
                                                PersonDefendant.personDefendant()
                                                        .withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build())
                                                        .build())
                                        .build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("defence.org@test.com")))))));
    }

    @Test
    public void sendNotificationForTheApplicantDefendantAndAssociatedToDefenceOrganisationPrint() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        final UUID defendantId = UUID.randomUUID();
        final AssociatedDefenceOrganisation associatedDefenceOrganisation = AssociatedDefenceOrganisation.associatedDefenceOrganisationBuilder()
                .withAddress(DefenceOrganisationAddress.defenceOrganisationAddressBuilder().withAddress1("add1").withAddress2("add2").withAddress3("add3").withAddress4("add4").withAddressPostcode("postcode").build())
                .build();

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(defenceService.getDefenceOrganisationByDefendantId(envelope, defendantId)).thenReturn(associatedDefenceOrganisation);

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant()
                                        .withDefendantCase(singletonList(DefendantCase.defendantCase().withDefendantId(defendantId).build()))
                                        .withPersonDefendant(
                                                PersonDefendant.personDefendant()
                                                        .withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build())
                                                        .build())
                                        .build())
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@test.com").build()).build()).build()).build();

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(postalService).getPostalNotificationForCourtApplicationParty(eq(envelope), anyString(), anyString(),
                eq(courtApplication.getApplicationReference()), eq(courtApplication.getType().getType()), eq(courtApplication.getType().getTypeWelsh()),
                eq(courtApplication.getType().getLegislation()), eq(courtApplication.getType().getLegislationWelsh()), eq(courtCentre), eq(courtApplication.getApplicant()),
                eq(JurisdictionType.CROWN), eq(courtApplication.getApplicationParticulars()), eq(courtApplication), anyString(), anyBoolean(), anyBoolean(), any(LocalDate.class));
        verify(postalService).sendPostalNotification(eq(envelope), eq(courtApplication.getId()), any(PostalNotification.class), any(), any());
    }

    @Test
    public void sendNotificationForTheApplicantAsOrganisation() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withPersonDefendant(PersonDefendant.personDefendant().withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build()).build()).build())
                        .withOrganisation(Organisation.organisation().withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@test.com").build()).build())
                        .build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com")))))));
    }

    @Test
    public void sendNotificationForTheApplicantAsDefendant() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withPersonDefendant(PersonDefendant.personDefendant().withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build()).build()).build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com")))))));
    }

    @Test
    public void sendNotificationWhenTheApplicantIsCPSProsecutingAuthority() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@prosecutingauthority.com").build()).build();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(prosecutingAuthority)
                        .build())
                .withCourtApplicationCases(createCourtApplications(prosecutingAuthority.getProsecutionAuthorityId()))
                .build();
        when(referenceDataService.getProsecutorV2(envelope, prosecutingAuthority.getProsecutionAuthorityId(), requester)).thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", true).add("cpsCcEmailAddress", "cps.applicant@cps.gov.uk").build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        // CPS prosecuting authority -> the CPS email (cpsCcEmailAddress) from reference data is used, not the primary email
        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("cps.applicant@cps.gov.uk")))))));
    }

    @Test
    public void sendNotificationForTheApplicantAsNonCPSProsecutingAuthority() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@prosecutingauthority.com").build()).build();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(prosecutingAuthority)
                        .build())
                .withCourtApplicationCases(createCourtApplications(prosecutingAuthority.getProsecutionAuthorityId()))
                .build();
        when(referenceDataService.getProsecutorV2(envelope, prosecutingAuthority.getProsecutionAuthorityId(), requester)).thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", false).build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@prosecutingauthority.com")))))));
    }

    @Test
    public void sendNotificationWhenApplicantIsCPSButCpsCcEmailAddressBlankShouldNotSendEmail() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withAddress(Address.address()
                        .withAddress1(TEST_PROSECUTION_AUTHORITY_ADDRESS_LINE1)
                        .withPostcode(TEST_PROSECUTION_AUTHORITY_ADDRESS_POSTCODE)
                        .build())
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@prosecutingauthority.com").build()).build();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(prosecutingAuthority)
                        .build())
                .withCourtApplicationCases(createCourtApplications(prosecutionAuthorityId))
                .build();
        // CPS, but the CPS email is only whitespace -> trimmed to empty -> filtered out, so no email should be sent
        when(referenceDataService.getProsecutorV2(envelope, prosecutionAuthorityId, requester)).thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", true).add("cpsCcEmailAddress", "   ").build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        // no email command is sent because the CPS email is blank (the primary email is NOT used as a fallback here)
        verify(sender, never()).send(argThat(jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(withJsonPath("$.applicationId")))));
        // instead the postal notification fallback is used, because the applicant has an address
        verify(postalService).sendPostalNotification(eq(envelope), eq(applicationId), any(), any(), any());
    }

    private static List<CourtApplicationCase> createCourtApplications(final UUID prosecutionAuthorityId) {
        return List.of(courtApplicationCase()
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                        .withProsecutionAuthorityId(prosecutionAuthorityId)
                        .build())
                .build());
    }

    @Test
    public void sendNotificationForTheRespondents() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("respondents@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())                         .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false,  courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("respondents@test.com")),
                withJsonPath("$.notifications[0].personalisation.application_reference", equalTo("applicationReference"))
        ))));
    }

    @Test
    public void sendNotificationToRespondentsDefendantAndAssociatedToDefenceOrganisationEmail() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        final UUID defendantId = UUID.randomUUID();
        final AssociatedDefenceOrganisation associatedDefenceOrganisation = AssociatedDefenceOrganisation.associatedDefenceOrganisationBuilder()
                .withEmail("defence.org@test.com")
                .build();

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(defenceService.getDefenceOrganisationByDefendantId(envelope, defendantId)).thenReturn(associatedDefenceOrganisation);
        final UUID prosecutionAuthorityId = randomUUID();

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant()
                                        .withDefendantCase(singletonList(DefendantCase.defendantCase().withDefendantId(defendantId).build()))
                                        .withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("respondents@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().build()).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .build();
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false,  courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(2)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("defence.org@test.com")),
                withJsonPath("$.notifications[0].personalisation.application_reference", equalTo("applicationReference"))
        ))));
    }

    @Test
    public void sendNotificationToRespondentDefendantAndAssociatedToDefenceOrganisationPrint() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        final UUID defendantId = UUID.randomUUID();
        final AssociatedDefenceOrganisation associatedDefenceOrganisation = AssociatedDefenceOrganisation.associatedDefenceOrganisationBuilder()
                .withAddress(DefenceOrganisationAddress.defenceOrganisationAddressBuilder().withAddress1("add1").withAddress2("add2").withAddress3("add3").withAddress4("add4").withAddressPostcode("postcode").build())
                .build();

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(defenceService.getDefenceOrganisationByDefendantId(envelope, defendantId)).thenReturn(associatedDefenceOrganisation);

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant()
                                        .withDefendantCase(singletonList(DefendantCase.defendantCase().withDefendantId(defendantId).build()))
                                        .withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("respondents@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                      .withPersonDetails(Person.person().build()).build())
                .build();

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(postalService).getPostalNotificationForCourtApplicationParty(eq(envelope), anyString(), anyString(),
                eq(courtApplication.getApplicationReference()), eq(courtApplication.getType().getType()), eq(courtApplication.getType().getTypeWelsh()),
                eq(courtApplication.getType().getLegislation()), eq(courtApplication.getType().getLegislationWelsh()), eq(courtCentre), eq(courtApplication.getRespondents().get(0)),
                eq(JurisdictionType.CROWN), eq(courtApplication.getApplicationParticulars()), eq(courtApplication), anyString(), anyBoolean(), anyBoolean(), any(LocalDate.class));
        verify(postalService).sendPostalNotification(eq(envelope), eq(courtApplication.getId()), any(PostalNotification.class), any(), any());
    }

    @Test
    public void sendNotificationForAutoApplicationWhenWelshIsRequired() {
        ArgumentCaptor<Envelope> argumentCaptor = ArgumentCaptor.forClass(Envelope.class);
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID applicantId = randomUUID();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withId(randomUUID())
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withId(applicantId)
                .withMasterDefendant(
                        MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                        Person.person().withFirstName("Test").withLastName("Test")
                                                                .build())
                                                .build())
                                .build())
                .withPersonDetails(
                        Person.person()
                                .withContact(
                                        ContactNumber.contactNumber()
                                                .withPrimaryEmail("applicant@test.com")
                                                .build())
                                .build())
                .build();
        final List<CourtApplicationParty> thirdParties = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("thirdParties@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("URN")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withThirdParties(thirdParties)
                .withApplicant(applicant)
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withRespondents(respondents)
                .build();
        final LocalDate issueDate = LocalDate.now();

        final SendNotificationForAutoApplicationInitiated sendNotificationForAutoApplicationInitiated = sendNotificationForAutoApplicationInitiated()
                .withCourtApplication(courtApplication)
                .withIsWelshTranslationRequired(true)
                .withCourtCentre(courtCentre)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withIsAmended(false)
                .withHearingStartDateTime(hearingDateTime.toString())
                .withIssueDate(issueDate)
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotificationForAutoApplication(envelope, sendNotificationForAutoApplicationInitiated);

        verify(this.sender, times(5)).send(argumentCaptor.capture());

        final List<Envelope> allValues = argumentCaptor.getAllValues();
        assertThat(allValues.get(0).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(1).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(2).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(3).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(4).metadata().name(), is(PUBLIC_PROGRESSION_WELSH_TRANSLATION_REQUIRED));
    }

    @Test
    public void sendNotificationForAutoApplicationForInformant() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID applicantId = randomUUID();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withId(randomUUID())
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withId(applicantId)
                .withMasterDefendant(
                        MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                        Person.person().withFirstName("Test").withLastName("Test")
                                                                .build())
                                                .build())
                                .build())
                .withPersonDetails(
                        Person.person()
                                .withContact(
                                        ContactNumber.contactNumber()
                                                .withPrimaryEmail("applicant@test.com")
                                                .build())
                                .build())
                .build();
        final List<CourtApplicationParty> thirdParties = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("thirdParties@test.com").build()).build()).build());
        final UUID prosecutorId = UUID.randomUUID();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("URN")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).withAppealFlag(true).build())
                .withCourtApplicationCases(getCourtApplicationCases(prosecutorId))
                .withThirdParties(thirdParties)
                .withApplicant(applicant)
                .withRespondents(respondents)
                .build();

        final LocalDate issueDate = LocalDate.now();

        final SendNotificationForAutoApplicationInitiated sendNotificationForAutoApplicationInitiated = sendNotificationForAutoApplicationInitiated()
                .withCourtApplication(courtApplication)
                .withIsWelshTranslationRequired(false)
                .withCourtCentre(courtCentre)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withIsAmended(false)
                .withHearingStartDateTime(hearingDateTime.toString())
                .withIssueDate(issueDate)
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotificationForAutoApplication(envelope, sendNotificationForAutoApplicationInitiated);

        verify(this.sender, times(8)).send(envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("defantant@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(4), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("thirdParties@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(6), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));
    }

    @Test
    public void sendNotificationForAutoApplicationWhenWelshIsNotRequired() {
        ArgumentCaptor<Envelope> argumentCaptor = ArgumentCaptor.forClass(Envelope.class);
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID applicantId = randomUUID();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withId(randomUUID())
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withId(applicantId)
                .withMasterDefendant(
                        MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                        Person.person().withFirstName("Test").withLastName("Test")
                                                                .build())
                                                .build())
                                .build())
                .withPersonDetails(
                        Person.person()
                                .withContact(
                                        ContactNumber.contactNumber()
                                                .withPrimaryEmail("applicant@test.com")
                                                .build())
                                .build())
                .build();
        final List<CourtApplicationParty> thirdParties = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("thirdParties@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("URN")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withThirdParties(thirdParties)
                .withApplicant(applicant)
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withRespondents(respondents)
                .build();
        final LocalDate issueDate = LocalDate.now();
        final SendNotificationForAutoApplicationInitiated sendNotificationForAutoApplicationInitiated = sendNotificationForAutoApplicationInitiated()
                .withCourtApplication(courtApplication)
                .withIsWelshTranslationRequired(false)
                .withCourtCentre(courtCentre)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withIsAmended(false)
                .withHearingStartDateTime(hearingDateTime.toString())
                .withIssueDate(issueDate)
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotificationForAutoApplication(envelope, sendNotificationForAutoApplicationInitiated);

        verify(this.sender, times(6)).send(argumentCaptor.capture());

        final List<Envelope> allValues = argumentCaptor.getAllValues();
        assertThat(allValues.get(0).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(1).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(2).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(3).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(4).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(5).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));


    }

    @Test
    public void sendNotificationForAutoApplicationWhenWelshIsRequiredFlagIsNull() {
        ArgumentCaptor<Envelope> argumentCaptor = ArgumentCaptor.forClass(Envelope.class);
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID applicantId = randomUUID();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withId(randomUUID())
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withId(applicantId)
                .withMasterDefendant(
                        MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                        Person.person().withFirstName("Test").withLastName("Test")
                                                                .build())
                                                .build())
                                .build())
                .withPersonDetails(
                        Person.person()
                                .withContact(
                                        ContactNumber.contactNumber()
                                                .withPrimaryEmail("applicant@test.com")
                                                .build())
                                .build())
                .build();
        final List<CourtApplicationParty> thirdParties = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("thirdParties@test.com").build()).build()).build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("URN")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withThirdParties(thirdParties)
                .withApplicant(applicant)
                .withCourtApplicationCases(getCourtApplicationCases(UUID.randomUUID()))
                .withRespondents(respondents)
                .build();
        final LocalDate issueDate = LocalDate.now();
        final SendNotificationForAutoApplicationInitiated sendNotificationForAutoApplicationInitiated = sendNotificationForAutoApplicationInitiated()
                .withCourtApplication(courtApplication)
                .withCourtCentre(courtCentre)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withIsAmended(false)
                .withHearingStartDateTime(hearingDateTime.toString())
                .withIssueDate(issueDate)
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotificationForAutoApplication(envelope, sendNotificationForAutoApplicationInitiated);

        verify(this.sender, times(6)).send(argumentCaptor.capture());

        final List<Envelope> allValues = argumentCaptor.getAllValues();
        assertThat(allValues.get(0).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(1).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(2).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(3).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));
        assertThat(allValues.get(4).metadata().name(), is(PROGRESSION_COMMAND_EMAIL));
        assertThat(allValues.get(5).metadata().name(), is(PROGRESSION_COMMAND_COURT_DOCUMENT));

    }

    @Test
    public void sendNotificationForTheThirdParties() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final List<CourtApplicationParty> thirdParties = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().withContact(ContactNumber.contactNumber()
                                .withPrimaryEmail("thirdParties@test.com").build()).build()).build());

        final UUID prosecutorId = UUID.randomUUID();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(true)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withThirdParties(thirdParties)
                .withCourtApplicationCases(getCourtApplicationCases(prosecutorId))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withPersonDefendant(PersonDefendant.personDefendant().withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build()).build()).build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(6)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("thirdParties@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(4), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));
    }

    @Test
    public void sendNotificationSuppressedForAllThirdPartiesWhenLinkedCivilCaseHasExParteOffence() {

        final UUID prosecutionCaseId = randomUUID();

        final CourtApplicationParty exParteThirdPartyPerson = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person()
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("exparte-thirdparty-person@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();

        final CourtApplicationParty exParteThirdPartyOrganisation = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withLegalEntityDefendant(LegalEntityDefendant.legalEntityDefendant()
                                .withOrganisation(Organisation.organisation()
                                        .withName("Third Party Org Ltd")
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("exparte-thirdparty-org@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();

        // Not a defendant (no masterDefendant): suppressed as well, every third party is on an ex-parte application
        final CourtApplicationParty nonDefendantThirdParty = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("nondefendant-thirdparty@test.com").build())
                        .build())
                .build();

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person().build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(applicant)
                .withThirdParties(List.of(exParteThirdPartyPerson, exParteThirdPartyOrganisation, nonDefendantThirdParty))
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(prosecutionCaseId,
                        CivilOffence.civilOffence().withIsExParte(true).build())))
                .build();

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        // All third parties (defendant person, defendant organisation and non-defendant) are suppressed.
        verify(this.sender, never()).send(any(JsonEnvelope.class));
    }

    @Test
    public void sendNotificationSuppressedForPersonThirdPartyWhenLinkedCivilCaseHasExParteOffence() {
        final CourtApplicationParty personThirdParty = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("person-thirdparty@test.com").build())
                        .build())
                .build();

        notificationService.sendNotification(envelope, exParteApplicationWithThirdParties(singletonList(personThirdParty), randomUUID(), false),
                false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, never()).send(any(JsonEnvelope.class));
    }

    @Test
    public void sendNotificationSuppressedForOrganisationThirdPartyWhenLinkedCivilCaseHasExParteOffence() {
        final CourtApplicationParty organisationThirdParty = CourtApplicationParty.courtApplicationParty()
                .withOrganisation(Organisation.organisation()
                        .withName("Third Party Org Ltd")
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("organisation-thirdparty@test.com").build())
                        .build())
                .build();

        notificationService.sendNotification(envelope, exParteApplicationWithThirdParties(singletonList(organisationThirdParty), randomUUID(), false),
                false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, never()).send(any(JsonEnvelope.class));
    }

    @Test
    public void sendNotificationToInformantWhenSuppressedThirdPartyIsTheLinkedCaseProsecutingAuthority() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);
        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        final UUID linkedCaseProsecutionAuthorityId = randomUUID();
        final CourtApplicationParty prosecutingAuthorityThirdParty = buildCourtApplicationParty(linkedCaseProsecutionAuthorityId, "prosecutor-thirdparty@test.com");

        notificationService.sendNotification(envelope,
                exParteApplicationWithThirdParties(singletonList(prosecutingAuthorityThirdParty), linkedCaseProsecutionAuthorityId, true),
                false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, atLeastOnce()).send(this.envelopeArgumentCaptor.capture());
        final List<String> emailAddresses = this.envelopeArgumentCaptor.getAllValues().stream()
                .filter(sentEnvelope -> PROGRESSION_COMMAND_EMAIL.equals(sentEnvelope.metadata().name()))
                .map(sentEnvelope -> sentEnvelope.payloadAsJsonObject().getJsonArray("notifications").getJsonObject(0).getString("sendToAddress"))
                .collect(Collectors.toList());
        assertThat(emailAddresses, contains("informant@test.com"));
    }

    @Test
    public void sendNotificationToAllThirdPartiesWhenLinkedCivilCaseHasNoExParteOffence() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);
        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        final CourtApplicationParty personThirdParty = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("person-thirdparty@test.com").build())
                        .build())
                .build();
        final CourtApplicationParty organisationThirdParty = CourtApplicationParty.courtApplicationParty()
                .withOrganisation(Organisation.organisation()
                        .withName("Third Party Org Ltd")
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("organisation-thirdparty@test.com").build())
                        .build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withValuesFrom(exParteApplicationWithThirdParties(List.of(personThirdParty, organisationThirdParty), randomUUID(), false))
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(randomUUID(),
                        CivilOffence.civilOffence().withIsExParte(false).build())))
                .build();

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, atLeastOnce()).send(this.envelopeArgumentCaptor.capture());
        final List<String> emailAddresses = this.envelopeArgumentCaptor.getAllValues().stream()
                .filter(sentEnvelope -> PROGRESSION_COMMAND_EMAIL.equals(sentEnvelope.metadata().name()))
                .map(sentEnvelope -> sentEnvelope.payloadAsJsonObject().getJsonArray("notifications").getJsonObject(0).getString("sendToAddress"))
                .collect(Collectors.toList());
        assertThat(emailAddresses, containsInAnyOrder("person-thirdparty@test.com", "organisation-thirdparty@test.com"));
    }

    private CourtApplication exParteApplicationWithThirdParties(final List<CourtApplicationParty> thirdParties,
                                                                final UUID linkedCaseProsecutionAuthorityId, final boolean appealFlag) {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(appealFlag)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withPersonDetails(Person.person().build())
                        .build())
                .withThirdParties(thirdParties)
                .withCourtApplicationCases(singletonList(courtApplicationCase()
                        .withProsecutionCaseId(randomUUID())
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                                .withProsecutionAuthorityId(linkedCaseProsecutionAuthorityId)
                                .build())
                        .withOffences(singletonList(Offence.offence()
                                .withId(randomUUID())
                                .withCivilOffence(CivilOffence.civilOffence().withIsExParte(true).build())
                                .build()))
                        .build()))
                .build();
    }

    private CourtApplicationCase courtApplicationCaseWithOffence(final UUID prosecutionCaseId, final CivilOffence civilOffence) {
        final Offence.Builder offenceBuilder = Offence.offence().withId(randomUUID());
        if (nonNull(civilOffence)) {
            offenceBuilder.withCivilOffence(civilOffence);
        }
        return courtApplicationCase()
                .withProsecutionCaseId(prosecutionCaseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                        .withProsecutionAuthorityId(randomUUID())
                        .build())
                .withOffences(singletonList(offenceBuilder.build()))
                .build();
    }

    @Test
    public void sendNotificationNotSuppressedForApplicantEvenWhenLinkedCivilCaseHasExParteOffenceForSameMasterDefendant() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID masterDefendantId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID respondentProsecutorId = randomUUID();

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(masterDefendantId)
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build())
                                .build())
                        .build())
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@test.com").build())
                        .build())
                .build();

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(createProsecutorAuthority(respondentProsecutorId, "prosecutor-respondent@test.com"))
                        .build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(applicant)
                .withRespondents(respondents)
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(prosecutionCaseId,
                        CivilOffence.civilOffence().withIsExParte(true).build())))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        // The ex-parte suppression rule only applies to respondents/defendants, not the applicant: even though the
        // applicant's masterDefendantId matches the defendant on the linked civil case's ex-parte offence, both the
        // applicant and the prosecuting-authority respondent are notified (email + court document each).
        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com"))))));

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("prosecutor-respondent@test.com"))))));
    }

    @Test
    public void sendNotificationSuppressedForAllDefendantRespondentsWhenLinkedCivilCaseHasExParteOffence() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID prosecutionCaseId = randomUUID();
        final UUID respondentProsecutorId = randomUUID();

        final CourtApplicationParty exParteRespondent = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person()
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("exparte-respondent@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();

        // A second defendant respondent on the same application: the ex-parte flag is a case-level fact (there is no
        // per-defendant offence link on CourtApplicationCase), so every defendant respondent linked to this case is suppressed.
        final CourtApplicationParty siblingDefendantRespondent = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person()
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("sibling-defendant-respondent@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();

        // Not a defendant (no masterDefendant): unaffected by the suppression rule, which only applies to respondents/defendants.
        final CourtApplicationParty prosecutorRespondent = CourtApplicationParty.courtApplicationParty()
                .withProsecutingAuthority(createProsecutorAuthority(respondentProsecutorId, "prosecutor-respondent@test.com"))
                .build();

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person().build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(applicant)
                .withRespondents(List.of(exParteRespondent, siblingDefendantRespondent, prosecutorRespondent))
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(prosecutionCaseId,
                        CivilOffence.civilOffence().withIsExParte(true).build())))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        // Both defendant respondents are suppressed; only the prosecuting-authority respondent (not a defendant) is notified.
        verify(this.sender, times(2)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("prosecutor-respondent@test.com"))))));
    }

    @Test
    public void sendNotificationSuppressedWhenExParteCivilCaseIsNotTheFirstLinkedCase() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);
        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        final UUID nonExParteCaseId = randomUUID();
        final UUID exParteCaseId = randomUUID();
        givenLinkedProsecutionCase(exParteCaseId, true);

        // Application raised on the non ex-parte case (enriched with civilOffence on creation), with the ex-parte case
        // selected as a further linked case whose offences carry no civilOffence.
        final CourtApplication courtApplication = applicationWithDefendantRespondentAndThirdParty(List.of(
                courtApplicationCaseWithOffence(nonExParteCaseId, CivilOffence.civilOffence().withIsExParte(false).build()),
                courtApplicationCaseWithOffence(exParteCaseId, null)));

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        // Defendant respondent and third party are suppressed; only the prosecuting-authority respondent is notified.
        verify(this.sender, atLeastOnce()).send(this.envelopeArgumentCaptor.capture());
        assertThat(sentEmailAddresses(), contains("prosecutor-respondent@test.com"));
        verify(progressionService, never()).getProsecutionCase(any(JsonEnvelope.class), eq(nonExParteCaseId.toString()));
    }

    @Test
    public void sendNotificationNotSuppressedWhenNoLinkedCivilCaseIsExParte() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);
        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        final UUID secondCaseId = randomUUID();
        givenLinkedProsecutionCase(secondCaseId, false);

        final CourtApplication courtApplication = applicationWithDefendantRespondentAndThirdParty(List.of(
                courtApplicationCaseWithOffence(randomUUID(), CivilOffence.civilOffence().withIsExParte(false).build()),
                courtApplicationCaseWithOffence(secondCaseId, null)));

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, atLeastOnce()).send(this.envelopeArgumentCaptor.capture());
        assertThat(sentEmailAddresses(), containsInAnyOrder("defendant-respondent@test.com", "prosecutor-respondent@test.com", "thirdparty@test.com"));
        // The linked case is looked up once per notification, not once per party.
        verify(progressionService, times(1)).getProsecutionCase(any(JsonEnvelope.class), eq(secondCaseId.toString()));
    }

    private void givenLinkedProsecutionCase(final UUID prosecutionCaseId, final boolean isExParte) {
        final JsonObject prosecutionCaseJson = createObjectBuilder().add("id", prosecutionCaseId.toString()).build();
        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(Defendant.defendant()
                        .withId(randomUUID())
                        .withOffences(singletonList(Offence.offence()
                                .withId(randomUUID())
                                .withCivilOffence(CivilOffence.civilOffence().withIsExParte(isExParte).build())
                                .build()))
                        .build()))
                .build();
        when(progressionService.getProsecutionCase(any(JsonEnvelope.class), eq(prosecutionCaseId.toString())))
                .thenReturn(Optional.of(createObjectBuilder().add("prosecutionCase", prosecutionCaseJson).build()));
        when(jsonObjectToObjectConverter.convert(prosecutionCaseJson, ProsecutionCase.class)).thenReturn(prosecutionCase);
    }

    private CourtApplication applicationWithDefendantRespondentAndThirdParty(final List<CourtApplicationCase> courtApplicationCases) {
        final CourtApplicationParty defendantRespondent = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person()
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("defendant-respondent@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();
        final CourtApplicationParty prosecutorRespondent = CourtApplicationParty.courtApplicationParty()
                .withProsecutingAuthority(createProsecutorAuthority(randomUUID(), "prosecutor-respondent@test.com"))
                .build();
        final CourtApplicationParty thirdParty = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("thirdparty@test.com").build())
                        .build())
                .build();

        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty().withPersonDetails(Person.person().build()).build())
                .withRespondents(List.of(defendantRespondent, prosecutorRespondent))
                .withThirdParties(singletonList(thirdParty))
                .withCourtApplicationCases(courtApplicationCases)
                .build();
    }

    private List<String> sentEmailAddresses() {
        return this.envelopeArgumentCaptor.getAllValues().stream()
                .filter(sentEnvelope -> PROGRESSION_COMMAND_EMAIL.equals(sentEnvelope.metadata().name()))
                .map(sentEnvelope -> sentEnvelope.payloadAsJsonObject().getJsonArray("notifications").getJsonObject(0).getString("sendToAddress"))
                .collect(Collectors.toList());
    }

    @Test
    public void sendNotificationForTheApplicant_regressionWhenLinkedCivilCaseHasNoExParteOffence() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID masterDefendantId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(masterDefendantId)
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build())
                                .build())
                        .build())
                .withPersonDetails(Person.person()
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("applicant@test.com").build())
                        .build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(applicant)
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(prosecutionCaseId,
                        CivilOffence.civilOffence().withIsExParte(false).build())))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com")))))));
    }

    @Test
    public void sendNotificationForTheRespondentDefendant_regressionWhenLinkedCaseHasNoCivilOffence() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID masterDefendantId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();

        final CourtApplicationParty applicant = CourtApplicationParty.courtApplicationParty()
                .withPersonDetails(Person.person().build())
                .build();

        final CourtApplicationParty respondent = CourtApplicationParty.courtApplicationParty()
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(masterDefendantId)
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withPersonDetails(Person.person()
                                        .withContact(ContactNumber.contactNumber().withPrimaryEmail("respondent@test.com").build())
                                        .build())
                                .build())
                        .build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("applicationReference")
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withApplicant(applicant)
                .withRespondents(singletonList(respondent))
                .withCourtApplicationCases(singletonList(courtApplicationCaseWithOffence(prosecutionCaseId, null)))
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        // No CivilOffence on the linked case's offence means it isn't a civil case, so the respondent is notified as normal.
        verify(sender, atLeastOnce()).send(argThat(jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("respondent@test.com")))))));
    }

    private static List<CourtApplicationCase> getCourtApplicationCases(final UUID prosecutorId) {
        return singletonList(courtApplicationCase()
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                        .withProsecutionAuthorityId(prosecutorId)
                        .withProsecutionAuthorityCode("ouCode")
                        .build())
                .withIsSJP(true)
                .withCaseStatus("ACTIVE")
                .build());
    }

    @Test
    public void sendNotificationForTheInformants() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID prosecutorId = UUID.randomUUID();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType()
                        .withAppealFlag(true)
                        .withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(getCourtApplicationCases(prosecutorId))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withPersonDefendant(PersonDefendant.personDefendant().withPersonDetails(Person.person().withFirstName("Test").withLastName("Test").build()).build()).build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(prosecutingAuthority);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("informant@test.com"))))));
    }
    private static CourtDocument getCourtDocument() {
        return CourtDocument.courtDocument()
                .withCourtDocumentId(randomUUID())
                .withDocumentTypeId(randomUUID())
                .withDocumentTypeDescription("Test document")
                .withMaterials(singletonList(Material.material()
                                .withId(randomUUID())
                                .withGenerationStatus(null)
                                .withUploadDateTime(ZonedDateTime.now())
                                .withName(PostalService.POSTAL_NOTIFICATION)
                                .build()
                        )
                )
                .withDocumentCategory(DocumentCategory.documentCategory().build())
                .withName(PostalService.POSTAL_NOTIFICATION)
                .withMimeType("application/pdf")
                .build();
    }

    @Test
    public void sendNotificationForTheRespondentsAsOrganisation() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withOrganisation(Organisation.organisation()
                                .withContact(ContactNumber.contactNumber()
                                        .withPrimaryEmail("respondents@organisation.com").build()).build())
                        .build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                        Person.person().withFirstName("Test").withLastName("Test")
                                                                .build())
                                                .build())
                                .build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);
        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("respondents@organisation.com"))))));
    }

    @Test
    public void sendNotificationForTheRespondentsAsDefendant() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withRespondents(respondents)
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                        PersonDefendant.personDefendant().withPersonDetails(
                                                Person.person().withFirstName("Test").withLastName("Test")
                                                        .build())
                                                .build())
                                        .build())
                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@defendant.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("defantant@test.com"))))));
    }

    @Test
    public void sendNotificationWhenRespondentsIsCPSProsecutingAuthority() {
        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(UUID.randomUUID())
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("ProsecutingAuthority@test.com").build()).build();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withPersonDefendant(PersonDefendant.personDefendant()
                                        .withPersonDetails(Person.person()
                                                .withContact(ContactNumber.contactNumber().withPrimaryEmail("defantant@test.com").build()).build()).build()).build())
                        .build());
        when(referenceDataService.getProsecutorV2(envelope, prosecutingAuthority.getProsecutionAuthorityId(), requester)).thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", true).add("cpsCcEmailAddress", "cps.applicant@cps.gov.uk").build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(prosecutingAuthority)
                        .build())
                .build();

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        // CPS applicant -> CPS email from reference data
        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("cps.applicant@cps.gov.uk"))))));
        // Respondent defendant -> unchanged primary email flow
        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("defantant@test.com"))))));
    }

    @Test
    public void sendNotificationForTheRespondentsAsNonCPSProsecutingAuthority() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("ProsecutingAuthority@test.com").build()).build();
        final List<CourtApplicationParty> respondents = singletonList(
                CourtApplicationParty.courtApplicationParty()
                        .withProsecutingAuthority(prosecutingAuthority)
                        .build());
        when(referenceDataService.getProsecutorV2(envelope, prosecutingAuthority.getProsecutionAuthorityId(), requester)).thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", false).build()));

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withRespondents(respondents)
                .withCourtApplicationCases(createCourtApplications(prosecutionAuthorityId))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())                         .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@prosecutingAuthority.com")
                                                        .build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(this.sender, times(4)).send(this.envelopeArgumentCaptor.capture());

        assertThat(this.envelopeArgumentCaptor.getAllValues().get(2), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                withJsonPath("$.notifications[0].sendToAddress", equalTo("ProsecutingAuthority@test.com")),
                withJsonPath("$.notifications[0].personalisation.time", equalToIgnoringCase("3:45 PM"))
        ))));
    }

    @Test
    public void sendNotificationToInformantWhenCPSUsesCpsCcEmailAddress() {

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID informantAuthorityId = randomUUID();
        final ProsecutingAuthority informant = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(informantAuthorityId)
                .withProsecutionAuthorityCode("CPS")
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("informant.primary@test.com").build())
                .build();

        // appealFlag=true triggers the informant notification, which routes through sendNotificationToProsecutor
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withAppealFlag(true).withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(informantAuthorityId))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withMasterDefendantId(randomUUID()).build())
                        .build())
                .build();

        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(informant);
        when(referenceDataService.getProsecutorV2(envelope, informantAuthorityId, requester))
                .thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", true).add("cpsCcEmailAddress", "cps.informant@cps.gov.uk").build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        // CPS informant -> the CPS email (cpsCcEmailAddress) from reference data is used, not the primary email
        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(allOf(
                        withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                        withJsonPath("$.notifications[0].sendToAddress", equalTo("cps.informant@cps.gov.uk")))))));
    }

    @Test
    public void sendNotificationToInformantWhenNonCPSUsesPrimaryEmail() {

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final UUID informantAuthorityId = randomUUID();
        final ProsecutingAuthority informant = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(informantAuthorityId)
                .withProsecutionAuthorityCode("NON_CPS")
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("informant.primary@test.com").build())
                .build();

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withAppealFlag(true).withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(informantAuthorityId))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant().withMasterDefendantId(randomUUID()).build())
                        .build())
                .build();

        when(courtApplicationService.getProsecutingAuthority(any(UUID.class), any(JsonEnvelope.class))).thenReturn(informant);
        // cpsFlag=false -> cpsCcEmailAddress must be ignored and the existing primary-email flow used
        when(referenceDataService.getProsecutorV2(envelope, informantAuthorityId, requester))
                .thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", false).add("cpsCcEmailAddress", "should.be.ignored@cps.gov.uk").build()));
        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(allOf(
                        withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                        withJsonPath("$.notifications[0].sendToAddress", equalTo("informant.primary@test.com")))))));
    }

    @Test
    public void getCpsProsecutorRefDataReturnsRecordWhenCpsFlagTrue() throws Exception {
        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId).build();
        final JsonObject refData = createObjectBuilder().add("cpsFlag", true).add("cpsCcEmailAddress", "cps@cps.gov.uk").build();
        when(referenceDataService.getProsecutorV2(envelope, prosecutionAuthorityId, requester)).thenReturn(Optional.of(refData));

        final Optional<JsonObject> result = Whitebox.invokeMethod(notificationService, "getCpsProsecutorRefData", envelope, prosecutingAuthority);

        assertThat(result.isPresent(), is(true));
        assertThat(result.get().getString("cpsCcEmailAddress"), is("cps@cps.gov.uk"));
    }

    @Test
    public void getCpsProsecutorRefDataReturnsEmptyWhenCpsFlagFalse() throws Exception {
        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId).build();
        when(referenceDataService.getProsecutorV2(envelope, prosecutionAuthorityId, requester))
                .thenReturn(Optional.of(createObjectBuilder().add("cpsFlag", false).build()));

        final Optional<JsonObject> result = Whitebox.invokeMethod(notificationService, "getCpsProsecutorRefData", envelope, prosecutingAuthority);

        assertThat(result.isPresent(), is(false));
    }

    @Test
    public void getCpsProsecutorRefDataReturnsEmptyWhenReferenceDataAbsent() throws Exception {
        final UUID prosecutionAuthorityId = randomUUID();
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId).build();
        when(referenceDataService.getProsecutorV2(envelope, prosecutionAuthorityId, requester)).thenReturn(Optional.empty());

        final Optional<JsonObject> result = Whitebox.invokeMethod(notificationService, "getCpsProsecutorRefData", envelope, prosecutingAuthority);

        assertThat(result.isPresent(), is(false));
    }

    @Test
    public void getCpsProsecutorRefDataReturnsEmptyWhenProsecutionAuthorityIdIsNull() throws Exception {
        final ProsecutingAuthority prosecutingAuthority = ProsecutingAuthority.prosecutingAuthority()
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("x@test.com").build()).build();

        final Optional<JsonObject> result = Whitebox.invokeMethod(notificationService, "getCpsProsecutorRefData", envelope, prosecutingAuthority);

        assertThat(result.isPresent(), is(false));
        verify(referenceDataService, never()).getProsecutorV2(any(JsonEnvelope.class), any(UUID.class), any(Requester.class));
    }

    @Test
    public void getCpsProsecutorRefDataReturnsEmptyWhenProsecutingAuthorityIsNull() throws Exception {
        final Optional<JsonObject> result = Whitebox.invokeMethod(notificationService, "getCpsProsecutorRefData", envelope, (ProsecutingAuthority) null);

        assertThat(result.isPresent(), is(false));
        verify(referenceDataService, never()).getProsecutorV2(any(JsonEnvelope.class), any(UUID.class), any(Requester.class));
    }

    @Test
    public void sendNotificationForTheApplicantOnlyEmailIfBothDetailsAreAvailable() {

        doNothing().when(systemIdMapperService).mapNotificationIdToApplicationId(applicationId, notificationId);

        when(applicationParameters.getApplicationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");

        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(createCourtApplications(UUID.randomUUID()))
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(
                                MasterDefendant.masterDefendant().withPersonDefendant(
                                                PersonDefendant.personDefendant().withPersonDetails(
                                                                Person.person().withFirstName("Test").withLastName("Test")
                                                                        .build())
                                                        .build())
                                        .build())                        .withPersonDetails(
                                Person.person()
                                        .withContact(
                                                ContactNumber.contactNumber()
                                                        .withPrimaryEmail("applicant@test.com")
                                                        .build())
                                        .withAddress(Address.address().withAddress1("address1").withAddress2("address2").withPostcode("CR0 1XG").build())
                                        .build())
                        .build())
                .build();

        when(postalService.courtDocument(eq(applicationId), any(UUID.class), any(JsonEnvelope.class), eq(null))).thenReturn(getCourtDocument());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.CROWN, false);

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_EMAIL),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.applicationId", equalTo(applicationId.toString())),
                                withJsonPath("$.notifications[0].sendToAddress", equalTo("applicant@test.com")))))));

        verify(sender).send(argThat(jsonEnvelope(
                withMetadataEnvelopedFrom(envelope).withName(PROGRESSION_COMMAND_COURT_DOCUMENT),
                payloadIsJson(
                        allOf(
                                withJsonPath("$.courtDocumentMetadata.postalAddressee.courtApplicationPartyId", equalTo(courtApplicationPartyId.toString())),
                                withJsonPath("$.courtDocumentMetadata.postalAddressee.courtApplicationPartyType", equalTo("PERSON")))))));
    }

    @Test
    public void getDefendantEmailAddressWithLegalEntityTest() throws Exception {
        MasterDefendant defendantWithLegalEntityMock = buildDefendantWithLegalEntity();
        Optional<String> resultEmailAddress = Whitebox.invokeMethod(notificationService, "getDefendantEmailAddress", defendantWithLegalEntityMock);
        verifyCompanyEmail(resultEmailAddress.get());
    }

    @Test
    public void getDefendantEmailAddressWithPersonDefendantTest() throws Exception {
        MasterDefendant defendantWithPersonDefendantMock = buildDefendantWithPersonDefendant();
        Optional<String> resultEmailAddress = Whitebox.invokeMethod(notificationService, "getDefendantEmailAddress", defendantWithPersonDefendantMock);
        verifyPersonEmail(resultEmailAddress.get());
    }

    @Test
    public void getDefendantAddressWithLegalEntityTest() throws Exception {
        MasterDefendant defendantWithLegalEntityMock = buildDefendantWithLegalEntity();
        Optional<Address> resultAddress = Whitebox.invokeMethod(notificationService, "getDefendantAddress", defendantWithLegalEntityMock);
        verifyCompanyAddress(resultAddress.get());
    }

    @Test
    public void getDefendantAddressWithPersonDefendantTest() throws Exception {
        MasterDefendant defendantWithPersonDefendantMock = buildDefendantWithPersonDefendant();
        Optional<Address> resultAddress = Whitebox.invokeMethod(notificationService, "getDefendantAddress", defendantWithPersonDefendantMock);
        verifyPersonAddress(resultAddress.get());
    }

    @Test
    public void getCourtApplicationPartyEmailAddressTest() throws Exception {
        CourtApplicationParty courtApplicationPartyMock = buildCourtApplicationPartyWithLegalEntity();
        Optional<String> companyEmail = Whitebox.invokeMethod(notificationService, "getCourtApplicationPartyEmailAddress", courtApplicationPartyMock, envelope);
        verifyCompanyEmail(companyEmail.get());

        CourtApplicationParty courtApplicationPartyMock1 = buildCourtApplicationPartyWithPersonDefendant();
        Optional<String> personEmail = Whitebox.invokeMethod(notificationService, "getCourtApplicationPartyEmailAddress", courtApplicationPartyMock1, envelope);
        verifyPersonEmail(personEmail.get());
    }

    @Test
    public void getApplicantAddressTest() throws Exception {
        CourtApplicationParty courtApplicationPartyMock = buildCourtApplicationPartyWithLegalEntity();
        Optional<Address> companyAddress = Whitebox.invokeMethod(notificationService, "getApplicantAddress", courtApplicationPartyMock);
        verifyCompanyAddress(companyAddress.get());

        CourtApplicationParty courtApplicationPartyMock1 = buildCourtApplicationPartyWithPersonDefendant();
        Optional<Address> personAddress = Whitebox.invokeMethod(notificationService, "getApplicantAddress", courtApplicationPartyMock1);
        verifyPersonAddress(personAddress.get());
    }

    @Test
    public void sendCPSNotificationTest() throws Exception {
        when(applicationParameters.getDefenceDisassociationTemplateId()).thenReturn("47705b45-fbdc-44ec-9fe5-ff89b707e6ce");
        HearingVO hearingVO = HearingVO.builder().courtCenterId(randomUUID()).courtName("CourtName").hearingDate("22-12-2019").build();
        Optional<CaseVO> caseVO = Optional.of(CaseVO.builder().caseId(caseId).caseURN(CASE_URN).build());
        Optional<DefenceOrganisationVO> defenceOraganisationVO = Optional.of(DefenceOrganisationVO.builder()
                .addressLine1("1 pickwick close")
                .addressLine2("Hounslow Heath")
                .addressLine3("Hounslow")
                .addressLine4("Middlesex")
                .postcode("TW45ED")
                .email("anas.khatri@Gmail.com").phoneNumber("07950564893").name("OrganisationName_MOD").build());

        Optional<DefendantVO> defendantVO = Optional.of(DefendantVO.builder().firstName("firstName").lastName("lastname").legalEntityName("legalEntityName").middleName("S").build());

        CPSNotificationVO cpsNotification = CPSNotificationVO.builder()
                .cpsEmailAddress("mohammed.khatri@hmcts.net")
                .templateType(EmailTemplateType.DISASSOCIATION)
                .defenceOrganisationVO(defenceOraganisationVO)

                .defendantVO(defendantVO)
                .caseVO(caseVO)
                .hearingVO(hearingVO).build();

        notificationService.sendCPSNotification(envelope, cpsNotification);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        assertThat(this.envelopeArgumentCaptor.getAllValues().get(0), jsonEnvelope(metadata().withName(PROGRESSION_COMMAND_EMAIL), payloadIsJson(allOf(
                withJsonPath("$.notifications[0].sendToAddress", equalTo("mohammed.khatri@hmcts.net")),
                withJsonPath("$.notifications[0].personalisation.URN", equalTo(CASE_URN)),
                withJsonPath("$.notifications[0].personalisation.venue_name", equalTo("CourtName")),
                withJsonPath("$.notifications[0].personalisation.hearing_date", equalTo("22-12-2019")),
                withJsonPath("$.notifications[0].personalisation.phone", equalTo("07950564893")),
                withJsonPath("$.notifications[0].personalisation.surname", equalTo("legalEntityName")),
                withJsonPath("$.notifications[0].personalisation.address_line_1", equalTo("1 pickwick close")),
                withJsonPath("$.notifications[0].personalisation.postcode", equalTo("TW45ED")),
                withJsonPath("$.notifications[0].personalisation.address_line_2", equalTo("Hounslow Heath")),
                withJsonPath("$.notifications[0].personalisation.address_line_3", equalTo("Hounslow")),
                withJsonPath("$.notifications[0].personalisation.organisation_name", equalTo("OrganisationName_MOD"))
        ))));
    }

    @Test
    public void sendApiNotificationTest() {
        final MaterialDetails materialDetails = MaterialDetails.materialDetails()
                .withMaterialId(materialId)
                .build();
        List<CaseSubjects> caseSubjects = new ArrayList<>();
        caseSubjects.add(CaseSubjects.caseSubjects()
                .withUrn("caseURN123")
                .withProsecutingAuthorityOUCode("ouCode123")
                .build());
        caseSubjects.add(CaseSubjects.caseSubjects()
                .withUrn("caseURN456")
                .withProsecutingAuthorityOUCode("ouCode456")
                .build());

        notificationService.sendApiNotification(envelope, notificationId, materialDetails, caseSubjects, Arrays.asList("defAsn,defAsn2"),  null);
        verify(cpsRestNotificationService, times(1)).sendMaterial(apiNotificationArgumentCaptor.capture(), any(), any());

        JsonObject jsonObject = new StringToJsonObjectConverter().convert(apiNotificationArgumentCaptor.getValue());
        assertThat(jsonObject.getString("businessEventType"), is("now-generated-for-cps-subscription"));
        assertThat(jsonObject.getJsonArray("cases").size(), is(2));
        assertThat(jsonObject.getJsonArray("additionalDefendantSubject").size(), is(2));
    }

    @Test
    public void sendApiNotificationTest_singleCase() {
        final MaterialDetails materialDetails = MaterialDetails.materialDetails()
                .withMaterialId(materialId)
                .build();
        List<CaseSubjects> caseSubjects = new ArrayList<>();
        caseSubjects.add(CaseSubjects.caseSubjects()
                .withUrn("caseURN123")
                .withProsecutingAuthorityOUCode("ouCode123")
                .build());

        notificationService.sendApiNotification(envelope, notificationId, materialDetails, caseSubjects, Arrays.asList("defAsn"),  null);
        verify(cpsRestNotificationService, times(1)).sendMaterial(apiNotificationArgumentCaptor.capture(),any(), any());

        JsonObject jsonObject = new StringToJsonObjectConverter().convert(apiNotificationArgumentCaptor.getValue());
        assertThat(jsonObject.getJsonObject("subjectDetails").getJsonObject("prosecutionCaseSubject").getJsonString("prosecutingAuthority").getString(), is("ouCode123"));
        assertThat(jsonObject.getJsonArray("cases"), is(nullValue()));
        assertThat(jsonObject.getJsonArray("additionalDefendantSubject"), is(nullValue()));
    }
}
