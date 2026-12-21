package uk.gov.moj.cpp.progression;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.Collections.emptyList;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.SECONDS;
import static javax.json.Json.createArrayBuilder;
import static javax.json.Json.createObjectBuilder;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClientProvider.newPublicJmsMessageProducerClientProvider;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.moj.cpp.progression.helper.CaseHearingsQueryHelper.pollForHearing;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.getCourtDocumentsPerCase;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.initiateCourtProceedingsForGroupCases;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.listNewHearing;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.removeCaseFromGroupCases;
import static uk.gov.moj.cpp.progression.helper.QueueUtil.buildMetadata;
import static uk.gov.moj.cpp.progression.stub.DefenceStub.stubForAssociatedOrganisation;
import static uk.gov.moj.cpp.progression.stub.ListingStub.verifyPostListCourtHearing;
import static uk.gov.moj.cpp.progression.stub.ListingStub.verifyPostListCourtHearingForGroupCase;
import static uk.gov.moj.cpp.progression.stub.ReferenceDataStub.stubQueryProsecutorDataForGivenProsecutionAuthorityId;
import static uk.gov.moj.cpp.progression.stub.UsersAndGroupsStub.stubUserWithPermission;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;

import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClient;
import uk.gov.moj.cpp.progression.util.Pair;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CAD-939 (with CAD-1269): bulk civil cases get no hearing notice, while a case extracted from the bulk is
 * notified as a single case, including when it is still listed on the bulk hearing.
 * <p>
 * A hearing notice that is produced is filed to the case materials as a court document named
 * "NewHearingNotification ... Defendant copy|Prosecutor copy" (or "AmendedHearingNotification ..."), so the
 * court documents of each case show whether its notice was produced.
 */
@SuppressWarnings("squid:S1607")
public class BulkCivilHearingNoticeSuppressionIT extends AbstractIT {

    private static final String PUBLIC_LISTING_HEARING_CONFIRMED = "public.listing.hearing-confirmed";
    private static final String PUBLIC_LISTING_HEARING_UPDATED = "public.listing.hearing-updated";
    private static final String HEARING_NOTIFICATION = "HearingNotification";
    private static final String NEW_HEARING_NOTIFICATION = "NewHearingNotification";
    // prosecuting authority of the cases in progression.command.initiate-court-proceedings-for-group-cases.json
    private static final String GROUP_CASE_PROSECUTION_AUTHORITY_ID = "cf73207f-3ced-488a-82a0-3fba79c2ce85";
    private static final String GROUP_CASE_PROSECUTION_AUTHORITY_OU_CODE = "TFL";
    // prosecutor id progression stores on a created civil case (prosecutor.prosecutorId), used to look up the prosecutor
    private static final String CIVIL_CASE_PROSECUTOR_ID = "2daefec3-2f76-8109-82d9-2e60544a6c02";
    // court schedule booked in progression.list-new-hearing.json
    private static final String AD_HOC_COURT_SCHEDULE_ID = "8e837de0-743a-4a2c-9db3-b2e678c48729";
    private static final DateTimeFormatter UTC_DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");

    private final JmsMessageProducerClient messageProducerClientPublic = newPublicJmsMessageProducerClientProvider().getMessageProducerClient();
    private final StringToJsonObjectConverter stringToJsonObjectConverter = new StringToJsonObjectConverter();

    private String groupId;
    private String courtCentreId;
    private String courtCentreName;
    private String userId;
    private String listedStartDateTime;
    private String earliestStartDateTime;

    @BeforeEach
    public void setUp() {
        // remove-case-from-group-cases is allowed only with the bulk case management grant access permission
        stubUserWithPermission(USER_ID_VALUE_AS_ADMIN.toString(), getPayload("stub-data/usersgroups.remove-case-from-group-cases-permission.json"));
        // the prosecutor copy of a hearing notice is produced only for a non CPS prosecutor
        stubQueryProsecutorDataForGivenProsecutionAuthorityId("restResource/referencedata.query.prosecutor.not-cps.json",
                GROUP_CASE_PROSECUTION_AUTHORITY_ID, GROUP_CASE_PROSECUTION_AUTHORITY_OU_CODE);
        stubQueryProsecutorDataForGivenProsecutionAuthorityId("restResource/referencedata.query.prosecutor.not-cps.json",
                CIVIL_CASE_PROSECUTOR_ID, GROUP_CASE_PROSECUTION_AUTHORITY_OU_CODE);
        groupId = randomUUID().toString();
        courtCentreId = randomUUID().toString();
        courtCentreName = "Croydon Magistrate's Court";
        userId = randomUUID().toString();
        listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
    }

    // AC1 + CAD-1269: listing sends the group flags; a hearing of only bulk civil cases is stopped for the whole hearing
    @Test
    public void shouldNotProduceHearingNoticeWhenBulkCivilHearingIsConfirmed() throws Exception {
        final BulkGroup group = createBulkGroup(3);

        sendHearingConfirmed(group.hearingId, group.casesWithGroupFlags(emptyList()));
        pollForHearing(group.hearingId, withJsonPath("$.hearingListingStatus", is("HEARING_INITIALISED")));

        group.caseIds().forEach(this::verifyNoHearingNoticeProducedForCase);
    }

    // CAD-939: without group flags on the confirmed hearing, each case is still checked against its own stored flags
    @Test
    public void shouldNotProduceHearingNoticeForBulkCivilCasesWhenConfirmedHearingCarriesNoGroupFlags() throws Exception {
        final BulkGroup group = createBulkGroup(2);

        sendHearingConfirmed(group.hearingId, group.casesWithoutGroupFlags());
        pollForHearing(group.hearingId, withJsonPath("$.hearingListingStatus", is("HEARING_INITIALISED")));

        group.caseIds().forEach(this::verifyNoHearingNoticeProducedForCase);
    }

    // AC6/AC8: a case extracted from the bulk stays on the bulk hearing; only its defendant and prosecutor are notified
    @Test
    public void shouldProduceHearingNoticeOnlyForExtractedCaseOnBulkHearing() throws Exception {
        final BulkGroup group = createBulkGroup(3);
        final UUID extractedCaseId = group.caseToExtract();

        extractCase(group, extractedCaseId);

        sendHearingConfirmed(group.hearingId, group.casesWithGroupFlags(List.of(extractedCaseId)));

        verifyHearingNoticeProducedForCase(extractedCaseId.toString(), NEW_HEARING_NOTIFICATION);
        group.caseIds().stream()
                .filter(caseId -> !caseId.equals(extractedCaseId.toString()))
                .forEach(this::verifyNoHearingNoticeProducedForCase);
    }

    // AC5: an extracted case's own hearing (not a bulk hearing) is re-scheduled; its updated hearing notice is sent.
    // The event names only the extracted case: the processor and the helper work from the cases the event carries
    @Test
    public void shouldProduceAmendedHearingNoticeWhenExtractedCaseHearingIsUpdated() throws Exception {
        final BulkGroup group = createBulkGroup(2);
        final UUID extractedCaseId = extractCase(group);

        sendHearingUpdated(group.hearingId, group.onlyCase(extractedCaseId), false);

        verifyHearingNoticeProducedForCase(extractedCaseId.toString(), HEARING_NOTIFICATION);
    }

    // AC7: an extracted case adjourned to a next hearing of its own; the next hearing inherits group proceedings
    // from the bulk hearing it came from, yet its hearing notice is sent
    @Test
    public void shouldProduceHearingNoticeWhenExtractedCaseIsListedInNextHearing() throws Exception {
        final BulkGroup group = createBulkGroup(2);
        final UUID extractedCaseId = extractCase(group);

        sendHearingConfirmed(group.hearingId, group.onlyCase(extractedCaseId));

        verifyHearingNoticeProducedForCase(extractedCaseId.toString(), NEW_HEARING_NOTIFICATION);
    }

    // AC2: re-scheduling a bulk civil hearing produces no amended hearing notice
    @Test
    public void shouldNotProduceAmendedHearingNoticeWhenBulkCivilHearingIsUpdated() throws Exception {
        final BulkGroup group = createBulkGroup(2);
        sendHearingConfirmed(group.hearingId, group.casesWithGroupFlags(emptyList()));
        pollForHearing(group.hearingId, withJsonPath("$.hearingListingStatus", is("HEARING_INITIALISED")));

        sendHearingUpdated(group.hearingId, group.casesWithGroupFlags(emptyList()));

        group.caseIds().forEach(this::verifyNoHearingNoticeProducedForCase);
    }

    // AC4 (notice part): listing a bulk civil case in an ad hoc hearing from Case at a Glance produces no hearing notice
    @Test
    public void shouldNotProduceHearingNoticeWhenBulkCivilCaseIsListedInAdHocHearing() throws Exception {
        final BulkGroup group = createBulkGroup(2);
        final UUID defendantId = group.cases.get(group.masterCaseId).getK();

        listNewHearing(group.masterCaseId.toString(), defendantId.toString());
        verifyPostListCourtHearing(group.masterCaseId.toString(), defendantId.toString(), AD_HOC_COURT_SCHEDULE_ID);

        verifyNoHearingNoticeProducedForCase(group.masterCaseId.toString());
    }

    private UUID extractCase(final BulkGroup group) {
        final UUID extractedCaseId = group.caseToExtract();
        extractCase(group, extractedCaseId);
        return extractedCaseId;
    }

    private void extractCase(final BulkGroup group, final UUID extractedCaseId) {
        removeCaseFromGroupCases(extractedCaseId, fromString(groupId));
        pollProsecutionCasesProgressionFor(extractedCaseId.toString(), withJsonPath("$.prosecutionCase.isGroupMember", is(false)));
    }

    private BulkGroup createBulkGroup(final int caseCount) throws Exception {
        final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = new LinkedHashMap<>();
        for (int i = 0; i < caseCount; i++) {
            caseDefendantOffence.put(randomUUID(), new Pair<>(randomUUID(), randomUUID()));
        }
        final UUID masterCaseId = caseDefendantOffence.keySet().iterator().next();
        // the defendants are not represented, so a produced defendant copy is addressed to the defendant
        caseDefendantOffence.values().forEach(defendantOffence ->
                stubForAssociatedOrganisation("stub-data/defence.get-no-associated-organisation.json", defendantOffence.getK().toString()));

        // the group fixture's offences are ex-parte, and a bulk case is not subject to the ex-parte rule. The case the
        // tests extract becomes a single civil case whose own ex-parte flag counts, so it is given non ex-parte offences
        final UUID caseToExtract = caseDefendantOffence.keySet().stream().skip(1).findFirst().orElse(masterCaseId);
        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, listedStartDateTime, earliestStartDateTime, groupId, courtCentreId, courtCentreName, Set.of(caseToExtract));
        caseDefendantOffence.keySet().forEach(caseId ->
                pollProsecutionCasesProgressionFor(caseId.toString(), withJsonPath("$.prosecutionCase.isGroupMember", is(true))));

        final String listCourtHearing = verifyPostListCourtHearingForGroupCase(masterCaseId.toString());
        final String hearingId = stringToJsonObjectConverter.convert(listCourtHearing).getJsonArray("hearings").getJsonObject(0).getString("id");
        return new BulkGroup(caseDefendantOffence, masterCaseId, hearingId);
    }

    private void sendHearingConfirmed(final String hearingId, final JsonArrayBuilder prosecutionCases) {
        final JsonObject payload = createObjectBuilder()
                .add("confirmedHearing", hearing(hearingId, prosecutionCases))
                .add("sendNotificationToParties", true)
                .build();
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED,
                envelopeFrom(buildMetadata(PUBLIC_LISTING_HEARING_CONFIRMED, userId), payload));
    }

    private void sendHearingUpdated(final String hearingId, final JsonArrayBuilder prosecutionCases) {
        sendHearingUpdated(hearingId, prosecutionCases, true);
    }

    private void sendHearingUpdated(final String hearingId, final JsonArrayBuilder prosecutionCases, final boolean isGroupProceedings) {
        final JsonObject payload = createObjectBuilder()
                .add("updatedHearing", hearing(hearingId, prosecutionCases, isGroupProceedings))
                .add("sendNotificationToParties", true)
                .add("isNotificationAllocationFieldUpdated", true)
                .build();
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_UPDATED,
                envelopeFrom(buildMetadata(PUBLIC_LISTING_HEARING_UPDATED, userId), payload));
    }

    // hearing notices are produced for future hearings, so the sitting days are in the future
    private JsonObject hearing(final String hearingId, final JsonArrayBuilder prosecutionCases) {
        return hearing(hearingId, prosecutionCases, true);
    }

    private JsonObject hearing(final String hearingId, final JsonArrayBuilder prosecutionCases, final boolean isGroupProceedings) {
        return createObjectBuilder()
                .add("id", hearingId)
                .add("type", createObjectBuilder()
                        .add("id", "cf73207f-3ced-488a-82a0-3fba79c2ce04")
                        .add("description", "Sentence"))
                .add("jurisdictionType", "MAGISTRATES")
                .add("hearingLanguage", "ENGLISH")
                .add("isGroupProceedings", isGroupProceedings)
                .add("courtCentre", createObjectBuilder()
                        .add("id", courtCentreId)
                        .add("name", courtCentreName)
                        .add("roomId", "9e4932f7-97b2-3010-b942-ddd2624e4dd8"))
                .add("prosecutionCases", prosecutionCases)
                .add("hearingDays", createArrayBuilder()
                        .add(createObjectBuilder().add("sittingDay", futureSittingDay(7)).add("listedDurationMinutes", 0))
                        .add(createObjectBuilder().add("sittingDay", futureSittingDay(8)).add("listedDurationMinutes", 0)))
                .build();
    }

    private void verifyHearingNoticeProducedForCase(final String caseId, final String templateName) {
        getCourtDocumentsPerCase(userId, caseId, new Matcher[]{
                withJsonPath("$.documentIndices[*].document.name", hasItem(allOf(containsString(templateName), containsString("Defendant copy")))),
                withJsonPath("$.documentIndices[*].document.name", hasItem(allOf(containsString(templateName), containsString("Prosecutor copy"))))
        });
    }

    // the notice is produced, if at all, while the hearing event is processed: give it time before asserting absence
    private void verifyNoHearingNoticeProducedForCase(final String caseId) {
        await().pollDelay(10, SECONDS).atMost(15, SECONDS).until(() -> true);
        final String courtDocuments = getCourtDocumentsPerCase(userId, caseId, new Matcher[]{withJsonPath("$", notNullValue())});
        assertThat(documentNames(courtDocuments), not(hasItem(containsString(HEARING_NOTIFICATION))));
    }

    private static List<String> documentNames(final String courtDocuments) {
        try {
            return JsonPath.read(courtDocuments, "$.documentIndices[*].document.name");
        } catch (final PathNotFoundException e) {
            return emptyList();
        }
    }

    private static String futureSittingDay(final int daysFromNow) {
        return ZonedDateTime.now(ZoneOffset.UTC).plusDays(daysFromNow).format(UTC_DATE_TIME_FORMATTER);
    }

    private record BulkGroup(Map<UUID, Pair<UUID, UUID>> cases, UUID masterCaseId, String hearingId) {

        private List<String> caseIds() {
                return cases.keySet().stream().map(UUID::toString).toList();
            }

            // the second case of the group: the one createBulkGroup gave non ex-parte offences
            private UUID caseToExtract() {
                return cases.keySet().stream().skip(1).findFirst().orElseThrow();
            }

            // as listing sends them: civil cases with their group flags; extracted cases are no longer group members
            private JsonArrayBuilder casesWithGroupFlags(final List<UUID> extractedCaseIds) {
                final JsonArrayBuilder prosecutionCases = createArrayBuilder();
                cases.forEach((caseId, defendantOffence) -> {
                    final boolean extracted = extractedCaseIds.contains(caseId);
                    prosecutionCases.add(prosecutionCase(caseId, defendantOffence)
                            .add("isCivil", true)
                            .add("isGroupMaster", !extracted && caseId.equals(masterCaseId))
                            .add("isGroupMember", !extracted));
                });
                return prosecutionCases;
            }

            // an extracted case on a hearing of its own, as listing sends it: civil, no longer a group member
            private JsonArrayBuilder onlyCase(final UUID extractedCaseId) {
                return createArrayBuilder().add(prosecutionCase(extractedCaseId, cases.get(extractedCaseId))
                        .add("isCivil", true)
                        .add("isGroupMaster", false)
                        .add("isGroupMember", false));
            }

            private JsonArrayBuilder casesWithoutGroupFlags() {
                final JsonArrayBuilder prosecutionCases = createArrayBuilder();
                cases.forEach((caseId, defendantOffence) -> prosecutionCases.add(prosecutionCase(caseId, defendantOffence)));
                return prosecutionCases;
            }

            private static JsonObjectBuilder prosecutionCase(final UUID caseId, final Pair<UUID, UUID> defendantOffence) {
                return createObjectBuilder()
                        .add("id", caseId.toString())
                        .add("defendants", createArrayBuilder().add(createObjectBuilder()
                                .add("id", defendantOffence.getK().toString())
                                .add("offences", createArrayBuilder().add(createObjectBuilder()
                                        .add("id", defendantOffence.getV().toString())))));
            }
        }
}
