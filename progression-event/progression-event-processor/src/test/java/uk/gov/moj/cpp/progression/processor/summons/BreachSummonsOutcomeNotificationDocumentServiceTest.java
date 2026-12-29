package uk.gov.moj.cpp.progression.processor.summons;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.core.courts.Address.address;
import static uk.gov.justice.core.courts.BreachSummonsOutcomeNotificationRecorded.breachSummonsOutcomeNotificationRecorded;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase;
import static uk.gov.justice.core.courts.CourtApplicationParty.courtApplicationParty;
import static uk.gov.justice.core.courts.CourtApplicationType.courtApplicationType;
import static uk.gov.justice.core.courts.CourtDocument.courtDocument;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence;
import static uk.gov.justice.core.courts.Organisation.organisation;
import static uk.gov.justice.core.courts.ProsecutingAuthority.prosecutingAuthority;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.core.courts.SummonsTemplateType.BREACH;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.core.courts.ApplicantRole;
import uk.gov.justice.core.courts.BreachSummonsOutcomeNotificationRecorded;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.SummonsOutcome;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.helper.HearingNotificationHelper;
import uk.gov.moj.cpp.progression.service.DocumentGeneratorService;
import uk.gov.moj.cpp.progression.service.ProgressionService;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.Logger;

@ExtendWith(MockitoExtension.class)
public class BreachSummonsOutcomeNotificationDocumentServiceTest {

    private static final String RECORD_COMMAND = "progression.command.record-breach-summons-outcome-notification";
    private static final String TEMPLATE_NAME = "NXE_ApplicationOutcomeNotification";
    private static final UUID APPLICATION_ID = randomUUID();
    private static final UUID CASE_ID = randomUUID();
    private static final UUID SECOND_CASE_ID = randomUUID();
    private static final UUID PROSECUTION_AUTHORITY_ID = randomUUID();
    private static final String APPLICATION_TYPE_TITLE = "Breach of a community order (test)";
    private static final String PROBATION_NAME = "Test Probation Service";
    private static final String PROSECUTOR_NAME = "Test Prosecuting Authority";
    private static final String PROMPT_EMAIL = "overwritten@example.test";
    private static final LocalDate ORDER_DATE = LocalDate.of(2026, 12, 14);

    @Spy
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectToObjectConverter(new ObjectMapperProducer().objectMapper());

    @Spy
    private final ObjectToJsonObjectConverter objectToJsonObjectConverter = new ObjectToJsonObjectConverter(new ObjectMapperProducer().objectMapper());

    @Mock
    private Sender sender;

    @Mock
    private ProgressionService progressionService;

    @Mock
    private DocumentGeneratorService documentGeneratorService;

    @Mock
    private CourtDocumentObjectService courtDocumentObjectService;

    @Mock
    private HearingNotificationHelper hearingNotificationHelper;

    @Mock
    private Logger logger;

    @InjectMocks
    private BreachSummonsOutcomeNotificationDocumentService breachSummonsOutcomeNotificationDocumentService;

    @Captor
    private ArgumentCaptor<Envelope<JsonObject>> commandCaptor;

    @Captor
    private ArgumentCaptor<JsonObject> payloadCaptor;

    @Test
    public void shouldRequestApprovedOutcomeNotificationForProbationApplicant() {
        final JsonEnvelope sourceEvent = sourceEvent("progression.event.summons-data-prepared");

        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent, breachApplication(probationApplicant()), SummonsOutcome.APPROVED, PROMPT_EMAIL, null);

        verify(sender).send(commandCaptor.capture());
        final Envelope<JsonObject> command = commandCaptor.getValue();
        assertThat(command.metadata().name(), is(RECORD_COMMAND));
        final JsonObject payload = command.payload();
        assertThat(payload.getString("applicationId"), is(APPLICATION_ID.toString()));
        assertThat(payload.getString("summonsOutcome"), is("APPROVED"));
        assertThat(payload.getString("applicantRole"), is("PROBATION"));
        assertThat(payload.getString("emailAddress"), is(PROMPT_EMAIL));
        assertThat(payload.getString("sourceEventId"), is(sourceEvent.metadata().id().toString()));
        assertThat(payload.containsKey("reasons"), is(false));
    }

    @Test
    public void shouldRequestRejectedOutcomeNotificationWithReasonsForOriginalCaseProsecutor() {
        final JsonEnvelope sourceEvent = sourceEvent("progression.event.court-application-summons-rejected");
        final List<String> reasons = List.of("Insufficient information", "Out of time");

        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent, breachApplication(prosecutorApplicant(PROSECUTION_AUTHORITY_ID)), SummonsOutcome.REJECTED, PROMPT_EMAIL, reasons);

        verify(sender).send(commandCaptor.capture());
        final JsonObject payload = commandCaptor.getValue().payload();
        assertThat(payload.getString("summonsOutcome"), is("REJECTED"));
        assertThat(payload.getString("applicantRole"), is("PROSECUTOR"));
        assertThat(payload.getJsonArray("reasons").getString(0), is("Insufficient information"));
        assertThat(payload.getJsonArray("reasons").getString(1), is("Out of time"));
    }

    @Test
    public void shouldNotRequestOutcomeNotificationForYouthOffendingTeamApplicant() {
        final CourtApplicationParty youthOffendingTeam = courtApplicationParty()
                .withId(randomUUID())
                .withOrganisation(organisation().withName("Test Youth Offending Team").withIsProbationBreach(false).build())
                .build();

        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent("progression.event.summons-data-prepared"), breachApplication(youthOffendingTeam), SummonsOutcome.APPROVED, PROMPT_EMAIL, null);

        verifyNoInteractions(sender);
    }

    @Test
    public void shouldNotRequestOutcomeNotificationForProsecutorWhoIsNotTheOriginalCaseProsecutor() {
        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent("progression.event.summons-data-prepared"),
                breachApplication(prosecutorApplicant(randomUUID())), SummonsOutcome.APPROVED, PROMPT_EMAIL, null);

        verifyNoInteractions(sender);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    public void shouldNotRequestOutcomeNotificationWithoutApplicantEmail(final String emailAddress) {
        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent("progression.event.summons-data-prepared"),
                breachApplication(probationApplicant()), SummonsOutcome.APPROVED, emailAddress, null);

        verifyNoInteractions(sender);
    }

    @Test
    public void shouldRenderApprovedNotificationOnceAndStoreEachCopyUnderItsOwnMaterial() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"), linkedCase(SECOND_CASE_ID, "TESTURN0002"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplication(recordedEvent, application);
        final String title = "Probation - Summons APPROVED - by Email";
        final CourtDocument applicationDocument = courtDocument().withCourtDocumentId(randomUUID()).build();
        when(courtDocumentObjectService.buildApplicationCourtDocument(eq(APPLICATION_ID), any(UUID.class), eq(title), eq(recordedEvent))).thenReturn(applicationDocument);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final ArgumentCaptor<List<UUID>> materialIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(documentGeneratorService).generateNonNowDocumentCopies(eq(recordedEvent), any(JsonObject.class), eq(TEMPLATE_NAME), materialIdsCaptor.capture(), eq(title));
        final List<UUID> materialIds = materialIdsCaptor.getValue();
        assertThat(materialIds, hasSize(3));
        assertThat(Set.copyOf(materialIds), hasSize(3));
        verify(courtDocumentObjectService).buildApplicationCourtDocument(eq(APPLICATION_ID), eq(materialIds.get(0)), eq(title), eq(recordedEvent));
        verify(progressionService).createCourtDocument(recordedEvent, singletonList(applicationDocument));
        verify(hearingNotificationHelper).addCourtDocument(recordedEvent, CASE_ID, materialIds.get(1), title);
        verify(hearingNotificationHelper).addCourtDocument(recordedEvent, SECOND_CASE_ID, materialIds.get(2), title);
    }

    @Test
    public void shouldBuildApprovedPayloadWithPromptEmailApplicantAddressAndNoAmendmentDate() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final JsonObject payload = renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email");
        final JsonObject addressee = payload.getJsonObject("addressee");
        assertThat(addressee.getString("name"), is(PROBATION_NAME));
        assertThat(addressee.getString("emailAddress"), is(PROMPT_EMAIL));
        assertThat(addressee.getString("address1"), is("1 Test Street"));
        assertThat(addressee.getString("address2"), is("Test Town"));
        assertThat(addressee.containsKey("address3"), is(false));
        assertThat(addressee.containsKey("address4"), is(false));
        assertThat(addressee.containsKey("address5"), is(false));
        assertThat(addressee.getString("postcode"), is("AA1 1AA"));
        assertThat(payload.getString("orderDate"), is("2026-12-14"));
        assertThat(payload.containsKey("amendmentDate"), is(false));
        assertThat(payload.getString("applicationType"), is(APPLICATION_TYPE_TITLE));
        assertThat(payload.getString("applicationOutcome"), is("Summons approved"));
        assertThat(payload.getString("caseUrn"), is("TESTURN0001"));
        assertThat(payload.getString("applicantType"), is("Probation"));
        assertThat(payload.getJsonArray("respondents").size(), is(1));
        assertThat(payload.getJsonArray("respondents").getJsonObject(0).getString("type"), is("Defendant"));
        assertThat(payload.containsKey("reasons"), is(false));
        assertThat(payload.containsKey("applicantName"), is(false));
    }

    @Test
    public void shouldBuildRejectedPayloadWithReasonsForProsecutor() {
        final CourtApplication application = breachApplication(prosecutorApplicant(PROSECUTION_AUTHORITY_ID), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.REJECTED, ApplicantRole.PROSECUTOR, false, List.of("Insufficient information")), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final JsonObject payload = renderedPayload(recordedEvent, "Prosecutor - Summons REJECTED - by Email");
        assertThat(payload.getJsonObject("addressee").getString("name"), is(PROSECUTOR_NAME));
        assertThat(payload.getString("applicationOutcome"), is("Summons rejected"));
        assertThat(payload.getString("applicantType"), is("Prosecutor"));
        assertThat(payload.getString("reasons"), is("Insufficient information"));
    }

    @Test
    public void shouldJoinReasonsOnePerLineAndSkipBlankOnesForTheTemplate() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.REJECTED, ApplicantRole.PROBATION, false,
                List.of("Insufficient information", "  ", " Out of time ")), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons REJECTED - by Email").getString("reasons"), is("Insufficient information\nOut of time"));
    }

    @Test
    public void shouldOmitReasonsWhenAllRecordedReasonsAreBlank() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.REJECTED, ApplicantRole.PROBATION, false, List.of(" ")), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons REJECTED - by Email").containsKey("reasons"), is(false));
    }

    @Test
    public void shouldShowAmendmentDateAndOriginalOrderDateOnAmendedRecord() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, true, null), "2026-12-21T09:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final JsonObject payload = renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email");
        assertThat(payload.getString("orderDate"), is("2026-12-14"));
        assertThat(payload.getString("amendmentDate"), is("2026-12-21"));
    }

    @Test
    public void shouldSendOneUnnumberedDefendantPerRespondentForTheTemplateToNumber() {
        final CourtApplication application = courtApplication().withValuesFrom(breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001")))
                .withRespondents(List.of(respondent(), respondent()))
                .build();
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final JsonObject payload = renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email");
        assertThat(payload.getJsonArray("respondents").size(), is(2));
        assertThat(payload.getJsonArray("respondents").getJsonObject(0).getString("type"), is("Defendant"));
        assertThat(payload.getJsonArray("respondents").getJsonObject(1).getString("type"), is("Defendant"));
    }

    @Test
    public void shouldUseSubjectAsRespondentWhenApplicationHasNoRespondents() {
        final CourtApplication application = courtApplication().withValuesFrom(breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001")))
                .withRespondents(emptyList())
                .build();
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final JsonObject payload = renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email");
        assertThat(payload.getJsonArray("respondents").size(), is(1));
        assertThat(payload.getJsonArray("respondents").getJsonObject(0).getString("type"), is("Defendant"));
    }

    @Test
    public void shouldUseProsecutionAuthorityReferenceWhenLinkedCaseHasNoUrn() {
        final CourtApplicationCase caseWithoutUrn = courtApplicationCase()
                .withProsecutionCaseId(CASE_ID)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                        .withProsecutionAuthorityId(PROSECUTION_AUTHORITY_ID)
                        .withProsecutionAuthorityReference("TESTREF0001")
                        .build())
                .build();
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, breachApplication(probationApplicant(), caseWithoutUrn));

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email").getString("caseUrn"), is("TESTREF0001"));
    }

    @Test
    public void shouldUseCourtOrderCaseUrnAndStoreInThatCaseWhenApplicationHasNoLinkedCases() {
        final CourtApplication application = courtOrderBreachApplication(probationApplicant(), "TESTAPPREF0001",
                breachedOffence(CASE_ID, "TESTURN0003"), breachedOffence(CASE_ID, "TESTURN0003"), breachedOffence(SECOND_CASE_ID, "TESTURN0004"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        final String title = "Probation - Summons APPROVED - by Email";
        assertThat(renderedPayload(recordedEvent, title).getString("caseUrn"), is("TESTURN0003"));
        verify(hearingNotificationHelper).addCourtDocument(eq(recordedEvent), eq(CASE_ID), any(UUID.class), eq(title));
        verify(hearingNotificationHelper).addCourtDocument(eq(recordedEvent), eq(SECOND_CASE_ID), any(UUID.class), eq(title));
        verify(hearingNotificationHelper, times(2)).addCourtDocument(any(), any(), any(), any());
    }

    @Test
    public void shouldFallBackToApplicationReferenceWhenNoLinkedCaseHasAReference() {
        final CourtApplication application = courtOrderBreachApplication(probationApplicant(), "TESTAPPREF0001");
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.REJECTED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons REJECTED - by Email").getString("caseUrn"), is("TESTAPPREF0001"));
        verify(hearingNotificationHelper, never()).addCourtDocument(any(), any(), any(), any());
    }

    @Test
    public void shouldOmitCaseUrnWhenThereIsNoCaseOrApplicationReference() {
        final CourtApplication application = courtOrderBreachApplication(probationApplicant(), null);
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email").containsKey("caseUrn"), is(false));
    }

    @Test
    public void shouldRequestOutcomeNotificationForProsecutorOfTheBreachedOrdersCase() {
        breachSummonsOutcomeNotificationDocumentService.requestRecord(sourceEvent("progression.event.summons-data-prepared"),
                courtOrderBreachApplication(prosecutorApplicant(PROSECUTION_AUTHORITY_ID), "TESTAPPREF0001", breachedOffence(CASE_ID, "TESTURN0003")),
                SummonsOutcome.APPROVED, PROMPT_EMAIL, null);

        verify(sender).send(commandCaptor.capture());
        assertThat(commandCaptor.getValue().payload().getString("applicantRole"), is("PROSECUTOR"));
    }

    @Test
    public void shouldContainRenderFailureAndLogItWithoutPersonalData() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplication(recordedEvent, application);
        doThrow(new IllegalStateException("template failed for " + PROMPT_EMAIL))
                .when(documentGeneratorService).generateNonNowDocumentCopies(any(), any(), anyString(), anyList(), anyString());

        assertDoesNotThrow(() -> breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent));

        verify(progressionService, never()).createCourtDocument(any(), any());
        verify(hearingNotificationHelper, never()).addCourtDocument(any(), any(), any(), any());
        final ArgumentCaptor<String> format = ArgumentCaptor.forClass(String.class);
        verify(logger).error(format.capture(), eq(APPLICATION_ID), eq(sourceEventIdOf(recordedEvent)), eq("render"), eq("IllegalStateException"));
        assertThat(format.getValue(), not(containsString(PROMPT_EMAIL)));
    }

    @Test
    public void shouldLogStoreStageWhenStoringFailsAfterRender() {
        final CourtApplication application = breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001"));
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplication(recordedEvent, application);
        when(courtDocumentObjectService.buildApplicationCourtDocument(eq(APPLICATION_ID), any(UUID.class), anyString(), eq(recordedEvent)))
                .thenThrow(new RuntimeException("document type lookup failed"));

        assertDoesNotThrow(() -> breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent));

        verify(logger).error(anyString(), eq(APPLICATION_ID), eq(sourceEventIdOf(recordedEvent)), eq("store"), eq("RuntimeException"));
        verify(hearingNotificationHelper, never()).addCourtDocument(any(), any(), any(), any());
    }

    @Test
    public void shouldStillStoreWhenApplicationTypeHasNoTitle() {
        final CourtApplication application = courtApplication().withValuesFrom(breachApplication(probationApplicant(), linkedCase(CASE_ID, "TESTURN0001")))
                .withType(courtApplicationType().withId(randomUUID()).withSummonsTemplateType(BREACH).build())
                .build();
        final JsonEnvelope recordedEvent = recordedEvent(recorded(SummonsOutcome.APPROVED, ApplicantRole.PROBATION, false, null), "2026-12-14T10:00:00Z");
        givenApplicationAndDocuments(recordedEvent, application);

        breachSummonsOutcomeNotificationDocumentService.generateAndStoreRecord(recordedEvent);

        assertThat(renderedPayload(recordedEvent, "Probation - Summons APPROVED - by Email").containsKey("applicationType"), is(false));
        verify(progressionService).createCourtDocument(eq(recordedEvent), any());
    }

    private UUID sourceEventIdOf(final JsonEnvelope recordedEvent) {
        return UUID.fromString(recordedEvent.payloadAsJsonObject().getString("sourceEventId"));
    }

    private void givenApplication(final JsonEnvelope recordedEvent, final CourtApplication application) {
        final JsonObject applicationJson = createObjectBuilder().add("courtApplication", objectToJsonObjectConverter.convert(application)).build();
        when(progressionService.getCourtApplicationById(recordedEvent, APPLICATION_ID.toString())).thenReturn(of(applicationJson));
    }

    private void givenApplicationAndDocuments(final JsonEnvelope recordedEvent, final CourtApplication application) {
        givenApplication(recordedEvent, application);
        when(courtDocumentObjectService.buildApplicationCourtDocument(eq(APPLICATION_ID), any(UUID.class), anyString(), eq(recordedEvent)))
                .thenReturn(courtDocument().withCourtDocumentId(randomUUID()).build());
    }

    private JsonObject renderedPayload(final JsonEnvelope recordedEvent, final String title) {
        verify(documentGeneratorService).generateNonNowDocumentCopies(eq(recordedEvent), payloadCaptor.capture(), eq(TEMPLATE_NAME), anyList(), eq(title));
        return payloadCaptor.getValue();
    }

    private BreachSummonsOutcomeNotificationRecorded recorded(final SummonsOutcome outcome, final ApplicantRole applicantType, final boolean isAmended, final List<String> reasons) {
        return breachSummonsOutcomeNotificationRecorded()
                .withApplicationId(APPLICATION_ID)
                .withSummonsOutcome(outcome)
                .withApplicantRole(applicantType)
                .withEmailAddress(PROMPT_EMAIL)
                .withReasons(reasons)
                .withSourceEventId(randomUUID())
                .withIsAmended(isAmended)
                .withOrderDate(ORDER_DATE)
                .build();
    }

    private JsonEnvelope recordedEvent(final BreachSummonsOutcomeNotificationRecorded recorded, final String createdAt) {
        return envelopeFrom(metadataBuilder()
                        .withId(randomUUID())
                        .withName("progression.event.breach-summons-outcome-notification-recorded")
                        .createdAt(ZonedDateTime.parse(createdAt)),
                objectToJsonObjectConverter.convert(recorded));
    }

    private JsonEnvelope sourceEvent(final String name) {
        return envelopeFrom(metadataBuilder().withId(randomUUID()).withName(name), createObjectBuilder().build());
    }

    @Test
    void shouldResolveNoLinkedCasesWhenApplicationHasNeitherLinkedCasesNorCourtOrder() {
        assertThat(BreachSummonsOutcomeNotificationDocumentService.linkedCases(courtApplication().withId(APPLICATION_ID).build()), is(anEmptyMap()));
    }

    @Test
    void shouldResolveCourtOrderCasesWhenApplicationHasNoLinkedCases() {
        final CourtApplication application = courtOrderBreachApplication(prosecutorApplicant(PROSECUTION_AUTHORITY_ID), null, breachedOffence(CASE_ID, "TESTURN0001"));

        final Map<UUID, ProsecutionCaseIdentifier> cases = BreachSummonsOutcomeNotificationDocumentService.linkedCases(application);

        assertThat(new ArrayList<>(cases.keySet()), contains(CASE_ID));
        assertThat(cases.get(CASE_ID).getCaseURN(), is("TESTURN0001"));
    }

    @Test
    void shouldResolveLinkedCasesFirstThenCourtOrderCasesEachOnceSkippingCasesWithoutAnId() {
        final UUID thirdCaseId = randomUUID();
        final CourtApplication application = courtApplication()
                .withValuesFrom(courtOrderBreachApplication(prosecutorApplicant(PROSECUTION_AUTHORITY_ID), null,
                        breachedOffence(CASE_ID, "TESTURN0001"), breachedOffence(SECOND_CASE_ID, "TESTURN0002-ORDER"), breachedOffence(null, "TESTURN0000"),
                        breachedOffence(CASE_ID, "TESTURN0001"), breachedOffence(thirdCaseId, "TESTURN0003")))
                .withCourtApplicationCases(List.of(linkedCase(SECOND_CASE_ID, "TESTURN0002"), linkedCase(null, "TESTURN0000")))
                .build();

        final Map<UUID, ProsecutionCaseIdentifier> cases = BreachSummonsOutcomeNotificationDocumentService.linkedCases(application);

        assertThat(new ArrayList<>(cases.keySet()), contains(SECOND_CASE_ID, CASE_ID, thirdCaseId));
        assertThat(cases.get(SECOND_CASE_ID).getCaseURN(), is("TESTURN0002"));
    }

    private CourtApplication breachApplication(final CourtApplicationParty applicant) {
        return breachApplication(applicant, linkedCase(CASE_ID, "TESTURN0001"));
    }

    private CourtApplication breachApplication(final CourtApplicationParty applicant, final CourtApplicationCase... cases) {
        return courtApplication()
                .withId(APPLICATION_ID)
                .withType(courtApplicationType().withId(randomUUID()).withType(APPLICATION_TYPE_TITLE).withSummonsTemplateType(BREACH).build())
                .withApplicant(applicant)
                .withSubject(respondent())
                .withRespondents(singletonList(respondent()))
                .withCourtApplicationCases(List.of(cases))
                .build();
    }

    private CourtApplication courtOrderBreachApplication(final CourtApplicationParty applicant, final String applicationReference, final CourtOrderOffence... offences) {
        return courtApplication().withValuesFrom(breachApplication(applicant, new CourtApplicationCase[0]))
                .withCourtApplicationCases(null)
                .withApplicationReference(applicationReference)
                .withCourtOrder(courtOrder().withId(randomUUID()).withOrderDate(ORDER_DATE).withCourtOrderOffences(List.of(offences)).build())
                .build();
    }

    private CourtOrderOffence breachedOffence(final UUID caseId, final String urn) {
        return courtOrderOffence()
                .withProsecutionCaseId(caseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withProsecutionAuthorityId(PROSECUTION_AUTHORITY_ID).withCaseURN(urn).build())
                .build();
    }

    private CourtApplicationCase linkedCase(final UUID caseId, final String urn) {
        return courtApplicationCase()
                .withProsecutionCaseId(caseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withProsecutionAuthorityId(PROSECUTION_AUTHORITY_ID).withCaseURN(urn).build())
                .build();
    }

    private CourtApplicationParty probationApplicant() {
        return courtApplicationParty()
                .withId(randomUUID())
                .withOrganisation(organisation()
                        .withName(PROBATION_NAME)
                        .withIsProbationBreach(true)
                        .withAddress(address().withAddress1("1 Test Street").withAddress2("Test Town").withPostcode("AA1 1AA").build())
                        .build())
                .build();
    }

    private CourtApplicationParty prosecutorApplicant(final UUID prosecutionAuthorityId) {
        return courtApplicationParty()
                .withId(randomUUID())
                .withProsecutingAuthority(prosecutingAuthority()
                        .withProsecutionAuthorityId(prosecutionAuthorityId)
                        .withName(PROSECUTOR_NAME)
                        .build())
                .build();
    }

    private CourtApplicationParty respondent() {
        return courtApplicationParty().withId(randomUUID()).build();
    }
}
