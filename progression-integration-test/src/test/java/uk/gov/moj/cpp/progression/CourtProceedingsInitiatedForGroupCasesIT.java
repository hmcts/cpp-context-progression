package uk.gov.moj.cpp.progression;

import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClient;
import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClient;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.util.Pair;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import com.jayway.jsonpath.JsonPath;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.lang.String.format;
import static java.util.Collections.emptyList;
import static java.util.Objects.nonNull;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static javax.json.Json.createObjectBuilder;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.notNullValue;
import org.hamcrest.Matcher;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static org.junit.Assert.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClientProvider.newPublicJmsMessageConsumerClientProvider;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageProducerClientProvider.newPublicJmsMessageProducerClientProvider;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.moj.cpp.progression.helper.CaseHearingsQueryHelper.pollForCaseHearings;
import static uk.gov.moj.cpp.progression.helper.CaseHearingsQueryHelper.pollForHearing;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.civilCaseInitiateCourtProceedings;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.initiateCourtProceedingsForGroupCases;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollGroupCases;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollGroupMemberCases;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollHearingWithStatusResulted;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesProgressionForCAAG;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.pollProsecutionCasesWithCourtOrdersFor;
import static uk.gov.moj.cpp.progression.helper.PreAndPostConditionHelper.removeCaseFromGroupCases;
import static uk.gov.moj.cpp.progression.helper.QueueUtil.buildMetadata;
import static uk.gov.moj.cpp.progression.helper.QueueUtil.retrieveMessageBody;
import static uk.gov.moj.cpp.progression.stub.DefenceStub.stubForAssociatedCaseDefendantsOrganisation;
import static uk.gov.moj.cpp.progression.stub.HearingStub.getPostInitiateCourtHearingRequest;
import static uk.gov.moj.cpp.progression.stub.HearingStub.verifyPostInitiateCourtHearing;
import static uk.gov.moj.cpp.progression.stub.ListingStub.verifyPostListCourtHearingForGroupCase;
import static uk.gov.moj.cpp.progression.stub.UsersAndGroupsStub.stubUserWithPermission;
import static uk.gov.moj.cpp.progression.util.FileUtil.getPayload;
import static uk.gov.moj.cpp.progression.util.ReferProsecutionCaseToCrownCourtHelper.getProsecutionCaseMatchers;

import static uk.gov.moj.cpp.progression.util.ReferProsecutionCaseToCrownCourtHelper.getCivilProsecutionCaseMatchers;

@SuppressWarnings("squid:S1607")
public class CourtProceedingsInitiatedForGroupCasesIT extends AbstractIT {
    private static final String PUBLIC_LISTING_HEARING_CONFIRMED = "public.listing.hearing-confirmed";
    private static final String PUBLIC_LISTING_HEARING_UPDATED = "public.listing.hearing-updated";
    private static final String PUBLIC_HEARING_RESULTED = "public.hearing.resulted";
    private static final String PUBLIC_HEARING_RESULTED_V2 = "public.events.hearing.hearing-resulted";
    private final JmsMessageProducerClient messageProducerClientPublic = newPublicJmsMessageProducerClientProvider().getMessageProducerClient();

    private JmsMessageConsumerClient publicCourtProceedingsInitiatedEventConsumer;
    private JmsMessageConsumerClient publicCaseRemovedEventConsumer;
    private JmsMessageConsumerClient publicCivilCaseExistsEventConsumer;
    private JmsMessageConsumerClient publicLastCaseRemoveErrorEventConsumer;

    private String caseId;
    private String materialIdActive;
    private String materialIdDeleted;
    private String defendantId;
    private String referralReasonId;
    private String listedStartDateTime;
    private String earliestStartDateTime;
    private String defendantDOB;
    private String feesId;
    private String groupId;
    private String courtCentreId;
    private String userId;
    private String courtCentreName;
    private String reportingRestrictionId;

    private StringToJsonObjectConverter stringToJsonObjectConverter = new StringToJsonObjectConverter();

    @BeforeEach
    public void setUp() {
        // remove-case-from-group-cases is allowed only with the bulk case management grant access permission
        stubUserWithPermission(USER_ID_VALUE_AS_ADMIN.toString(), getPayload("stub-data/usersgroups.remove-case-from-group-cases-permission.json"));
        caseId = randomUUID().toString();
        materialIdActive = randomUUID().toString();
        materialIdDeleted = randomUUID().toString();
        defendantId = randomUUID().toString();
        referralReasonId = randomUUID().toString();
        listedStartDateTime = ZonedDateTimes.fromString("2019-06-30T18:32:04.238Z").toString();
        earliestStartDateTime = ZonedDateTimes.fromString("2019-05-30T18:32:04.238Z").toString();
        defendantDOB = LocalDate.now().minusYears(15).toString();
        feesId = randomUUID().toString();
        groupId = randomUUID().toString();
        courtCentreId = randomUUID().toString();
        userId = randomUUID().toString();
        publicCourtProceedingsInitiatedEventConsumer = newPublicJmsMessageConsumerClientProvider().withEventNames("public.progression.prosecution-case-created").getMessageConsumerClient();
        publicCaseRemovedEventConsumer = newPublicJmsMessageConsumerClientProvider().withEventNames("public.progression.case-removed-from-group-cases").getMessageConsumerClient();
        publicCivilCaseExistsEventConsumer = newPublicJmsMessageConsumerClientProvider().withEventNames("public.progression.events.civil-case-exists").getMessageConsumerClient();
        publicLastCaseRemoveErrorEventConsumer = newPublicJmsMessageConsumerClientProvider().withEventNames("public.progression.remove-last-case-in-group-cases-rejected").getMessageConsumerClient();
        courtCentreName = "Croydon Magistrate's Court";
        reportingRestrictionId = randomUUID().toString();
    }


    @Test
    public void shouldInitiateCourtProceedingsForCivilCase() throws IOException {
        //given
        civilCaseInitiateCourtProceedings(caseId, defendantId, materialIdActive, materialIdDeleted, referralReasonId, listedStartDateTime, earliestStartDateTime, defendantDOB, feesId);
        //when
        verifyInMessagingQueueForNumberOfTimes(1, publicCourtProceedingsInitiatedEventConsumer);

        final Matcher[] prosecutionCaseMatchers = getCivilProsecutionCaseMatchers(caseId, defendantId, emptyList());

        pollProsecutionCasesProgressionFor(caseId, prosecutionCaseMatchers);
    }

    @Test
    public void shouldInitiateCourtProceedingsForGroupCases() throws IOException, JSONException {
        final int caseCount = 4;

        final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));
        List<String> groupCaseIds = caseDefendantOffence.keySet().stream().map(UUID::toString).collect(Collectors.toList());
        //When
        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, listedStartDateTime, earliestStartDateTime, groupId, courtCentreId, courtCentreName);

        //Then
        verifyInMessagingQueueForNumberOfTimes(0, publicCourtProceedingsInitiatedEventConsumer);

        final UUID groupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());
        verifyNumberOfGroupCases(caseDefendantOffence.keySet(), emptyList());
        final String hearingId = verifyPostListCourtHearing(groupMasterId, caseCount);
        final UUID masterCaseDefendantId = caseDefendantOffence.get(groupMasterId).getK();
        final UUID masterCaseOffenceId = caseDefendantOffence.get(groupMasterId).getV();

        groupCaseIds.forEach(caseId -> verifyCaseHearings(caseId, hearingId));
        verifyHearing(hearingId, groupCaseIds, "SENT_FOR_LISTING");

        sendPublicListingHearingConfirmedEventForGroupCases(groupMasterId, hearingId, masterCaseDefendantId, masterCaseOffenceId);
        verifyPostInitiateCourtHearing(hearingId);
        verifyHearing(hearingId, groupCaseIds, "HEARING_INITIALISED");

        sendPublicHearingResultedEventForGroupCases(masterCaseId, hearingId, masterCaseDefendantId);
        final List<String> hearingCaseIdsBeforeRemoval = JsonPath.read(pollHearingWithStatusResulted(hearingId), "$.hearing.prosecutionCases[*].id");

        final UUID caseRemoved = removeNonMasterCaseAndVerifyMasterIsNotChanged(caseDefendantOffence, groupMasterId);
        removeMasterCaseAndVerifyMasterIsChanged(caseDefendantOffence, groupMasterId, caseRemoved);
        verifyRemovedCasesKeepHearing(Arrays.asList(caseRemoved, groupMasterId), hearingId, hearingCaseIdsBeforeRemoval);

        // group-cases includes the lead case: 4 cases - 2 removed = 2
        final Matcher[] groupCasesMatchers = new Matcher[]{
                withJsonPath("$.groupId", is(groupId)),
                withJsonPath("$.cases.length()", is(caseCount - 2)),
                withJsonPath("$.leadCase", notNullValue())
        };

        pollGroupCases(groupId, groupCasesMatchers);

        // group-member-cases excludes the master: 4 cases - 2 removed - 1 new master = 1
        // group-member-cases excludes the master: 4 cases - 2 removed - 1 new master = 1
        final Matcher[] groupIdMatcher = new Matcher[]{
                withJsonPath("$.prosecutionCases.length()", is(caseCount - 3)),
                withJsonPath("$.prosecutionCases[0].groupId", is(groupId))
        };

        pollGroupMemberCases(groupId, groupIdMatcher);
    }

    @Test
    public void shouldShowMasterResultsOnMemberCasesWhenGroupHearingResulted() throws IOException, JSONException {
        final int caseCount = 3;

        final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));
        final List<String> groupCaseIds = caseDefendantOffence.keySet().stream().map(UUID::toString).collect(Collectors.toList());

        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, listedStartDateTime, earliestStartDateTime, groupId, courtCentreId, courtCentreName);

        final UUID groupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());
        final String hearingId = verifyPostListCourtHearing(groupMasterId, caseCount);
        final UUID masterCaseDefendantId = caseDefendantOffence.get(groupMasterId).getK();
        final UUID masterCaseOffenceId = caseDefendantOffence.get(groupMasterId).getV();

        sendPublicListingHearingConfirmedEventForGroupCases(groupMasterId, hearingId, masterCaseDefendantId, masterCaseOffenceId);

        final JSONObject initiatedHearing = getPostInitiateCourtHearingRequest(hearingId).getJSONObject("hearing");
        // the confirmed hearing carries no numberOfGroupCases, so progression's stored value is used
        assertThat(initiatedHearing.getInt("numberOfGroupCases"), is(caseCount));
        final JSONArray initiatedProsecutionCases = initiatedHearing.getJSONArray("prosecutionCases");
        assertThat(initiatedProsecutionCases.length(), is(1));
        assertThat(initiatedProsecutionCases.getJSONObject(0).getString("id"), is(groupMasterId.toString()));
        pollForHearing(hearingId, withJsonPath("$.hearingListingStatus", is("HEARING_INITIALISED")));

        sendPublicHearingResultedV2EventForGroupCases(groupMasterId, hearingId, masterCaseDefendantId, masterCaseOffenceId);

        pollForHearing(hearingId,
                withJsonPath("$.hearingListingStatus", is("HEARING_RESULTED")),
                withJsonPath("$.hearing.prosecutionCases.length()", is(caseCount)),
                withJsonPath("$.hearing.prosecutionCases[*].id", containsInAnyOrder(groupCaseIds.toArray())));

        caseDefendantOffence.keySet().stream()
                .filter(caseId -> !caseId.equals(groupMasterId))
                .forEach(memberCaseId -> {
                    stubForAssociatedCaseDefendantsOrganisation("stub-data/defence.get-associated-case-defendants-organisation.json", memberCaseId.toString());
                    pollProsecutionCasesProgressionForCAAG(memberCaseId.toString(),
                            withJsonPath("$.defendants[0].caagDefendantOffences[0].caagResults[0].label", is("a")));
                });
    }

    @Test
    public void shouldInitiateHearingWithConfirmedNumberOfGroupCasesWhenCaseRemovedBeforeAllocation() throws IOException, JSONException {
        final int caseCount = 3;

        final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));

        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, listedStartDateTime, earliestStartDateTime, groupId, courtCentreId, courtCentreName);

        final UUID groupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());
        final String hearingId = verifyPostListCourtHearing(groupMasterId, caseCount);

        removeNonMasterCaseAndVerifyMasterIsNotChanged(caseDefendantOffence, groupMasterId);

        // listing confirms the hearing with the current group size; it must win over progression's stored value (3)
        final int confirmedNumberOfGroupCases = caseCount - 1;
        sendPublicListingHearingConfirmedEventForGroupCases(groupMasterId, hearingId, caseDefendantOffence.get(groupMasterId).getK(),
                caseDefendantOffence.get(groupMasterId).getV(), confirmedNumberOfGroupCases);

        final JSONObject initiatedHearing = getPostInitiateCourtHearingRequest(hearingId).getJSONObject("hearing");
        assertThat(initiatedHearing.getInt("numberOfGroupCases"), is(confirmedNumberOfGroupCases));
    }

    @Test
    public void shouldStoreUpdatedNumberOfGroupCasesWhenGroupHearingUpdatedAfterCaseRemoved() throws IOException, JSONException {
        final int caseCount = 3;

        final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));

        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, listedStartDateTime, earliestStartDateTime, groupId, courtCentreId, courtCentreName);

        final UUID groupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());
        final String hearingId = verifyPostListCourtHearing(groupMasterId, caseCount);
        final UUID masterCaseDefendantId = caseDefendantOffence.get(groupMasterId).getK();
        final UUID masterCaseOffenceId = caseDefendantOffence.get(groupMasterId).getV();

        sendPublicListingHearingConfirmedEventForGroupCases(groupMasterId, hearingId, masterCaseDefendantId, masterCaseOffenceId);
        pollForHearing(hearingId,
                withJsonPath("$.hearingListingStatus", is("HEARING_INITIALISED")),
                withJsonPath("$.hearing.numberOfGroupCases", is(caseCount)));

        removeNonMasterCaseAndVerifyMasterIsNotChanged(caseDefendantOffence, groupMasterId);

        // listing updates the allocated hearing with the current group size; progression's stored hearing must follow it
        final int updatedNumberOfGroupCases = caseCount - 1;
        sendPublicListingHearingUpdatedEventForGroupCases(groupMasterId, hearingId, masterCaseDefendantId, masterCaseOffenceId, updatedNumberOfGroupCases);

        pollForHearing(hearingId, withJsonPath("$.hearing.numberOfGroupCases", is(updatedNumberOfGroupCases)));
    }

    @Test
    public void shouldTriggerGroupCaseExists() throws IOException, JSONException {
        final int caseCount = 3;

        Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));
        //When
        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, this.listedStartDateTime, this.earliestStartDateTime, this.groupId, this.courtCentreId, this.courtCentreName);

        //Then
        verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());

        final String newGroupId = randomUUID().toString();
        Map<UUID, Pair<UUID, UUID>> dupCaseDefendantOffence = new HashMap<>();
        dupCaseDefendantOffence.put(masterCaseId, caseDefendantOffence.get(masterCaseId));
        initiateCourtProceedingsForGroupCases(masterCaseId, dupCaseDefendantOffence, this.listedStartDateTime, this.earliestStartDateTime, newGroupId, this.courtCentreId, this.courtCentreName);
        verifyInMessagingQueueForNumberOfTimes(1, publicCivilCaseExistsEventConsumer);
    }

    @Test
    public void shouldTriggerErrorForLastCaseFromGroupCaseRemove() throws IOException, JSONException {
        final int caseCount = 2;

        Map<UUID, Pair<UUID, UUID>> caseDefendantOffence = Stream.generate(UUID::randomUUID).limit(caseCount)
                .collect(Collectors.toMap(caseId -> caseId, caseId -> new Pair<>(randomUUID(), randomUUID())));
        final UUID masterCaseId = caseDefendantOffence.keySet().stream().findFirst().orElseThrow(() -> new RuntimeException("No case found!"));

        //When
        initiateCourtProceedingsForGroupCases(masterCaseId, caseDefendantOffence, this.listedStartDateTime, this.earliestStartDateTime, this.groupId, this.courtCentreId, this.courtCentreName);

        //Then
        verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), emptyList());

        removeNonMasterCaseAndVerifyMasterIsNotChanged(caseDefendantOffence, masterCaseId);
        removeCaseFromGroupCases(masterCaseId, fromString(groupId));
        final Optional<JsonObject> message = retrieveMessageBody(publicLastCaseRemoveErrorEventConsumer);

        assertTrue(message.isPresent());
        final JsonObject removeErrorEvent = message.get();
        assertThat(removeErrorEvent.getString("groupId"), is(groupId));
        assertThat(removeErrorEvent.getString("caseId"), is(masterCaseId.toString()));
    }

    private void sendPublicListingHearingConfirmedEventForGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId, final UUID offenceId) {
        final JsonEnvelope publicEventEnvelope = envelopeFrom(buildMetadata(PUBLIC_LISTING_HEARING_CONFIRMED, userId), getHearingJsonObject("public.listing.hearing-confirmed-for-group-cases.json",
                masterCaseId.toString(), hearingId, defendantId.toString(), offenceId.toString(), courtCentreId, courtCentreName));
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, publicEventEnvelope);
    }

    private void sendPublicListingHearingConfirmedEventForGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId, final UUID offenceId,
                                                                    final int numberOfGroupCases) {
        final JsonObject confirmedEvent = createObjectBuilder()
                .add("confirmedHearing", groupHearingWithNumberOfGroupCases(masterCaseId, hearingId, defendantId, offenceId, numberOfGroupCases))
                .build();
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_CONFIRMED, envelopeFrom(buildMetadata(PUBLIC_LISTING_HEARING_CONFIRMED, userId), confirmedEvent));
    }

    private void sendPublicListingHearingUpdatedEventForGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId, final UUID offenceId,
                                                                  final int numberOfGroupCases) {
        final JsonObject updatedEvent = createObjectBuilder()
                .add("updatedHearing", groupHearingWithNumberOfGroupCases(masterCaseId, hearingId, defendantId, offenceId, numberOfGroupCases))
                .build();
        messageProducerClientPublic.sendMessage(PUBLIC_LISTING_HEARING_UPDATED, envelopeFrom(buildMetadata(PUBLIC_LISTING_HEARING_UPDATED, userId), updatedEvent));
    }

    private JsonObject groupHearingWithNumberOfGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId, final UUID offenceId,
                                                          final int numberOfGroupCases) {
        final JsonObject confirmedHearing = getHearingJsonObject("public.listing.hearing-confirmed-for-group-cases.json",
                masterCaseId.toString(), hearingId, defendantId.toString(), offenceId.toString(), courtCentreId, courtCentreName)
                .getJsonObject("confirmedHearing");
        final JsonObjectBuilder hearingBuilder = createObjectBuilder();
        confirmedHearing.forEach(hearingBuilder::add);
        return hearingBuilder.add("numberOfGroupCases", numberOfGroupCases).build();
    }

    private void sendPublicHearingResultedEventForGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId) {
        final JsonEnvelope publicEventEnvelope = envelopeFrom(buildMetadata(PUBLIC_HEARING_RESULTED, userId), getHearingResultedJsonObject("public.hearing.resulted-masterCase.json", masterCaseId.toString(),
                hearingId, defendantId.toString(), courtCentreId, courtCentreName, reportingRestrictionId, groupId));
        messageProducerClientPublic.sendMessage(PUBLIC_HEARING_RESULTED, publicEventEnvelope);
    }

    private void sendPublicHearingResultedV2EventForGroupCases(final UUID masterCaseId, final String hearingId, final UUID defendantId, final UUID offenceId) {
        final String payload = getPayload("public.events.hearing.hearing-resulted-group-master-case.json")
                .replaceAll("CASE_ID", masterCaseId.toString())
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("DEFENDANT_ID", defendantId.toString())
                .replaceAll("OFFENCE_ID", offenceId.toString())
                .replaceAll("COURT_CENTRE_ID", courtCentreId)
                .replaceAll("COURT_CENTRE_NAME", courtCentreName)
                .replaceAll("GROUP_ID", groupId)
                .replaceAll("REPORTING_RESTRICTION_ID", reportingRestrictionId);
        final JsonEnvelope publicEventEnvelope = envelopeFrom(buildMetadata(PUBLIC_HEARING_RESULTED_V2, userId), stringToJsonObjectConverter.convert(payload));
        messageProducerClientPublic.sendMessage(PUBLIC_HEARING_RESULTED_V2, publicEventEnvelope);
    }

    private JsonObject getHearingJsonObject(final String path, final String caseId, final String hearingId,
                                            final String defendantId, final String offenceId, final String courtCentreId, final String courtCentreName) {
        final String strPayload = getPayload(path)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replaceAll("OFFENCE_ID", offenceId)
                .replaceAll("COURT_CENTRE_NAME", courtCentreName)
                .replaceAll("COURT_CENTRE_ID", courtCentreId);
        return stringToJsonObjectConverter.convert(strPayload);
    }

    private JsonObject getHearingResultedJsonObject(final String path, final String caseId, final String hearingId,
                                                    final String defendantId, final String courtCentreId, final String courtCentreName,
                                                    final String reportingRestrictionId, final String groupId) {
        final String payload = getPayload(path)
                .replaceAll("CASE_ID", caseId)
                .replaceAll("HEARING_ID", hearingId)
                .replaceAll("DEFENDANT_ID", defendantId)
                .replaceAll("COURT_CENTRE_ID", courtCentreId)
                .replaceAll("COURT_CENTRE_NAME", courtCentreName)
                .replaceAll("GROUP_ID", groupId)
                .replaceAll("REPORTING_RESTRICTION_ID", reportingRestrictionId);

        return stringToJsonObjectConverter.convert(payload);
    }

    private String verifyPostListCourtHearing(final UUID caseId, final int numberOfGroupCases) {
        final String payload = verifyPostListCourtHearingForGroupCase(caseId.toString());
        final JsonObject listCourtHearingPayload = stringToJsonObjectConverter.convert(payload);
        assertThat(listCourtHearingPayload.getJsonArray("hearings").size(), is(1));
        final JsonObject hearing = listCourtHearingPayload.getJsonArray("hearings").getJsonObject(0);
        assertThat(hearing.getInt("numberOfGroupCases"), is(numberOfGroupCases));
        assertThat(hearing.getJsonArray("defendantListingNeeds").size(), is(1));
        assertThat(hearing.getJsonArray("prosecutionCases").size(), is(1));
        assertThat(hearing.containsKey("id"), is(true));
        return hearing.getString("id");
    }

    private UUID removeNonMasterCaseAndVerifyMasterIsNotChanged(final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence, final UUID groupMasterId) throws IOException {
        final UUID caseIdToBeRemoved = caseDefendantOffence.keySet().stream()
                .filter(caseId -> !caseId.equals(groupMasterId))
                .findFirst()
                .orElse(null);

        removeCaseFromGroupCases(caseIdToBeRemoved, fromString(groupId));
        verifyPublicEventCaseRemovedFromGroupCases(caseIdToBeRemoved.toString(), groupId, groupMasterId.toString(), false, caseDefendantOffence.size() - 1);
        final UUID newGroupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), List.of(caseIdToBeRemoved));
        assertThat(newGroupMasterId, is(groupMasterId));
        verifyNumberOfGroupCases(caseDefendantOffence.keySet(), List.of(caseIdToBeRemoved));
        return caseIdToBeRemoved;
    }

    private void removeMasterCaseAndVerifyMasterIsChanged(final Map<UUID, Pair<UUID, UUID>> caseDefendantOffence, final UUID groupMasterId, final UUID caseRemoved) throws IOException {
        removeCaseFromGroupCases(groupMasterId, fromString(groupId));
        verifyPublicEventCaseRemovedFromGroupCases(groupMasterId.toString(), groupId, groupMasterId.toString(), true, caseDefendantOffence.size() - 2);
        final UUID newGroupMasterId = verifyCasesAndGetGroupMasterId(caseDefendantOffence.keySet(), Arrays.asList(groupMasterId, caseRemoved));
        assertThat(newGroupMasterId, is(not(groupMasterId)));
        verifyNumberOfGroupCases(caseDefendantOffence.keySet(), Arrays.asList(groupMasterId, caseRemoved));
    }

    private void verifyNumberOfGroupCases(final Set<UUID> caseIds, final List<UUID> removedCaseIds) {
        final int activeGroupCases = caseIds.size() - removedCaseIds.size();

        for (final UUID caseId : caseIds) {
            stubForAssociatedCaseDefendantsOrganisation("stub-data/defence.get-associated-case-defendants-organisation.json", caseId.toString());
            if (removedCaseIds.contains(caseId)) {
                pollProsecutionCasesProgressionForCAAG(caseId.toString(),
                        withJsonPath("$.caseDetails.isGroupMember", is(false)),
                        withoutJsonPath("$.caseDetails.numberOfGroupCases"));
                pollProsecutionCasesProgressionFor(caseId.toString(),
                        withJsonPath("$.prosecutionCase.isGroupMember", is(false)),
                        withoutJsonPath("$.numberOfGroupCases"));
                pollProsecutionCasesWithCourtOrdersFor(caseId.toString(),
                        withJsonPath("$.prosecutionCase.isGroupMember", is(false)),
                        withoutJsonPath("$.numberOfGroupCases"));
            } else {
                pollProsecutionCasesProgressionForCAAG(caseId.toString(),
                        withJsonPath("$.caseDetails.numberOfGroupCases", is(activeGroupCases)));
                pollProsecutionCasesProgressionFor(caseId.toString(),
                        withJsonPath("$.numberOfGroupCases", is(activeGroupCases)));
                pollProsecutionCasesWithCourtOrdersFor(caseId.toString(),
                        withJsonPath("$.numberOfGroupCases", is(activeGroupCases)));
            }
        }
    }

    private void verifyRemovedCasesKeepHearing(final List<UUID> removedCaseIds, final String hearingId, final List<String> hearingCaseIdsBeforeRemoval) {
        for (final UUID removedCaseId : removedCaseIds) {
            verifyCaseHearings(removedCaseId.toString(), hearingId);
            pollProsecutionCasesProgressionFor(removedCaseId.toString(),
                    withJsonPath("$.prosecutionCase.isGroupMember", is(false)),
                    withJsonPath("$.hearingsAtAGlance.hearings[*].id", hasItem(hearingId)));
        }
        pollForHearing(hearingId,
                withJsonPath("$.hearingListingStatus", is("HEARING_RESULTED")),
                withJsonPath("$.hearing.prosecutionCases[*].id", containsInAnyOrder(hearingCaseIdsBeforeRemoval.toArray())));
    }

    private void verifyInMessagingQueueForNumberOfTimes(final int times, final JmsMessageConsumerClient messageConsumer) {
        IntStream.range(0, times).forEach(i -> {
                    final Optional<JsonObject> message = retrieveMessageBody(messageConsumer);
                    assertTrue(message.isPresent());
                }
        );
    }

    private void verifyPublicEventCaseRemovedFromGroupCases(final String removedCaseId, final String groupId, final String masterCaseId, final boolean groupMasterChanged,
                                                            final int expectedNumberOfGroupCases) {
        final Optional<JsonObject> message = retrieveMessageBody(publicCaseRemovedEventConsumer);
        assertTrue(message.isPresent());

        final JsonObject removedEvent = message.get();
        assertThat(removedEvent.getString("groupId"), is(groupId));
        assertThat(removedEvent.getString("masterCaseId"), is(masterCaseId));
        // remaining group size after the removal, including the group master
        assertThat(removedEvent.getInt("numberOfGroupCases"), is(expectedNumberOfGroupCases));

        assertThat(removedEvent.getJsonObject("removedCase").getString("id"), is(removedCaseId));
        assertThat(removedEvent.getJsonObject("removedCase").getString("groupId"), is(groupId));
        assertThat(removedEvent.getJsonObject("removedCase").getBoolean("isCivil"), is(true));
        assertThat(removedEvent.getJsonObject("removedCase").getBoolean("isGroupMember"), is(false));
        assertThat(removedEvent.getJsonObject("removedCase").getBoolean("isGroupMaster"), is(false));

        if (groupMasterChanged) {
            assertThat(removedEvent.getJsonObject("newGroupMaster").getString("groupId"), is(groupId));
            assertThat(removedEvent.getJsonObject("newGroupMaster").getBoolean("isCivil"), is(true));
            assertThat(removedEvent.getJsonObject("newGroupMaster").getBoolean("isGroupMember"), is(true));
            assertThat(removedEvent.getJsonObject("newGroupMaster").getBoolean("isGroupMaster"), is(true));
        }
    }

    private UUID verifyCasesAndGetGroupMasterId(final Set<UUID> caseIds, final List<UUID> removedCaseIds) {
        UUID groupMasterId = null;

        for (final UUID caseId : caseIds) {
            final String payload = pollProsecutionCasesProgressionFor(caseId.toString(), withJsonPath("$.prosecutionCase.id", is(caseId.toString())));
            final JsonObject prosecutionCase = stringToJsonObjectConverter.convert(payload).getJsonObject("prosecutionCase");
            if (removedCaseIds.contains(caseId)) {
                assertThat(prosecutionCase.getBoolean("isGroupMember"), is(false));
                assertThat(prosecutionCase.getBoolean("isGroupMaster"), is(false));
            } else {
                assertThat(prosecutionCase.getBoolean("isGroupMember"), is(true));
                assertThat(prosecutionCase.containsKey("isGroupMaster"), is(true));

                if (prosecutionCase.getBoolean("isGroupMaster")) {
                    if (nonNull(groupMasterId)) {
                        assertThat(format("Only one case can be a group master. {}, {}", groupMasterId, caseId), false);
                    }

                    groupMasterId = caseId;

                }
            }
        }
        assertThat(groupMasterId, is(notNullValue()));
        return groupMasterId;
    }

    private void verifyCaseHearings(final String caseId, final String hearingId) {
        pollForCaseHearings(caseId,
                withJsonPath("$.hearings.length()", is(1)),
                withJsonPath("$.hearings[0].hearingId", is(hearingId))
        );
    }

    private void verifyHearing(final String hearingId, final List<String> groupCaseIds, final String hearingListingStatus) {
        Matcher[] hearingMatchers = {
                withJsonPath("$", notNullValue()),
                withJsonPath("$.hearing.id", is(hearingId)),
                withJsonPath("$.hearing.prosecutionCases.[*].id", hasItems(groupCaseIds.get(0), groupCaseIds.get(1), groupCaseIds.get(2), groupCaseIds.get(3))),
                withJsonPath("$.hearingListingStatus", is(hearingListingStatus))
        };
        pollForHearing(hearingId, hearingMatchers);
    }


}