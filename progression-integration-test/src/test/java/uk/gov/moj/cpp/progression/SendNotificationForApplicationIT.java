package uk.gov.moj.cpp.progression;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.lang.String.format;
import static java.time.LocalDateTime.now;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.Assert.assertTrue;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClientProvider.newPrivateJmsMessageConsumerClientProvider;
import static uk.gov.moj.cpp.progression.helper.QueueUtil.retrieveMessageBody;
import static uk.gov.moj.cpp.progression.it.framework.ContextNameProvider.CONTEXT_NAME;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClientProvider.newPublicJmsMessageConsumerClientProvider;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClientProvider.newPublicJmsMessageProducerClientProvider;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.BOOLEAN;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_LOCAL_DATE;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.POST_CODE;
import static java.util.Collections.emptyList;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.initiateCourtProceedingsForCourtApplication;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.initiateCourtProceedingsForCourtApplicationWithCourtHearing;
import static uk.gov.moj.cpp.progression.applications.applicationHelper.ApplicationHelper.pollForApplicationAtAGlance;
import static uk.gov.moj.cpp.progression.helper.CaseHearingsQueryHelper.pollForHearing;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addCourtApplicationForApplicationAtAGlance;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.addProsecutionCaseToCrownCourt;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.civilCaseInitiateCourtProceedings;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.getApplicationFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.getCourtDocumentsByApplication;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.getCourtDocumentsPerCase;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollCaseAndGetHearingForDefendant;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.sendNotification;
import static uk.gov.moj.cpp.progression.stub.DefenceStub.stubForAssociatedOrganisation;
import static uk.gov.moj.cpp.progression.stub.NotificationServiceStub.verifyEmailNotificationIsNotRaisedWithContent;
import static uk.gov.moj.cpp.progression.stub.NotificationServiceStub.verifyEmailNotificationIsRaisedWithAttachment;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubGetDocumentsTypeAccess;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryCpsProsecutorData;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryProsecutorDataForGivenProsecutionAuthorityId;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;
import static uk.gov.moj.cpp.progression.util.ReferProsecutionCaseToCrownCourtHelper.getCivilProsecutionCaseMatchers;

import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClient;
import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClient;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.helper.QueueUtil;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import javax.json.Json;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.ReadContext;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.http.HttpStatus;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class SendNotificationForApplicationIT extends AbstractIT {

    private final JmsMessageProducerClient messageProducerClientPublic = newPublicJmsMessageProducerClientProvider().getMessageProducerClient();

    private static final String PUBLIC_LISTING_HEARING_CONFIRMED = "public.listing.hearing-confirmed";
    private static final String PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON = "progression.command.create-court-application-send-notification.json";
    private static final String CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_JSON = "applications/progression.initiate-court-proceedings-for-civil-proceedings-application-with-room.json";
    private static final String CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_AND_THIRD_PARTIES_JSON = "applications/progression.initiate-court-proceedings-for-civil-proceedings-application-with-room-and-third-parties.json";
    private static final String CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_AND_LINKED_EX_PARTE_CASE_JSON = "applications/progression.initiate-court-proceedings-for-civil-proceedings-application-with-room-and-linked-exparte-case.json";
    private static final String CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_LINKED_EX_PARTE_CASE_AND_THIRD_PARTIES_JSON = "applications/progression.initiate-court-proceedings-for-civil-proceedings-application-with-room-linked-exparte-case-and-third-parties.json";
    private static final String INDIVIDUAL_THIRD_PARTY_EMAIL = "exparte.individual.thirdparty@example.com";
    private static final String ORGANISATION_THIRD_PARTY_EMAIL = "exparte.organisation.thirdparty@example.com";
    private static final String PUBLIC_LISTING_HEARING_CONFIRMED_APPLICATION_WITH_LINKED_CASE_JSON = "public.listing.hearing-confirmed-application-with-linked-case.json";
    private static final String PUBLIC_LISTING_HEARING_CONFIRMED_APPLICATION_WITH_LINKED_EX_PARTE_CASE_NOTIFICATION_TRUE_JSON = "public.listing.hearing-confirmed-application-with-linked-exparte-case-notification-true.json";
    private static final String DEFENDANT_EMAIL = "harry.kane@spurs.co.uk";
    private static final String PROGRESSION_EVENT_EMAIL_REQUESTED = "progression.event.email-requested";
    private static final String NEW_HEARING_NOTIFICATION = "NewHearingNotification";
    private static final String CIVIL_CASE_PROSECUTOR_ID = "2daefec3-2f76-8109-82d9-2e60544a6c02";
    // hearing notifications are not sent for past-dated hearings, so the linked-case payload's sitting days are moved into the future
    private static final String FIRST_SITTING_DAY_IN_LINKED_CASE_PAYLOAD = "2018-09-28T12:13:00.000Z";
    private static final String SECOND_SITTING_DAY_IN_LINKED_CASE_PAYLOAD = "2018-09-30T09:30:00.000Z";
    private static final DateTimeFormatter UTC_DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");
    private static final String CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID = "5c559f19-ec94-43ec-a1fe-39a0ce7cfd50";
    private static final String CIVIL_PROCEEDINGS_PROSECUTION_AUTHORITY_ID = "3c39ec72-694b-4d3e-87ea-0e84fabf6816";
    public static final String PROGRESSION_COMMAND_SEND_NOTIFICATION_FOR_APPLICATION_JSON = "progression.command.send-notification-for-application.json";
    private static final StringToJsonObjectConverter stringToJsonObjectConverter = new StringToJsonObjectConverter();
    private static final String PUBLIC_PROGRESSION_EVENTS_WELSH_TRANSLATION_REQUIRED = "public.progression.welsh-translation-required";
    // CHD-3431: stored titles of application hearing notices and the case section their copies go to
    private static final String APPLICANT_NOTICE_BY_EMAIL = "Applicant application hearing notice - by Email";
    private static final String RESPONDENT_NOTICE_BY_EMAIL = "Respondent application hearing notice - by Email";
    private static final String APPLICATION_HEARING_NOTICE = "application hearing notice";
    private static final String APPLICANT_WELSH_NOTICE = "Applicant application hearing notice";
    private static final String CHANNEL_SUFFIX = " - by ";
    private static final String POSTAL_NOTIFICATION = "PostalNotification";
    private static final String ELECTRONIC_NOTIFICATIONS_DOCUMENT_TYPE_ID = "f471eb51-614c-4447-bd8d-28f9c2815c9e";

    private JmsMessageConsumerClient consumerForPublicEvent;

    private String userId;
    private String caseId;
    private String defendantId;
    private String hearingId;
    private String courtCentreId;
    private String courtApplicationId;
    private String particulars;
    private String applicantReceivedDate;
    private String applicationType;
    private Boolean appeal;
    private Boolean applicantAppellantFlag;
    private String paymentReference;
    private String applicantSynonym;
    private String applicantFirstName;
    private String applicantLastName;
    private String applicantNationality;
    private String applicantRemandStatus;
    private String applicantRepresentation;
    private String interpreterLanguageNeeds;
    private LocalDate applicantDoB;
    private String applicantAddress1;
    private String applicantAddress2;
    private String applicantAddress3;
    private String applicantAddress4;
    private String applicantAddress5;
    private String applicantPostCode;
    private String applicationReference;
    private String respondentDefendantId;
    private String respondentOrganisationName;
    private String respondentOrganisationAddress1;
    private String respondentOrganisationAddress2;
    private String respondentOrganisationAddress3;
    private String respondentOrganisationAddress4;
    private String respondentOrganisationAddress5;
    private String respondentOrganisationPostcode;
    private String respondentRepresentativeFirstName;
    private String respondentRepresentativeLastName;
    private String respondentRepresentativePosition;
    private String prosecutionCaseId;
    private String prosecutionAuthorityId;
    private String prosecutionAuthorityCode;
    private String prosecutionAuthorityReference;
    private String defenceOrganisationEmail;

    @BeforeEach
    public void setUp() {
        setupData();
        stubQueryCpsProsecutorData("/restResource/referencedata.query.cps.prosecutor.by.oucode.json", randomUUID(), HttpStatus.SC_OK);
        // the application documents query checks each document's type access in reference data
        stubGetDocumentsTypeAccess("/restResource/get-all-document-type-access.json");
        consumerForPublicEvent =
                newPublicJmsMessageConsumerClientProvider().withEventNames(PUBLIC_PROGRESSION_EVENTS_WELSH_TRANSLATION_REQUIRED).getMessageConsumerClient();

        defenceOrganisationEmail = randomAlphanumeric(15) + "-defenceorg@email.com";
    }

    @Test
    void shouldSendNotificationWhenApplicationCreated() throws Exception {
        givenDefendantIsRepresentedByDefenceOrganisation(respondentDefendantId);
        addProsecutionCaseToCrownCourt(caseId, defendantId);
        hearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        doHearingConfirmedAndVerify();
        final String parentApplicationId = randomUUID().toString();
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, parentApplicationId, null);
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, courtApplicationId, parentApplicationId);
        verifyApplicationAtAGlance(courtApplicationId);
        doSendNotification(PROGRESSION_COMMAND_SEND_NOTIFICATION_FOR_APPLICATION_JSON, parentApplicationId, false, false);
        verifyEmailNotificationIsRaisedWithAttachment(singletonList(defenceOrganisationEmail));
        verifyEmailNotificationIsRaisedWithAttachment(singletonList("applicant@email.com"));
    }

    @Test
    void shouldSendPublicEventWhenApplicationCreatedWithWelshTranslationRequired() throws Exception {
        stubForAssociatedOrganisation("stub-data/defence.get-associated-organisation.json", respondentDefendantId);
        addProsecutionCaseToCrownCourt(caseId, defendantId);
        hearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        doHearingConfirmedAndVerify();
        final String parentApplicationId = randomUUID().toString();
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, parentApplicationId, null);
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, courtApplicationId, parentApplicationId);
        verifyApplicationAtAGlance(courtApplicationId);
        doSendNotification(PROGRESSION_COMMAND_SEND_NOTIFICATION_FOR_APPLICATION_JSON, parentApplicationId, false, true);
        verifyPublicEvent();
    }

    @Test
    void shouldTitleEmailedApplicationNoticesByRoleAndCopyThemToTheLinkedCase() throws Exception {
        // the application is linked to the case created below, so emailed notices are also stored on that case
        prosecutionCaseId = caseId;
        givenDefendantIsRepresentedByDefenceOrganisation(respondentDefendantId);
        addProsecutionCaseToCrownCourt(caseId, defendantId);
        hearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        doHearingConfirmedAndVerify();
        final String parentApplicationId = randomUUID().toString();
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, parentApplicationId, null);
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, courtApplicationId, parentApplicationId);

        doSendNotification(PROGRESSION_COMMAND_SEND_NOTIFICATION_FOR_APPLICATION_JSON, parentApplicationId, false, false);

        // sending is unchanged
        verifyEmailNotificationIsRaisedWithAttachment(singletonList(defenceOrganisationEmail));
        verifyEmailNotificationIsRaisedWithAttachment(singletonList("applicant@email.com"));

        // application material: titled by the recipient's role and the channel used, no longer "PostalNotification"
        getCourtDocumentsByApplication(userId, courtApplicationId, new Matcher[]{
                withJsonPath("$.documentIndices[*].document.name", hasItem(APPLICANT_NOTICE_BY_EMAIL)),
                withJsonPath("$.documentIndices[*].document.name", hasItem(RESPONDENT_NOTICE_BY_EMAIL)),
                withJsonPath("$.documentIndices[*].document.name", not(hasItem(POSTAL_NOTIFICATION)))
        });

        // linked case: a copy of each emailed notice, with the same title, in Electronic Notifications
        getCourtDocumentsPerCase(userId, caseId, new Matcher[]{
                withJsonPath(documentTypeIdsOfDocumentsNamed(APPLICANT_NOTICE_BY_EMAIL), hasItem(ELECTRONIC_NOTIFICATIONS_DOCUMENT_TYPE_ID)),
                withJsonPath(documentTypeIdsOfDocumentsNamed(RESPONDENT_NOTICE_BY_EMAIL), hasItem(ELECTRONIC_NOTIFICATIONS_DOCUMENT_TYPE_ID))
        });
    }

    @Test
    void shouldTitleWelshApplicationNoticesByRoleOnlyAndNotCopyThemToTheLinkedCase() throws Exception {
        prosecutionCaseId = caseId;
        stubForAssociatedOrganisation("stub-data/defence.get-associated-organisation.json", respondentDefendantId);
        addProsecutionCaseToCrownCourt(caseId, defendantId);
        hearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        doHearingConfirmedAndVerify();
        final String parentApplicationId = randomUUID().toString();
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, parentApplicationId, null);
        doAddCourtApplicationAndVerify(PROGRESSION_COMMAND_CREATE_COURT_APPLICATION_JSON, courtApplicationId, parentApplicationId);

        doSendNotification(PROGRESSION_COMMAND_SEND_NOTIFICATION_FOR_APPLICATION_JSON, parentApplicationId, false, true);
        verifyPublicEvent();

        // Welsh notices are stored, not sent, and titled by role only, with no reference to email or post (BR7, OQ-2)
        getCourtDocumentsByApplication(userId, courtApplicationId, new Matcher[]{
                withJsonPath("$.documentIndices[*].document.name", hasItem(APPLICANT_WELSH_NOTICE)),
                withJsonPath("$.documentIndices[*].document.name", not(hasItem(containsString(CHANNEL_SUFFIX)))),
                withJsonPath("$.documentIndices[*].document.name", not(hasItem(POSTAL_NOTIFICATION)))
        });

        // only emailed notices are copied to the linked case; checked after the application copies exist (above)
        getCourtDocumentsPerCase(userId, caseId, new Matcher[]{
                withJsonPath("$.documentIndices[*].document.name", not(hasItem(containsString(APPLICATION_HEARING_NOTICE)))),
                withJsonPath("$.documentIndices[*].document.name", not(hasItem(POSTAL_NOTIFICATION)))
        });
    }

    private static String documentTypeIdsOfDocumentsNamed(final String documentName) {
        return format("$.documentIndices[?(@.document.name == '%s')].document.documentTypeId", documentName);
    }

    @Test
    void shouldOnlyNotifyProsecutorForCivilProceedingsApplicationWhenLinkedCaseHasExParteOffence() throws Exception {

        final String materialIdOne = randomUUID().toString();
        final String materialIdTwo = randomUUID().toString();
        final String referralId = randomUUID().toString();
        final String feesId = randomUUID().toString();
        final String listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        final String earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        final String defendantDoB = LocalDate.now().minusYears(30).toString();
        final String courtCentreName = "Lavender Hill Magistrates' Court";

        civilCaseInitiateCourtProceedings(caseId, defendantId, materialIdOne, materialIdTwo, referralId, listedStartDateTime, earliestStartDateTime, defendantDoB, feesId);

        final Matcher<? super ReadContext>[] prosecutionCaseMatchers = getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList());
        pollProsecutionCasesProgressionFor(caseId, prosecutionCaseMatchers);

        stubForAssociatedOrganisation("stub-data/defence.get-no-associated-organisation.json", CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID);
        stubApplicantIsNotCpsProsecutor();

        final String applicationHearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        initiateCourtProceedingsForCourtApplicationWithCourtHearing(courtApplicationId, caseId, applicationHearingId, CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_JSON);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));

        doHearingConfirmedForApplicationAndVerify(applicationHearingId, courtCentreName);

        verifyEmailNotificationIsRaisedWithAttachment(singletonList("michael.page2@cityoflondon.gov.uk"));

        verifyEmailNotificationIsNotRaisedWithContent("johnone.smith@example.com");
    }

    @Test
    void shouldOnlyNotifyProsecutorForExParteCivilApplicationWithDefenceOrganisation() throws Exception {

        final String materialIdOne = randomUUID().toString();
        final String materialIdTwo = randomUUID().toString();
        final String referralId = randomUUID().toString();
        final String feesId = randomUUID().toString();
        final String listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        final String earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        final String defendantDoB = LocalDate.now().minusYears(30).toString();
        final String courtCentreName = "Lavender Hill Magistrates' Court";

        civilCaseInitiateCourtProceedings(caseId, defendantId, materialIdOne, materialIdTwo, referralId, listedStartDateTime, earliestStartDateTime, defendantDoB, feesId);

        final Matcher<? super ReadContext>[] prosecutionCaseMatchers = getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList());
        pollProsecutionCasesProgressionFor(caseId, prosecutionCaseMatchers);

        givenDefendantIsRepresentedByDefenceOrganisation(CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID);
        stubApplicantIsNotCpsProsecutor();

        final String applicationHearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        initiateCourtProceedingsForCourtApplicationWithCourtHearing(courtApplicationId, caseId, applicationHearingId, CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_JSON);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));

        doHearingConfirmedForApplicationAndVerify(applicationHearingId, courtCentreName);

        verifyEmailNotificationIsRaisedWithAttachment(singletonList("michael.page2@cityoflondon.gov.uk"));

        verifyEmailNotificationIsNotRaisedWithContent(defenceOrganisationEmail);

        verifyEmailNotificationIsNotRaisedWithContent("johnone.smith@example.com");
    }

    @Test
    void shouldOnlyNotifyProsecutorForExParteCivilApplicationWithDefenceOrganisationAndThirdParties() throws Exception {

        final String materialIdOne = randomUUID().toString();
        final String materialIdTwo = randomUUID().toString();
        final String referralId = randomUUID().toString();
        final String feesId = randomUUID().toString();
        final String listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        final String earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        final String defendantDoB = LocalDate.now().minusYears(30).toString();
        final String courtCentreName = "Lavender Hill Magistrates' Court";

        civilCaseInitiateCourtProceedings(caseId, defendantId, materialIdOne, materialIdTwo, referralId, listedStartDateTime, earliestStartDateTime, defendantDoB, feesId);

        final Matcher<? super ReadContext>[] prosecutionCaseMatchers = getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList());
        pollProsecutionCasesProgressionFor(caseId, prosecutionCaseMatchers);

        givenDefendantIsRepresentedByDefenceOrganisation(CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID);
        stubApplicantIsNotCpsProsecutor();

        final String applicationHearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        initiateCourtProceedingsForCourtApplicationWithCourtHearing(courtApplicationId, caseId, applicationHearingId, CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_AND_THIRD_PARTIES_JSON);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));

        doHearingConfirmedForApplicationAndVerify(applicationHearingId, courtCentreName);

        verifyEmailNotificationIsRaisedWithAttachment(singletonList("michael.page2@cityoflondon.gov.uk"));

        verifyEmailNotificationIsNotRaisedWithContent("johnone.smith@example.com");
        verifyEmailNotificationIsNotRaisedWithContent(defenceOrganisationEmail);
        verifyEmailNotificationIsNotRaisedWithContent(INDIVIDUAL_THIRD_PARTY_EMAIL);
        verifyEmailNotificationIsNotRaisedWithContent(ORGANISATION_THIRD_PARTY_EMAIL);
    }

    @Test
    void shouldOnlyNotifyProsecutorWhenApplicationIsRaisedOnNonExParteCaseWithExParteCaseSelected() throws Exception {

        final String exParteCaseId = randomUUID().toString();
        final String exParteCaseDefendantId = randomUUID().toString();
        final String listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        final String earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        final String defendantDoB = LocalDate.now().minusYears(30).toString();
        final String courtCentreName = "Lavender Hill Magistrates' Court";

        // Case A: ex-parte civil case
        civilCaseInitiateCourtProceedings(exParteCaseId, exParteCaseDefendantId, randomUUID().toString(), randomUUID().toString(), randomUUID().toString(),
                listedStartDateTime, earliestStartDateTime, defendantDoB, randomUUID().toString(), true);
        pollProsecutionCasesProgressionFor(exParteCaseId, getCivilProsecutionCaseMatchers(exParteCaseId, exParteCaseDefendantId, emptyList()));

        // Case B: non ex-parte civil case, the case the application is raised on
        civilCaseInitiateCourtProceedings(caseId, defendantId, randomUUID().toString(), randomUUID().toString(), randomUUID().toString(),
                listedStartDateTime, earliestStartDateTime, defendantDoB, randomUUID().toString(), false);
        pollProsecutionCasesProgressionFor(caseId, getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList()));

        stubForAssociatedOrganisation("stub-data/defence.get-no-associated-organisation.json", CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID);
        stubApplicantIsNotCpsProsecutor();

        // Case B (not ex-parte) is the first linked case and Case A (ex-parte) is selected as a further linked case
        final String applicationHearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        initiateCourtProceedingsForCourtApplication(courtApplicationId, caseId, exParteCaseId, CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_AND_LINKED_EX_PARTE_CASE_JSON, applicationHearingId);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));

        final JmsMessageConsumerClient emailRequestedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(PROGRESSION_EVENT_EMAIL_REQUESTED).getMessageConsumerClient();

        // both linked cases are on the application hearing and the hearing notice is sent to the parties
        final JsonEnvelope publicEventEnvelope = envelopeFrom(metadataBuilder()
                        .withId(randomUUID())
                        .withName(PUBLIC_LISTING_HEARING_CONFIRMED)
                        .withUserId(userId)
                        .build(),
                getHearingConfirmedWithLinkedExParteCaseJsonObject(applicationHearingId, exParteCaseId, exParteCaseDefendantId, courtCentreName));
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, publicEventEnvelope);

        verifyEmailNotificationIsRaisedWithAttachment(singletonList("michael.page2@cityoflondon.gov.uk"));

        verifyEmailNotificationIsNotRaisedWithContent("johnone.smith@example.com");

        verifyNoHearingNoticeEmailRequestedForDefendant(emailRequestedConsumer, List.of(caseId, exParteCaseId));
    }

    @Test
    void shouldOnlyNotifyProsecutorWhenApplicationHearingListsOnlyNonExParteCaseAndExParteCaseIsLinked() throws Exception {

        final String exParteCaseId = randomUUID().toString();
        final String exParteCaseDefendantId = randomUUID().toString();
        final String listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        final String earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        final String defendantDoB = LocalDate.now().minusYears(30).toString();
        final String courtCentreName = "Lavender Hill Magistrates' Court";

        // Case A: ex-parte civil case
        civilCaseInitiateCourtProceedings(exParteCaseId, exParteCaseDefendantId, randomUUID().toString(), randomUUID().toString(), randomUUID().toString(),
                listedStartDateTime, earliestStartDateTime, defendantDoB, randomUUID().toString(), true);
        pollProsecutionCasesProgressionFor(exParteCaseId, getCivilProsecutionCaseMatchers(exParteCaseId, exParteCaseDefendantId, emptyList()));

        // Case B: non ex-parte civil case for the same (matched) defendant, the case the application is raised on
        civilCaseInitiateCourtProceedings(caseId, defendantId, exParteCaseDefendantId, randomUUID().toString(), randomUUID().toString(), randomUUID().toString(),
                listedStartDateTime, earliestStartDateTime, defendantDoB, randomUUID().toString(), false);
        pollProsecutionCasesProgressionFor(caseId, getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList()));

        givenDefendantIsRepresentedByDefenceOrganisation(CIVIL_PROCEEDINGS_RESPONDENT_DEFENDANT_ID);
        stubForAssociatedOrganisation("stub-data/defence.get-no-associated-organisation.json", defendantId);
        stubForAssociatedOrganisation("stub-data/defence.get-no-associated-organisation.json", exParteCaseDefendantId);
        stubApplicantIsNotCpsProsecutor();
        // the hearing notice is only sent to a non CPS prosecutor of the case
        stubQueryProsecutorDataForGivenProsecutionAuthorityId("restResource/referencedata.query.prosecutor.not-cps.json", CIVIL_CASE_PROSECUTOR_ID, "GAXLC00");

        // Case B (not ex-parte) is the first linked case and Case A (ex-parte) is selected as a further linked case
        final String applicationHearingId = pollCaseAndGetHearingForDefendant(caseId, defendantId);
        initiateCourtProceedingsForCourtApplication(courtApplicationId, caseId, exParteCaseId, CIVIL_PROCEEDINGS_APPLICATION_WITH_ROOM_LINKED_EX_PARTE_CASE_AND_THIRD_PARTIES_JSON, applicationHearingId);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));

        final JmsMessageConsumerClient emailRequestedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(PROGRESSION_EVENT_EMAIL_REQUESTED).getMessageConsumerClient();

        // as listing sends it: only Case B (not ex-parte) is on the application hearing, and the hearing notice is sent to the parties
        final JsonEnvelope publicEventEnvelope = envelopeFrom(metadataBuilder()
                        .withId(randomUUID())
                        .withName(PUBLIC_LISTING_HEARING_CONFIRMED)
                        .withUserId(userId)
                        .build(),
                withSendNotificationToParties(getHearingConfirmedWithLinkedCaseJsonObject(applicationHearingId, caseId, defendantId, courtCentreId, courtCentreName, courtApplicationId)));
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, publicEventEnvelope);

        // application listed notification: only the prosecutor
        verifyEmailNotificationIsRaisedWithAttachment(singletonList("michael.page2@cityoflondon.gov.uk"));
        verifyEmailNotificationIsNotRaisedWithContent("johnone.smith@example.com");
        verifyEmailNotificationIsNotRaisedWithContent(defenceOrganisationEmail);
        verifyEmailNotificationIsNotRaisedWithContent(INDIVIDUAL_THIRD_PARTY_EMAIL);
        verifyEmailNotificationIsNotRaisedWithContent(ORGANISATION_THIRD_PARTY_EMAIL);

        // hearing notice: the prosecutor copy proves it was processed for Case B (not ex-parte), and the defendant
        // copy is generated and attached to the case materials but, as the hearing has an ex-parte case, not sent
        getCourtDocumentsPerCase(randomUUID().toString(), caseId, new Matcher[]{
                withJsonPath("$.documentIndices[*].document.name", hasItem(allOf(containsString(NEW_HEARING_NOTIFICATION), containsString("Prosecutor copy")))),
                withJsonPath("$.documentIndices[*].document.name", hasItem(allOf(containsString(NEW_HEARING_NOTIFICATION), containsString("Defendant copy"))))
        });

        verifyNoHearingNoticeEmailRequestedForDefendant(emailRequestedConsumer, List.of(caseId, exParteCaseId));
    }

    private static JsonObject withSendNotificationToParties(final JsonObject hearingConfirmed) {
        final JsonObjectBuilder hearingConfirmedBuilder = Json.createObjectBuilder();
        hearingConfirmed.forEach(hearingConfirmedBuilder::add);
        return hearingConfirmedBuilder.add("sendNotificationToParties", true).build();
    }

    private void verifyNoHearingNoticeEmailRequestedForDefendant(final JmsMessageConsumerClient emailRequestedConsumer, final List<String> caseIds) {
        Optional<JsonObject> emailRequested = retrieveMessageBody(emailRequestedConsumer);
        while (emailRequested.isPresent()) {
            final JsonObject payload = emailRequested.get();
            if (caseIds.contains(payload.getString("caseId", ""))) {
                payload.getJsonArray("notifications").getValuesAs(JsonObject.class)
                        .forEach(notification -> assertThat(notification.getString("sendToAddress", ""), not(DEFENDANT_EMAIL)));
            }
            emailRequested = retrieveMessageBody(emailRequestedConsumer);
        }
    }

    private void stubApplicantIsNotCpsProsecutor() {
        stubQueryProsecutorDataForGivenProsecutionAuthorityId("restResource/referencedata.query.prosecutor.not-cps.json",
                CIVIL_PROCEEDINGS_PROSECUTION_AUTHORITY_ID, "GAXLC00");
    }

    private void doHearingConfirmedForApplicationAndVerify(final String applicationHearingId, final String courtCentreName) {
        final JsonEnvelope publicEventEnvelope = envelopeFrom(metadataBuilder()
                        .withId(randomUUID())
                        .withName(PUBLIC_LISTING_HEARING_CONFIRMED)
                        .withUserId(userId)
                        .build(),
                getHearingConfirmedWithLinkedCaseJsonObject(applicationHearingId, caseId, defendantId, courtCentreId, courtCentreName, courtApplicationId));
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, publicEventEnvelope);
    }

    private JsonObject getHearingConfirmedWithLinkedCaseJsonObject(final String hearingId, final String caseId, final String defendantId,
                                                                    final String courtCentreId, final String courtCentreName, final String applicationId) {
        final String strPayload = getPayload(PUBLIC_LISTING_HEARING_CONFIRMED_APPLICATION_WITH_LINKED_CASE_JSON)
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("COURT_CENTRE_ID", courtCentreId)
                .replaceAll("COURT_CENTRE_NAME", courtCentreName)
                .replaceAll("APPLICATION_ID", applicationId)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replace(FIRST_SITTING_DAY_IN_LINKED_CASE_PAYLOAD, futureSittingDay(1))
                .replace(SECOND_SITTING_DAY_IN_LINKED_CASE_PAYLOAD, futureSittingDay(3));
        return stringToJsonObjectConverter.convert(strPayload);
    }

    private JsonObject getHearingConfirmedWithLinkedExParteCaseJsonObject(final String hearingId, final String exParteCaseId, final String exParteCaseDefendantId,
                                                                           final String courtCentreName) {
        final String strPayload = getPayload(PUBLIC_LISTING_HEARING_CONFIRMED_APPLICATION_WITH_LINKED_EX_PARTE_CASE_NOTIFICATION_TRUE_JSON)
                .replaceAll("EX_PARTE_CASE_REF", exParteCaseId)
                .replaceAll("EX_PARTE_DEFENDANT_REF", exParteCaseDefendantId)
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("COURT_CENTRE_ID", courtCentreId)
                .replaceAll("COURT_CENTRE_NAME", courtCentreName)
                .replaceAll("APPLICATION_ID", courtApplicationId)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replace(FIRST_SITTING_DAY_IN_LINKED_CASE_PAYLOAD, futureSittingDay(1))
                .replace(SECOND_SITTING_DAY_IN_LINKED_CASE_PAYLOAD, futureSittingDay(3));
        return stringToJsonObjectConverter.convert(strPayload);
    }

    private String futureSittingDay(final int daysFromNow) {
        return ZonedDateTime.now(ZoneOffset.UTC).plusDays(daysFromNow).format(UTC_DATE_TIME_FORMATTER);
    }

    private void givenDefendantIsRepresentedByDefenceOrganisation(final String defendantId) {
        final String payload = getPayload("stub-data/defence.get-associated-organisation-random-email.json").replace("RANDOM_EMAIL", defenceOrganisationEmail);
        final JsonObject payloadAsJsonObject = new StringToJsonObjectConverter().convert(payload);
        stubForAssociatedOrganisation(payloadAsJsonObject, defendantId);
    }

    private void doHearingConfirmedAndVerify() {

        final JsonEnvelope publicEventEnvelope = envelopeFrom(metadataBuilder()
                        .withId(randomUUID())
                        .withName(PUBLIC_LISTING_HEARING_CONFIRMED)
                        .withUserId(userId)
                        .build(),
                getHearingJsonObject("public.listing.hearing-confirmed-for-group-cases.json",
                        caseId, hearingId, defendantId, courtCentreId));
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, publicEventEnvelope);

        pollForHearing(hearingId,
                withJsonPath("$.hearing.id", is(hearingId))
        );
    }

    private JsonObject getHearingJsonObject(final String path, final String caseId, final String hearingId,
                                            final String defendantId, final String courtCentreId) {
        final String strPayload = getPayload(path)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replaceAll("COURT_CENTRE_ID", courtCentreId);
        return stringToJsonObjectConverter.convert(strPayload);
    }

    private void doAddCourtApplicationAndVerify(final String filename, final String courtApplicationId, final String parentApplicationId) throws Exception {
        addCourtApplicationForApplicationAtAGlance(caseId,
                courtApplicationId,
                particulars,
                applicantReceivedDate,
                applicationType,
                appeal,
                applicantAppellantFlag,
                paymentReference,
                applicantSynonym,
                applicantFirstName,
                applicantLastName,
                applicantNationality,
                applicantRemandStatus,
                applicantRepresentation,
                interpreterLanguageNeeds,
                applicantDoB,
                applicantAddress1,
                applicantAddress2,
                applicantAddress3,
                applicantAddress4,
                applicantAddress5,
                applicantPostCode,
                applicationReference,
                respondentDefendantId,
                respondentOrganisationName,
                respondentOrganisationAddress1,
                respondentOrganisationAddress2,
                respondentOrganisationAddress3,
                respondentOrganisationAddress4,
                respondentOrganisationAddress5,
                respondentOrganisationPostcode,
                respondentRepresentativeFirstName,
                respondentRepresentativeLastName,
                respondentRepresentativePosition,
                prosecutionCaseId,
                prosecutionAuthorityId,
                prosecutionAuthorityCode,
                prosecutionAuthorityReference,
                parentApplicationId,
                filename);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));
    }

    private void doSendNotification(final String filename, final String parentApplicationId, final Boolean isBoxWorkRequest,
                                    final Boolean isWelshTranslationRequired) throws Exception {
        sendNotification(caseId,
                courtApplicationId,
                particulars,
                applicantReceivedDate,
                applicationType,
                appeal,
                applicantAppellantFlag,
                paymentReference,
                applicantSynonym,
                applicantFirstName,
                applicantLastName,
                applicantNationality,
                applicantRemandStatus,
                applicantRepresentation,
                interpreterLanguageNeeds,
                applicantDoB,
                applicantAddress1,
                applicantAddress2,
                applicantAddress3,
                applicantAddress4,
                applicantAddress5,
                applicantPostCode,
                applicationReference,
                respondentOrganisationName,
                respondentOrganisationAddress1,
                respondentOrganisationAddress2,
                respondentOrganisationAddress3,
                respondentOrganisationAddress4,
                respondentOrganisationAddress5,
                respondentOrganisationPostcode,
                respondentRepresentativeFirstName,
                respondentRepresentativeLastName,
                respondentRepresentativePosition,
                prosecutionCaseId,
                prosecutionAuthorityId,
                prosecutionAuthorityCode,
                prosecutionAuthorityReference,
                parentApplicationId,
                filename,
                isBoxWorkRequest,
                isWelshTranslationRequired);

        final String caseResponse = getApplicationFor(courtApplicationId);
        assertThat(caseResponse, is(notNullValue()));
    }

    private void verifyApplicationAtAGlance(final String applicationId) {
        pollForApplicationAtAGlance(applicationId,
                withJsonPath("$.applicationId", equalTo(applicationId)),
                withJsonPath("$.applicationDetails.applicationReference", notNullValue()),
                withJsonPath("$.applicationDetails.applicationParticulars", equalTo(particulars)),
                withJsonPath("$.applicationDetails.applicationReceivedDate", equalTo(applicantReceivedDate)),
                withJsonPath("$.applicationDetails.applicationType", equalTo(applicationType)),
                withJsonPath("$.applicationDetails.appeal", equalTo(appeal)),
                withJsonPath("$.applicationDetails.applicantAppellantFlag", equalTo(applicantAppellantFlag)),
                withJsonPath("$.applicationDetails.aagResults.length()", equalTo(1)),
                withJsonPath("$.applicationDetails.aagResults[0].id", equalTo("f8e926eb-704a-457a-a794-8c3ad40d3113")),
                withJsonPath("$.applicationDetails.aagResults[0].label", equalTo("wording for results")),
                withJsonPath("$.applicationDetails.aagResults[0].orderedDate", equalTo("2019-01-01")),
                withJsonPath("$.applicationDetails.aagResults[0].lastSharedDateTime", equalTo("2019-02-01")),
                withJsonPath("$.applicationDetails.aagResults[0].amendmentDate", equalTo("2019-03-01")),
                withJsonPath("$.applicationDetails.aagResults[0].amendmentReason", equalTo("wording for amendment")),
                withJsonPath("$.applicationDetails.aagResults[0].amendedBy", equalTo("delegatedPowers a delegatedPowers b")),
                withJsonPath("$.applicationDetails.aagResults[0].resultText", equalTo("code - resultText")),
                withJsonPath("$.applicationDetails.aagResults[0].useResultText", equalTo(true)),
                withJsonPath("$.applicationDetails.paymentReference", equalTo(paymentReference)),
                withJsonPath("$.applicantDetails.address.address1", equalTo(applicantAddress1)),
                withJsonPath("$.applicantDetails.address.address2", equalTo(applicantAddress2)),
                withJsonPath("$.applicantDetails.address.address3", equalTo(applicantAddress3)),
                withJsonPath("$.applicantDetails.address.address4", equalTo(applicantAddress4)),
                withJsonPath("$.applicantDetails.address.address5", equalTo(applicantAddress5)),
                withJsonPath("$.applicantDetails.address.postcode", equalTo(applicantPostCode)),
                withJsonPath("$.applicantDetails.interpreterLanguageNeeds", equalTo(interpreterLanguageNeeds)),
                withJsonPath("$.applicantDetails.name", equalTo(format("%s %s", applicantFirstName, applicantLastName))),
                withJsonPath("$.applicantDetails.representation", equalTo(applicantRepresentation)),
                withJsonPath("$.respondentDetails[0].name", equalTo(respondentOrganisationName)),
                withJsonPath("$.respondentDetails.length()", equalTo(2)),
                withJsonPath("$.respondentDetails[0].address.address1", equalTo(respondentOrganisationAddress1)),
                withJsonPath("$.respondentDetails[0].address.address2", equalTo(respondentOrganisationAddress2)),
                withJsonPath("$.respondentDetails[0].address.address3", equalTo(respondentOrganisationAddress3)),
                withJsonPath("$.respondentDetails[0].address.address4", equalTo(respondentOrganisationAddress4)),
                withJsonPath("$.respondentDetails[0].address.address5", equalTo(respondentOrganisationAddress5)),
                withJsonPath("$.respondentDetails[0].address.postcode", equalTo(respondentOrganisationPostcode)),
                withJsonPath("$.respondentDetails[0].respondentRepresentatives[0].representativeName", equalTo(format("%s %s", respondentRepresentativeFirstName, respondentRepresentativeLastName))),
                withJsonPath("$.respondentDetails[0].respondentRepresentatives[0].representativePosition", equalTo(respondentRepresentativePosition)),
                withJsonPath("$.respondentDetails[1].name", equalTo("David lloyd")),
                withJsonPath("$.respondentDetails[1].address.address1", equalTo("44, Wilson Patten Street")),
                withJsonPath("$.linkedCases[0].prosecutionCaseId", equalTo(prosecutionCaseId)),
                withJsonPath("$.linkedCases[0].prosecutionCaseIdentifier.prosecutionAuthorityId", equalTo(prosecutionAuthorityId)),
                withJsonPath("$.linkedCases[0].prosecutionCaseIdentifier.prosecutionAuthorityCode", equalTo(prosecutionAuthorityCode)),
                withJsonPath("$.linkedCases[0].prosecutionCaseIdentifier.prosecutionAuthorityReference", equalTo(prosecutionAuthorityReference))
        );
    }

    private void setupData() {
        userId = randomUUID().toString();
        caseId = randomUUID().toString();
        defendantId = randomUUID().toString();
        courtCentreId = randomUUID().toString();
        courtApplicationId = randomUUID().toString();
        particulars = STRING.next();
        applicantReceivedDate = now().toLocalDate().toString();
        applicationType = STRING.next();
        appeal = BOOLEAN.next();
        applicantAppellantFlag = BOOLEAN.next();
        paymentReference = STRING.next();
        applicantSynonym = STRING.next();
        applicantFirstName = STRING.next();
        applicantLastName = STRING.next();
        applicantNationality = STRING.next();
        applicantRemandStatus = STRING.next();
        applicantRepresentation = STRING.next();
        interpreterLanguageNeeds = STRING.next();
        applicantDoB = PAST_LOCAL_DATE.next();
        applicantAddress1 = STRING.next();
        applicantAddress2 = STRING.next();
        applicantAddress3 = STRING.next();
        applicantAddress4 = STRING.next();
        applicantAddress5 = STRING.next();
        applicantPostCode = POST_CODE.next();
        applicationReference = RandomStringUtils.randomAlphanumeric(4).toUpperCase() + RandomStringUtils.randomNumeric(7);
        respondentDefendantId = randomUUID().toString();
        respondentOrganisationName = STRING.next();
        respondentOrganisationAddress1 = STRING.next();
        respondentOrganisationAddress2 = STRING.next();
        respondentOrganisationAddress3 = STRING.next();
        respondentOrganisationAddress4 = STRING.next();
        respondentOrganisationAddress5 = STRING.next();
        respondentOrganisationPostcode = POST_CODE.next();
        respondentRepresentativeFirstName = STRING.next();
        respondentRepresentativeLastName = STRING.next();
        respondentRepresentativePosition = STRING.next();
        prosecutionCaseId = randomUUID().toString();
        prosecutionAuthorityId = randomUUID().toString();
        prosecutionAuthorityCode = STRING.next();
        prosecutionAuthorityReference = STRING.next();
    }

    private void verifyPublicEvent() {
        final Optional<JsonObject> message = QueueUtil.retrieveMessageBody(consumerForPublicEvent);
        assertTrue(message.isPresent());
        final String applicantId = message.get().getJsonObject("welshTranslationRequired").getString("masterDefendantId");
        assertThat("88cdf36e-93e4-41b0-8277-17d9dba7f06f", is(applicantId));
    }

}
