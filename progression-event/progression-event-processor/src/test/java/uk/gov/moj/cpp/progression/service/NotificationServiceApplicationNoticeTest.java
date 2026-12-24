package uk.gov.moj.cpp.progression.service;

import static java.util.UUID.randomUUID;
import static javax.json.Json.createObjectBuilder;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.quality.Strictness.LENIENT;
import static uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.core.courts.SummonsTemplateType.NOT_APPLICABLE;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUIDAndName;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.ContactNumber;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.ProsecutingAuthority;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory;
import uk.gov.moj.cpp.progression.common.ApplicationNoticeChannel;
import uk.gov.moj.cpp.progression.common.ApplicationNoticeRole;
import uk.gov.moj.cpp.progression.common.CourtApplicationPartyType;
import uk.gov.moj.cpp.progression.common.CourtDocumentMetadata;
import uk.gov.moj.cpp.progression.domain.PostalAddressee;
import uk.gov.moj.cpp.progression.domain.PostalNotification;
import uk.gov.moj.cpp.progression.material.client.MaterialUrlGenerator;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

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
 * CHD-3431: stored application hearing notices are titled by role and channel, and emailed
 * notices are also stored in each linked case's Electronic Notifications. Sending is unchanged.
 */
@MockitoSettings(strictness = LENIENT)
@ExtendWith(MockitoExtension.class)
public class NotificationServiceApplicationNoticeTest {

    private static final String PROGRESSION_COMMAND_EMAIL = "progression.command.email";
    private static final byte[] NOTICE_PDF = {37, 80, 68, 70};

    private final JsonEnvelope envelope = envelopeFrom(metadataWithRandomUUIDAndName(), createObjectBuilder().build());
    private final ZonedDateTime hearingDateTime = ZonedDateTime.of(LocalDate.of(2026, 1, 15), LocalTime.of(10, 0), ZoneId.of("UTC"));
    private final CourtCentre courtCentre = CourtCentre.courtCentre().withName("Test Court Centre").withAddress(Address.address()
            .withAddress1("Test Address 1").withPostcode("AS1 1DF").build()).build();

    private final UUID applicationId = randomUUID();
    private final UUID firstCaseId = randomUUID();
    private final UUID secondCaseId = randomUUID();
    private final List<UUID> generatedMaterialIds = new ArrayList<>();
    private final UUID addresseePartyId = randomUUID();

    @Spy
    private Enveloper enveloper = EnveloperFactory.createEnveloper();

    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Mock
    private Sender sender;

    @Mock
    private Requester requester;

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
    private RefDataService referenceDataService;

    @Mock
    private CourtApplicationService courtApplicationService;

    @Mock
    private ProgressionService progressionService;

    @Mock
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @InjectMocks
    private NotificationService notificationService;

    @Captor
    private ArgumentCaptor<CourtDocumentMetadata> metadataCaptor;

    @Captor
    private ArgumentCaptor<JsonEnvelope> envelopeCaptor;

    @Captor
    private ArgumentCaptor<UUID> applicationCopyMaterialCaptor;

    @Captor
    private ArgumentCaptor<UUID> caseCopyMaterialCaptor;

    @Captor
    private ArgumentCaptor<List<UUID>> copyMaterialIdsCaptor;

    @BeforeEach
    public void setUp() {
        setField(objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());

        final PostalNotification postalNotification = PostalNotification.builder()
                .withApplicantName("applicant")
                .withAddressee(PostalAddressee.builder()
                        .withCourtApplicationPartyId(addresseePartyId)
                        .withCourtApplicationPartyType(CourtApplicationPartyType.PERSON)
                        .build())
                .build();
        when(postalService.getPostalNotificationForCourtApplicationParty(any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any())).thenReturn(postalNotification);
        when(postalService.getPostalNotificationForProsecutor(any(), any(), any())).thenReturn(postalNotification);

        // Every party gets its own PDF, as today, so each call returns a new material id
        // Each party's notice is rendered once, and those bytes are stored for the application and for each linked case
        when(documentGeneratorService.renderPdf(any(JsonObject.class), eq(PostalService.POSTAL_NOTIFICATION))).thenReturn(NOTICE_PDF);
        when(documentGeneratorService.storeDocument(eq(envelope), eq(NOTICE_PDF), eq(PostalService.POSTAL_NOTIFICATION), eq(sender), isNull(), eq(applicationId), anyBoolean()))
                .thenAnswer(invocation -> {
                    final UUID materialId = randomUUID();
                    generatedMaterialIds.add(materialId);
                    return materialId;
                });
        // Case copies reuse the notice's bytes and are stored under the material ids passed in
        doAnswer(invocation -> {
            final List<UUID> caseCopyMaterialIds = invocation.getArgument(2);
            generatedMaterialIds.addAll(caseCopyMaterialIds);
            return null;
        }).when(documentGeneratorService).storeNonNowDocumentCopies(eq(envelope), eq(NOTICE_PDF), any(), any());
        when(postalService.courtDocument(any(), any(), any(), any(), any())).thenReturn(CourtDocument.courtDocument().withCourtDocumentId(randomUUID()).build());
        when(materialUrlGenerator.pdfFileStreamUrlFor(any())).thenReturn("http://localhost:8080/material/asPdf");
        when(applicationParameters.getApplicationTemplateId()).thenReturn(randomUUID().toString());
    }

    @Test
    public void shouldTitleEmailedRespondentNoticeAndStoreOneCopyPerLinkedCase() {
        final CourtApplication courtApplication = application(
                linkedCases(firstCaseId, secondCaseId, firstCaseId, null),
                partyWithoutContact(),
                List.of(partyWithEmail("respondent@test.com")),
                null);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        final String title = "Respondent application hearing notice - by Email";
        verifyEmailSentTo("respondent@test.com");
        verify(postalService).courtDocument(eq(applicationId), applicationCopyMaterialCaptor.capture(), eq(envelope), isNull(), eq(title));
        final JsonObject applicationCopyMetadata = applicationCopyMetadata();
        assertApplicationNotice(applicationCopyMetadata, ApplicationNoticeRole.RESPONDENT, ApplicationNoticeChannel.EMAIL);
        assertThat(applicationCopyMetadata.getJsonObject("postalAddressee").getString("courtApplicationPartyId"), is(addresseePartyId.toString()));

        // one copy per distinct linked case, each with a material of its own, from the notice's single render:
        // the bytes rendered for the application copy, never rendered again
        verify(documentGeneratorService, times(2)).renderPdf(any(JsonObject.class), eq(PostalService.POSTAL_NOTIFICATION));
        verify(documentGeneratorService, times(2)).storeDocument(eq(envelope), eq(NOTICE_PDF), eq(PostalService.POSTAL_NOTIFICATION), eq(sender), isNull(), eq(applicationId), anyBoolean());
        verify(documentGeneratorService, times(1)).storeNonNowDocumentCopies(eq(envelope), eq(NOTICE_PDF),
                copyMaterialIdsCaptor.capture(), startsWith(PostalService.POSTAL_NOTIFICATION + "_"));
        verify(documentGeneratorService, never()).generateDocument(any(), any(), any(), any(), any(), any(), anyBoolean());
        assertThat(copyMaterialIdsCaptor.getValue().size(), is(2));
        verify(postalService).storeCaseNotificationCopy(eq(envelope), eq(firstCaseId), caseCopyMaterialCaptor.capture(), metadataCaptor.capture(), eq(title));
        verify(postalService).storeCaseNotificationCopy(eq(envelope), eq(secondCaseId), caseCopyMaterialCaptor.capture(), metadataCaptor.capture(), eq(title));
        verify(postalService, times(2)).storeCaseNotificationCopy(any(), any(), any(), any(), any());
        assertThat(caseCopyMaterialCaptor.getAllValues(), is(copyMaterialIdsCaptor.getValue()));
        assertDistinctMaterials();
        assertApplicationNotice(metadataCaptor.getValue(), ApplicationNoticeRole.RESPONDENT, ApplicationNoticeChannel.EMAIL);

        verifyNoLegacyStorage();
    }

    @Test
    public void shouldStoreEmailedNoticeInApplicationMaterialOnlyWhenNoLinkedCase() {
        final CourtApplication courtApplication = application(
                new ArrayList<>(),
                partyWithEmail("applicant@test.com"),
                null,
                null);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(postalService).courtDocument(eq(applicationId), any(UUID.class), eq(envelope), isNull(), eq("Applicant application hearing notice - by Email"));
        verify(postalService, never()).storeCaseNotificationCopy(any(), any(), any(), any(), any());
        verify(documentGeneratorService, never()).storeNonNowDocumentCopies(any(), any(), any(), any());
        verifyNoLegacyStorage();
    }

    @Test
    public void shouldTitlePostedApplicantNoticeAndNotCopyItToTheCase() {
        final CourtApplication courtApplication = application(
                linkedCases(firstCaseId),
                partyWithAddress(),
                null,
                null);

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        verify(postalService).sendPostalNotification(eq(envelope), eq(applicationId), any(PostalNotification.class), isNull(), metadataCaptor.capture(),
                eq("Applicant application hearing notice - by Post"));
        assertApplicationNotice(metadataCaptor.getValue(), ApplicationNoticeRole.APPLICANT, ApplicationNoticeChannel.POST);
        verify(postalService, never()).storeCaseNotificationCopy(any(), any(), any(), any(), any());
        verify(documentGeneratorService, never()).storeNonNowDocumentCopies(any(), any(), any(), any());
        verifyNoLegacyStorage();
    }

    @Test
    public void shouldTitleThirdPartyNotice() {
        final CourtApplication courtApplication = application(
                linkedCases(firstCaseId),
                partyWithoutContact(),
                null,
                List.of(partyWithEmail("third.party@test.com")));

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        final String title = "Third party application hearing notice - by Email";
        verify(postalService).courtDocument(eq(applicationId), applicationCopyMaterialCaptor.capture(), eq(envelope), isNull(), eq(title));
        verify(postalService).storeCaseNotificationCopy(eq(envelope), eq(firstCaseId), caseCopyMaterialCaptor.capture(), any(CourtDocumentMetadata.class), eq(title));
        assertDistinctMaterials();
    }

    @Test
    public void shouldStoreWelshNoticeWithoutSendingItOrCopyingItToTheCase() {
        final CourtApplication courtApplication = application(
                linkedCases(firstCaseId),
                partyWithoutContact(),
                List.of(partyWithEmail("respondent@test.com")),
                null);

        notificationService.sendNotification(envelope, courtApplication, true, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        // both parties are Welsh: each notice is stored, whether or not the party has contact details, and titled
        // by role only, with no reference to email or post (BR7, OQ-2)
        final ArgumentCaptor<String> titleCaptor = ArgumentCaptor.forClass(String.class);
        verify(postalService, times(2)).sendPostalNotificationAaag(eq(envelope), eq(applicationId), isNull(), any(UUID.class), metadataCaptor.capture(),
                titleCaptor.capture());
        assertThat(metadataCaptor.getAllValues().stream().map(m -> m.getApplicationNotice().getRole()).toList(),
                containsInAnyOrder(ApplicationNoticeRole.APPLICANT, ApplicationNoticeRole.RESPONDENT));
        assertThat(titleCaptor.getAllValues(),
                containsInAnyOrder("Applicant application hearing notice", "Respondent application hearing notice"));
        metadataCaptor.getAllValues().forEach(m -> assertApplicationNotice(m, m.getApplicationNotice().getRole(), ApplicationNoticeChannel.WELSH_TRANSLATION_REQUIRED));
        verify(postalService, never()).storeCaseNotificationCopy(any(), any(), any(), any(), any());
        verify(documentGeneratorService, never()).storeNonNowDocumentCopies(any(), any(), any(), any());
        verifyNoEmailSent();
        verifyNoLegacyStorage();
    }

    @Test
    public void shouldTitleOriginalProsecutorNoticeOnAppeal() {
        final UUID prosecutionAuthorityId = randomUUID();
        final CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).withAppealFlag(true).build())
                .withCourtApplicationCases(List.of(courtApplicationCase()
                        .withProsecutionCaseId(firstCaseId)
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withProsecutionAuthorityId(prosecutionAuthorityId).build())
                        .build()))
                .withApplicant(partyWithoutContact())
                .build();
        when(courtApplicationService.getProsecutingAuthority(eq(prosecutionAuthorityId), any(JsonEnvelope.class))).thenReturn(ProsecutingAuthority.prosecutingAuthority()
                .withProsecutionAuthorityId(prosecutionAuthorityId)
                .withProsecutionAuthorityCode("TFL")
                .withName("Prosecutor name")
                .withContact(ContactNumber.contactNumber().withPrimaryEmail("prosecutor@test.com").build())
                .build());

        notificationService.sendNotification(envelope, courtApplication, false, courtCentre, hearingDateTime, JurisdictionType.MAGISTRATES, false);

        final String title = "Prosecutor application hearing notice - by Email";
        verifyEmailSentTo("prosecutor@test.com");
        verify(postalService).courtDocument(eq(applicationId), applicationCopyMaterialCaptor.capture(), eq(envelope), isNull(), eq(title));
        final JsonObject applicationCopyMetadata = applicationCopyMetadata();
        assertApplicationNotice(applicationCopyMetadata, ApplicationNoticeRole.PROSECUTOR, ApplicationNoticeChannel.EMAIL);
        assertThat(applicationCopyMetadata.getJsonObject("postalAddressee").getString("courtApplicationPartyType"), is(CourtApplicationPartyType.PROSECUTING_AUTHORITY.toString()));
        verify(postalService).storeCaseNotificationCopy(eq(envelope), eq(firstCaseId), caseCopyMaterialCaptor.capture(), any(CourtDocumentMetadata.class), eq(title));
        assertDistinctMaterials();
    }

    private void assertDistinctMaterials() {
        final List<UUID> storedMaterialIds = new ArrayList<>(applicationCopyMaterialCaptor.getAllValues());
        storedMaterialIds.addAll(caseCopyMaterialCaptor.getAllValues());
        assertThat(storedMaterialIds.stream().distinct().count(), is((long) storedMaterialIds.size()));
        assertThat(generatedMaterialIds.containsAll(storedMaterialIds), is(true));
    }

    private void assertApplicationNotice(final CourtDocumentMetadata metadata, final ApplicationNoticeRole role, final ApplicationNoticeChannel channel) {
        assertThat(metadata.getApplicationNotice().getApplicationId(), is(applicationId));
        assertThat(metadata.getApplicationNotice().getRole(), is(role));
        assertThat(metadata.getApplicationNotice().getChannel(), is(channel));
    }

    private void verifyEmailSentTo(final String emailAddress) {
        verify(sender, org.mockito.Mockito.atLeastOnce()).send(envelopeCaptor.capture());
        assertThat(envelopeCaptor.getAllValues().stream()
                .filter(e -> PROGRESSION_COMMAND_EMAIL.equals(e.metadata().name()))
                .map(e -> e.payloadAsJsonObject().getJsonArray("notifications").getJsonObject(0).getString("sendToAddress"))
                .filter(emailAddress::equals)
                .count(), is(1L));
    }

    /** The metadata of the application-material copy, filed through the sender exactly once. */
    private JsonObject applicationCopyMetadata() {
        verify(sender, org.mockito.Mockito.atLeastOnce()).send(envelopeCaptor.capture());
        final List<JsonObject> created = envelopeCaptor.getAllValues().stream()
                .filter(e -> "progression.command.create-court-document".equals(e.metadata().name()))
                .map(e -> e.payloadAsJsonObject().getJsonObject("courtDocumentMetadata"))
                .distinct()
                .toList();
        assertThat(created.size(), is(1));
        return created.get(0);
    }

    private void assertApplicationNotice(final JsonObject metadata, final ApplicationNoticeRole role, final ApplicationNoticeChannel channel) {
        final JsonObject applicationNotice = metadata.getJsonObject("applicationNotice");
        assertThat(applicationNotice.getString("applicationId"), is(applicationId.toString()));
        assertThat(applicationNotice.getString("role"), is(role.toString()));
        assertThat(applicationNotice.getString("channel"), is(channel.toString()));
    }

    private void verifyNoEmailSent() {
        verify(sender, org.mockito.Mockito.atLeast(0)).send(envelopeCaptor.capture());
        assertThat(envelopeCaptor.getAllValues().stream().map(e -> e.metadata().name()).toList(), everyItem(not(PROGRESSION_COMMAND_EMAIL)));
    }

    private void verifyNoLegacyStorage() {
        verify(postalService, never()).courtDocument(any(), any(), any(), any());
        verify(postalService, never()).sendPostalNotification(any(), any(), any(), any(), any());
        verify(postalService, never()).sendPostalNotificationAaag(any(), any(), any(), any(), any());
    }

    private CourtApplication application(final List<CourtApplicationCase> linkedCases, final CourtApplicationParty applicant,
                                         final List<CourtApplicationParty> respondents, final List<CourtApplicationParty> thirdParties) {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(CourtApplicationType.courtApplicationType().withSummonsTemplateType(NOT_APPLICABLE).build())
                .withCourtApplicationCases(linkedCases)
                .withApplicant(applicant)
                .withRespondents(respondents)
                .withThirdParties(thirdParties)
                .build();
    }

    private static List<CourtApplicationCase> linkedCases(final UUID... prosecutionCaseIds) {
        final List<CourtApplicationCase> cases = new ArrayList<>();
        Arrays.stream(prosecutionCaseIds).forEach(caseId -> cases.add(courtApplicationCase()
                .withProsecutionCaseId(caseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withProsecutionAuthorityId(randomUUID()).build())
                .build()));
        return cases;
    }

    private static CourtApplicationParty partyWithEmail(final String email) {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withPersonDetails(Person.person().withFirstName("First").withLastName("Last")
                        .withContact(ContactNumber.contactNumber().withPrimaryEmail(email).build())
                        .build())
                .build();
    }

    private static CourtApplicationParty partyWithAddress() {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withPersonDetails(Person.person().withFirstName("First").withLastName("Last")
                        .withAddress(Address.address().withAddress1("1 Test Street").withPostcode("AB1 2CD").build())
                        .build())
                .build();
    }

    private static CourtApplicationParty partyWithoutContact() {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withPersonDetails(Person.person().withFirstName("First").withLastName("Last").build())
                .build();
    }
}
