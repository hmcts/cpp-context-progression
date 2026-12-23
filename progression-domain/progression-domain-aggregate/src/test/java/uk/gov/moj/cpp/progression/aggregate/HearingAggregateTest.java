package uk.gov.moj.cpp.progression.aggregate;

import static com.google.common.collect.ImmutableList.of;
import static com.google.common.io.Resources.getResource;
import static com.jayway.jsonassert.impl.matcher.IsEmptyCollection.empty;
import static java.nio.charset.Charset.defaultCharset;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptySet;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.apache.commons.io.FileUtils.readFileToString;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static uk.gov.justice.core.courts.SummonsData.summonsData;
import static uk.gov.justice.core.courts.SummonsDataPrepared.summonsDataPrepared;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.progression.test.CoreTestTemplates.CoreTemplateArguments.toMap;
import static uk.gov.moj.cpp.progression.test.CoreTestTemplates.defaultArguments;

import uk.gov.justice.core.courts.*;
import uk.gov.justice.core.progression.courts.HearingForApplicationCreatedV2;
import uk.gov.justice.listing.courts.ListNextHearingsV3;
import uk.gov.justice.progression.courts.ApplicationsResulted;
import uk.gov.justice.progression.courts.CaseAddedToHearingBdf;
import uk.gov.justice.progression.courts.DeleteNextHearingsRequested;
import uk.gov.justice.progression.courts.DeletedHearingPopulatedToProbationCaseworker;
import uk.gov.justice.progression.courts.ExtendCustodyTimeLimitResulted;
import uk.gov.justice.progression.courts.HearingConfirmedReplayed;
import uk.gov.justice.progression.courts.HearingDeleted;
import uk.gov.justice.progression.courts.HearingPopulatedToProbationCaseworker;
import uk.gov.justice.progression.courts.HearingResulted;
import uk.gov.justice.progression.courts.HearingTrialVacated;
import uk.gov.justice.progression.courts.HearingUnallocatedCourtroomRemoved;
import uk.gov.justice.progression.courts.OffencesRemovedFromHearing;
import uk.gov.justice.progression.courts.RelatedHearingRequested;
import uk.gov.justice.progression.courts.RelatedHearingUpdated;
import uk.gov.justice.progression.courts.RelatedHearingUpdatedForAdhocHearing;
import uk.gov.justice.progression.courts.ReplayHearingConfirmed;
import uk.gov.justice.progression.courts.UpdateRelatedHearingCommand;
import uk.gov.justice.progression.courts.VejDeletedHearingPopulatedToProbationCaseworker;
import uk.gov.justice.progression.courts.VejHearingPopulatedToProbationCaseworker;
import uk.gov.justice.progression.event.ApplicationHearingDefendantUpdated;
import uk.gov.justice.progression.event.OpaPressListNoticeDeactivated;
import uk.gov.justice.progression.event.OpaPressListNoticeGenerated;
import uk.gov.justice.progression.event.OpaPressListNoticeSent;
import uk.gov.justice.progression.event.OpaPublicListNoticeDeactivated;
import uk.gov.justice.progression.event.OpaPublicListNoticeGenerated;
import uk.gov.justice.progression.event.OpaPublicListNoticeSent;
import uk.gov.justice.progression.event.OpaResultListNoticeDeactivated;
import uk.gov.justice.progression.event.OpaResultListNoticeGenerated;
import uk.gov.justice.progression.event.OpaResultListNoticeSent;
import uk.gov.justice.progression.events.HearingDaysWithoutCourtCentreCorrected;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.test.utils.core.random.StringGenerator;
import uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil;
import uk.gov.moj.cpp.progression.court.EventHearingRemoveDuplicateApplicationBdf;
import uk.gov.moj.cpp.progression.test.CoreTestTemplates;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.json.JsonObject;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.Lists;
import com.google.common.io.Resources;
import org.hamcrest.CoreMatchers;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class HearingAggregateTest {

    private static final String GUILTY = "GUILTY";
    private final static String COMMITTING_COURT_CODE = "CCCODE";
    private final static String COMMITTING_COURT_NAME = "Committing Court";
    private static final UUID REMAND_STATUS_PROMPT_ID = UUID.fromString("9403f0d7-90b5-4377-84b4-f06a77811362");

    @InjectMocks
    private HearingAggregate hearingAggregate;

    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectToObjectConverter(objectMapper);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapperProducer().objectMapper();
    final List<UUID> referenceResultIds = new ArrayList<>(Arrays.asList(UUID.fromString("eb2e4c4f-b738-4a4d-9cce-0572cecb7cb8")));


    @Test
    public void aggregateShouldHandleDuplicateOffences(){
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withDefendants(singletonList(Defendant.defendant()
                                .withOffences(asList(Offence.offence()
                                        .withId(offenceId)
                                        .withSeedingHearing(SeedingHearing.seedingHearing().build())
                                        .build(), Offence.offence()
                                        .withId(offenceId)
                                        .withSeedingHearing(SeedingHearing.seedingHearing().build())
                                        .build()))
                                .build()))
                        .build()))
                .build();

        final HearingInitiateEnriched hearingInitiateEnriched = HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build();
        hearingAggregate.apply(hearingInitiateEnriched);

        final ProsecutionCaseDefendantListingStatusChangedV2 prosecutionCaseDefendantListingStatusChangedV2 = ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearing)
                .build();

        hearingAggregate.apply(prosecutionCaseDefendantListingStatusChangedV2);
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getSeedingHearing(), notNullValue());

    }

    /**
     * Test to verify that CTL (Custody Time Limit) is set to null when it was previously set
     * and the hearing result has results to remove CTL.
     */
    @Test
    public void shouldSetCustodyTimeLimitToNullWhenCTLExpiredOffenceIdsPresent() {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID resultId = randomUUID();
        final UUID parentJudicialResultTypeId = randomUUID();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId1)
                .withParentJudicialResultTypeId(parentJudicialResultTypeId)
                .withIsDeleted(false)
                .withCategory(JudicialResultCategory.INTERMEDIARY)
                .build();


        // Create a hearing with offences that have CTL set
        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final Offence offenceWithCTL = Offence.offence()
                .withId(offenceId1)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withPlea(Plea.plea()
                        .withPleaValue("GUILTY")
                        .build())
                .withJudicialResults(singletonList(judicialResult))
                .build();

        final Offence offenceWithoutCTL = Offence.offence()
                .withId(offenceId2)
                .withCustodyTimeLimit(null)
                .withPlea(Plea.plea()
                        .withPleaValue("NOT_GUILTY")
                        .build())
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(asList(offenceWithCTL, offenceWithoutCTL))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = singletonList(resultId);
        final List<UUID> shadowListedOffences = emptyList();

        // When
        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());

        // Verify that a ProsecutionCasesResultedV2 event is created
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());

        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        // Verify that the offence with CTL has its CustodyTimeLimit set to null
        final Optional<Offence> updatedOffenceWithCTL = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId1))
                .findFirst();

        assertTrue("Offence with CTL should be present in updated hearing", updatedOffenceWithCTL.isPresent());
        assertNull("CustodyTimeLimit should be null for offence with CTL",
                updatedOffenceWithCTL.get().getCustodyTimeLimit());

        // Verify that the offence without CTL remains unchanged
        final Optional<Offence> updatedOffenceWithoutCTL = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId2))
                .findFirst();

        assertTrue("Offence without CTL should be present in updated hearing", updatedOffenceWithoutCTL.isPresent());
        assertNull("CustodyTimeLimit should remain null for offence without CTL",
                updatedOffenceWithoutCTL.get().getCustodyTimeLimit());
    }

    /**
     * Test to verify that CTL is NOT set to null when no CTL expired offence IDs are present.
     */
    @Test
    public void shouldNotSetCustodyTimeLimitToNullWhenNoCTLExpiredOffenceIdsPresent()  {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID parentJudicialResultTypeId = randomUUID();

        // Create a hearing with an offence that has CTL set but is NOT guilty
        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId)
                .withParentJudicialResultTypeId(parentJudicialResultTypeId)
                .withIsDeleted(false)
                .withCategory(JudicialResultCategory.INTERMEDIARY)
                .build();

        final Offence offenceWithCTL = Offence.offence()
                .withId(offenceId)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withPlea(Plea.plea()
                        .withPleaValue("NOT_GUILTY") // Not guilty, so CTL should not be removed
                        .build())
                .withJudicialResults(singletonList(judicialResult))
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(singletonList(offenceWithCTL))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = emptyList(); // No result IDs that would trigger CTL removal
        final List<UUID> shadowListedOffences = emptyList();

        // When
        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());

        // Verify that a ProsecutionCasesResultedV2 event is created
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());

        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        // Verify that the offence with CTL still has its CustodyTimeLimit (not set to null)
        final Optional<Offence> updatedOffenceWithCTL = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst();

        assertTrue("Offence with CTL should be present in updated hearing", updatedOffenceWithCTL.isPresent());
        assertThat("CustodyTimeLimit should NOT be null for offence with CTL when no CTL expired offence IDs",
                updatedOffenceWithCTL.get().getCustodyTimeLimit(), notNullValue());
        assertThat("CustodyTimeLimit time limit should be preserved",
                updatedOffenceWithCTL.get().getCustodyTimeLimit().getTimeLimit(),
                equalTo(custodyTimeLimit.getTimeLimit()));
    }

    /**
     * Test to verify that CTL is set to null for multiple offences when defendant is on bail and  CTL has time limit expired.
     */
    @Test
    public void shouldSetCustodyTimeLimitToNullForMultipleOffencesWhenDefendantOnBail() throws Exception {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID resultId = randomUUID();

        // Create bail status for defendant
        final BailStatus bailStatus = BailStatus.bailStatus()
                .withCode("U") // Unconditional Bail
                .build();

        final PersonDefendant personDefendant = PersonDefendant.personDefendant()
                .withBailStatus(bailStatus)
                .build();

        // Create offences with CTL
        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final Offence offence1 = Offence.offence()
                .withId(offenceId1)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withPlea(Plea.plea().withPleaValue("GUILTY").build())
                .build();

        final Offence offence2 = Offence.offence()
                .withId(offenceId2)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withPlea(Plea.plea().withPleaValue("GUILTY").build())
                .build();

        final Offence offence3 = Offence.offence()
                .withId(offenceId3)
                .withCustodyTimeLimit( CustodyTimeLimit.custodyTimeLimit()
                        .withIsCtlExtended(false)
                        .build())
                .withPlea(Plea.plea().withPleaValue("NOT_GUILTY").build())
                .build();

        // Create defendant with bail status and offences
        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withPersonDefendant(personDefendant)
                .withOffences(Arrays.asList(offence1, offence2, offence3))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(Arrays.asList(prosecutionCase))
                .build();

        // Set up the hearing aggregate with the hearing
        hearingAggregate.apply(hearing);


        final List<UUID> resultIdList = Arrays.asList(resultId);

        final Stream<Object> result = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(),
                emptyList(), LocalDate.now(), resultIdList);

        // Then - verify that CTL is set to null for the expired offences
        final List<Object> events = result.collect(toList());
        assertThat(events, is(not(empty())));

        // Verify that the offences with CTL expired have their CustodyTimeLimit set to null
        final ProsecutionCase updatedCase = hearingAggregate.getHearing().getProsecutionCases().get(0);

        final Offence updatedOffence1 = updatedCase.getDefendants().get(0).getOffences().stream()
                .filter(offence -> offence.getId().equals(offenceId1))
                .findFirst()
                .orElse(null);

        assertThat(updatedOffence1, is(notNullValue()));
        assertThat(updatedOffence1.getCustodyTimeLimit(), is(nullValue()));

        final Offence updatedOffence2 = updatedCase.getDefendants().get(0).getOffences().stream()
                .filter(offence -> offence.getId().equals(offenceId2))
                .findFirst()
                .orElse(null);

        assertThat(updatedOffence2, is(notNullValue()));
        assertThat(updatedOffence2.getCustodyTimeLimit(), is(nullValue()));

        // Verify that the other offence still has its CTL
        final Offence updatedOffence3 = updatedCase.getDefendants().get(0).getOffences().stream()
                .filter(offence -> offence.getId().equals(offenceId3))
                .findFirst()
                .orElse(null);

        assertThat(updatedOffence3, is(notNullValue()));
        assertThat(updatedOffence3.getCustodyTimeLimit(), is(notNullValue()));
    }

    /**
     * Test to verify CTL removal for offences with guilty verdict.
     */
    @Test
    public void shouldSetCustodyTimeLimitToNullForOffencesWithGuiltyVerdict() {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID parentJudicialResultTypeId = randomUUID();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId)
                .withParentJudicialResultTypeId(parentJudicialResultTypeId)
                .withCategory(JudicialResultCategory.INTERMEDIARY)
                .withIsDeleted(false)
                .build();

        // Create a hearing with an offence that has CTL set and guilty verdict
        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final VerdictType guiltyVerdictType = VerdictType.verdictType()
                .withCategoryType("GUILTY_VERDICT")
                .withId(randomUUID())
                .build();

        final Verdict guiltyVerdict = Verdict.verdict()
                .withVerdictType(guiltyVerdictType)

                .build();

        final Offence offenceWithCTLAndGuiltyVerdict = Offence.offence()
                .withId(offenceId)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withVerdict(guiltyVerdict)
                .withJudicialResults(singletonList(judicialResult))
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(singletonList(offenceWithCTLAndGuiltyVerdict))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = emptyList();
        final List<UUID> shadowListedOffences = emptyList();

        // When
        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());

        // Verify that a ProsecutionCasesResultedV2 event is created
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());

        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        // Verify that the offence with CTL and guilty verdict has its CustodyTimeLimit set to null
        final Optional<Offence> updatedOffence = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst();

        assertTrue("Offence with CTL and guilty verdict should be present in updated hearing", updatedOffence.isPresent());
        assertNull("CustodyTimeLimit should be null for offence with guilty verdict",
                updatedOffence.get().getCustodyTimeLimit());
    }

    /**
     * Test to verify CTL removal for offences with guilty plea values.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "GUILTY",
            "CHANGE_TO_GUILTY_MAGISTRATES_COURT",
            "GUILTY_REQUEST_HEARING",
            "GUILTY_SINGLE_JUSTICE_PROCEDURE",
            "MCA_GUILTY",
            "GUILTY_LESSER_OFFENCE_NAMELY",
            "GUILTY_TO_ALTERNATIVE_OFFENCE",
            "CHANGE_TO_GUILTY_AFTER_SWORN",
            "CHANGE_TO_GUILTY_NO JURY",
            "AUTREFOIS_CONVICT"
    })
    public void shouldSetCustodyTimeLimitToNullForOffencesWithGuiltyPleaValues(final String pleaValue) {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID parentJudicialResultTypeId = randomUUID();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId)
                .withParentJudicialResultTypeId(parentJudicialResultTypeId)
                .withCategory(JudicialResultCategory.INTERMEDIARY)
                .withIsDeleted(false)
                .build();

        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final Offence offenceWithCTLAndChangeOfPlea = Offence.offence()
                .withId(offenceId)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withPlea(Plea.plea().withPleaValue(pleaValue).build())
                .withJudicialResults(singletonList(judicialResult))
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(singletonList(offenceWithCTLAndChangeOfPlea))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = emptyList();
        final List<UUID> shadowListedOffences = emptyList();

        // When
        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());
        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        final Optional<Offence> updatedOffence = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst();

        assertTrue("Offence with change of plea should be present in updated hearing", updatedOffence.isPresent());
        assertNull("CustodyTimeLimit should be null for offence with change of plea",
                updatedOffence.get().getCustodyTimeLimit());
    }


    /**
     * Test to verify that CTL is set to null on offences when defendant is on bail and CTL expired offence IDs are present
     */
    @Test
    public void shouldSetCustodyTimeLimitToNullWhenDefendantOnBailAndCTLExpiredOffenceIdsPresent() throws Exception {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID resultId = randomUUID();

        // Create bail status for defendant
        final BailStatus bailStatus = BailStatus.bailStatus()
                .withCode("B") // Conditional Bail
                .build();

        final PersonDefendant personDefendant = PersonDefendant.personDefendant()
                .withBailStatus(bailStatus)
                .build();

        // Create offences with CTL
        final CustodyTimeLimit custodyTimeLimit1 = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final Offence offence1 = Offence.offence()
                .withId(offenceId1)
                .withCustodyTimeLimit(custodyTimeLimit1)
                .withPlea(Plea.plea().withPleaValue("GUILTY").build())
                .build();

        final CustodyTimeLimit custodyTimeLimit2 = CustodyTimeLimit.custodyTimeLimit()
                .withIsCtlExtended(false)
                .build();

        final Offence offence2 = Offence.offence()
                .withId(offenceId2)
                .withCustodyTimeLimit(custodyTimeLimit2)
                .withPlea(Plea.plea().withPleaValue("NOT_GUILTY").build())
                .build();

        // Create defendant with bail status and offences
        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withPersonDefendant(personDefendant)
                .withOffences(Arrays.asList(offence1, offence2))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(Arrays.asList(prosecutionCase))
                .build();

        // Set up the hearing aggregate with the hearing
        hearingAggregate.apply(hearing);


        final List<UUID> resultIdList = Arrays.asList(resultId);

        final Stream<Object> result = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(),
                emptyList(), LocalDate.now(), resultIdList);

        // Then - verify that CTL is set to null for the expired offence
        final List<Object> events = result.collect(toList());
        assertThat(events, is(not(empty())));

        // Verify that the offence with CTL expired has its CustodyTimeLimit set to null
        final ProsecutionCase updatedCase = hearingAggregate.getHearing().getProsecutionCases().get(0);
        final Offence updatedOffence1 = updatedCase.getDefendants().get(0).getOffences().stream()
                .filter(offence -> offence.getId().equals(offenceId1))
                .findFirst()
                .orElse(null);

        assertThat(updatedOffence1, is(notNullValue()));
        assertThat(updatedOffence1.getCustodyTimeLimit(), is(nullValue()));

        // Verify that the other offence still has its CTL
        final Offence updatedOffence2 = updatedCase.getDefendants().get(0).getOffences().stream()
                .filter(offence -> offence.getId().equals(offenceId2))
                .findFirst()
                .orElse(null);

        assertThat(updatedOffence2, is(notNullValue()));
        assertThat(updatedOffence2.getCustodyTimeLimit(), is(notNullValue()));
    }

    /**
     * Test to verify CTL removal for offences with final results.
     */
    @Test
    public void shouldSetCustodyTimeLimitToNullForOffencesWithFinalResults()  {
        // Given
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID judicialResultTypeId = randomUUID();

        // Create a hearing with an offence that has CTL set and final results
        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId)
                .withJudicialResultTypeId(judicialResultTypeId)
                .withCategory(JudicialResultCategory.FINAL)
                .withIsDeleted(false)
                .build();

        final Offence offenceWithCTLAndFinalResult = Offence.offence()
                .withId(offenceId)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withJudicialResults(singletonList(judicialResult))
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(singletonList(offenceWithCTLAndFinalResult))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = singletonList(judicialResultTypeId); // This should trigger CTL removal
        final List<UUID> shadowListedOffences = emptyList();

        // When
        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());

        // Verify that a ProsecutionCasesResultedV2 event is created
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());

        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        // Verify that the offence with CTL and final result has its CustodyTimeLimit set to null
        final Optional<Offence> updatedOffence = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst();

        assertTrue("Offence with CTL and final result should be present in updated hearing", updatedOffence.isPresent());
        assertNull("CustodyTimeLimit should be null for offence with final result",
                updatedOffence.get().getCustodyTimeLimit());
    }




    /**
     * Test to verify isOnBailAndHasCTLExpiryForV2 method returns false when judicial result is deleted
     */
    @Test
    public void shouldNotSetCTLtoNullForOffenceWhenJudicialResultIsDeleted() {
        // Given
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();

        final CustodyTimeLimit custodyTimeLimit = CustodyTimeLimit.custodyTimeLimit()
                .withTimeLimit(LocalDate.now().plusDays(30))
                .withIsCtlExtended(false)
                .build();

        final JudicialResultPrompt prompt = JudicialResultPrompt.judicialResultPrompt()
                .withJudicialResultPromptTypeId(REMAND_STATUS_PROMPT_ID)
                .withValue("Conditional Bail")
                .build();

        final JudicialResult judicialResult = JudicialResult.judicialResult()
                .withOffenceId(offenceId)
                .withIsDeleted(true)
                .withCategory(JudicialResultCategory.INTERMEDIARY)
                .withJudicialResultPrompts(Arrays.asList(prompt))
                .build();

        final Offence offenceWithCTL = Offence.offence()
                .withId(offenceId)
                .withCustodyTimeLimit(custodyTimeLimit)
                .withJudicialResults(Arrays.asList(judicialResult))
                .build();

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withOffences(singletonList(offenceWithCTL))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(prosecutionCase))
                .build();
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final LocalDate hearingDay = LocalDate.now();
        final List<UUID> resultIdList = singletonList(randomUUID());
        final List<UUID> shadowListedOffences = emptyList();


        final Stream<Object> result = hearingAggregate.processHearingResults(
                hearing, sharedTime, shadowListedOffences, hearingDay, resultIdList);

        // Then
        final List<Object> events = result.collect(toList());

        // Verify that a ProsecutionCasesResultedV2 event is created
        final Optional<ProsecutionCasesResultedV2> prosecutionCasesResultedEvent = events.stream()
                .filter(event -> event instanceof ProsecutionCasesResultedV2)
                .map(event -> (ProsecutionCasesResultedV2) event)
                .findFirst();

        assertTrue("ProsecutionCasesResultedV2 event should be present", prosecutionCasesResultedEvent.isPresent());

        final Hearing updatedHearing = prosecutionCasesResultedEvent.get().getHearing();
        assertThat("Updated hearing should not be null", updatedHearing, notNullValue());

        // Verify that the offence with CTL still has its CustodyTimeLimit (not set to null)
        final Optional<Offence> updatedOffenceWithCTL = updatedHearing.getProsecutionCases().stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .flatMap(def -> def.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst();

        assertTrue("Offence with CTL should be present in updated hearing", updatedOffenceWithCTL.isPresent());
        assertThat("CustodyTimeLimit should NOT be null for offence with CTL when no CTL expired offence IDs",
                updatedOffenceWithCTL.get().getCustodyTimeLimit(), notNullValue());
        assertThat("CustodyTimeLimit time limit should be preserved",
                updatedOffenceWithCTL.get().getCustodyTimeLimit().getTimeLimit(),
                equalTo(custodyTimeLimit.getTimeLimit()));


    }

    @Test
    public void shouldExtendHearingForApplication() {
        final Hearing payloadHearing = CoreTestTemplates.hearingForApplication(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final HearingListingNeeds hearingListingNeeds = HearingListingNeeds.hearingListingNeeds()
                .withCourtApplications(payloadHearing.getCourtApplications())
                .build();

        final Hearing hearing = CoreTestTemplates.hearingForApplication(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.enrichInitiateHearing(hearing);
        assertThat(hearingAggregate.getHearing().getCourtApplications().size(), is(1));

        final List<Object> eventStream = hearingAggregate.extendHearing(hearingListingNeeds).collect(toList());
        assertThat(eventStream.size(), is(1));
        final Object object = eventStream.get(0);
        assertThat(object.getClass(), is(equalTo(HearingExtended.class)));

        assertThat(hearingAggregate.getHearing().getCourtApplications().size(), is(2));
    }

    @Test
    public void shouldExtendHearingForCase() {
        final Hearing payloadHearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final HearingListingNeeds hearingListingNeeds = HearingListingNeeds.hearingListingNeeds()
                .withProsecutionCases(payloadHearing.getProsecutionCases())
                .build();

        final ExtendHearing extendHearing = ExtendHearing.extendHearing().build();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        hearingAggregate.enrichInitiateHearing(hearing);

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(1));

        final Stream<Object> eventStream = hearingAggregate.extendHearing(hearingListingNeeds, extendHearing);

        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingExtended.class));

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(2));
    }

    @Test
    public void shouldDoCorrectiononHearingDaysWithoutCourtCentre() throws IOException {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final Object response = hearingAggregate.apply(createHearingDaysWithoutCourtCentreCorrected());

        assertThat(response.getClass(), is(CoreMatchers.equalTo(HearingDaysWithoutCourtCentreCorrected.class)));
    }

    @Test
    public void shouldNotGenerateNextHearingWhenCaseWithAutoApplication() throws IOException{
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.prosecution-cases-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(prosecutionCasesResultedV2.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
    }

    @Test
    public void shouldNotGenerateNextHearingWhenCaseWithAutoApplicationAndHasMoreProsecutionCases() throws IOException{
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.two-prosecution-cases-and-more-defendants-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(prosecutionCasesResultedV2.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(7));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        assertThat(events.get(4).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        assertThat(events.get(5).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        assertThat(events.get(6).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
    }


    @Test
    public void shouldGenerateNextHearingRequestedWhenCommandToCreateNextHearingIsProcessed() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(caseId, toMap(defendantId, singletonList(offenceId))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final CreateNextHearing createNextHearing = CreateNextHearing.createNextHearing()
                .withHearing(hearing)
                .withSeedingHearing(SeedingHearing.seedingHearing()
                        .withSeedingHearingId(randomUUID())
                        .build())
                .build();

        final Stream<Object> events = hearingAggregate.processCreateNextHearing(createNextHearing);

        final List<Object> eventList = events.collect(toList());
        assertThat(eventList.size(), is(1));
        assertThat(eventList.get(0), instanceOf(NextHearingsRequested.class));
    }

    @Test
    public void shouldNotGenerateProsecutionCasesResultedV2EventWhenOnlyApplicationIsResultAndHearingHasApplicationAndCaseBoth() throws IOException{

        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.application-prosecution-case-only-application-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(prosecutionCasesResultedV2.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(ApplicationsResulted.class)));
    }

    @Test
    public void shouldUseSameUpdatedCaseStatusForHearingResultedAndApplicationsResulted() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(caseId)
                        .withCaseStatus("ACTIVE")
                        .withDefendants(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(singletonList(Offence.offence()
                                        .withId(offenceId)
                                        .withJudicialResults(singletonList(JudicialResult.judicialResult()
                                                .withCategory(JudicialResultCategory.FINAL)
                                                .build()))
                                        .build()))
                                .build()))
                        .build()))
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(caseId)
                                .withCaseStatus("ACTIVE")
                                .build()))
                        .build()))
                .build();

        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        final HearingResulted hearingResulted = (HearingResulted) events.stream()
                .filter(HearingResulted.class::isInstance)
                .findFirst()
                .orElseThrow(AssertionError::new);

        final ApplicationsResulted applicationsResulted = (ApplicationsResulted) events.stream()
                .filter(ApplicationsResulted.class::isInstance)
                .findFirst()
                .orElseThrow(AssertionError::new);

        assertEquals("INACTIVE", hearingResulted.getHearing().getProsecutionCases().get(0).getCaseStatus());
        assertEquals(hearingResulted.getHearing().getProsecutionCases().get(0).getCaseStatus(),
                applicationsResulted.getHearing().getProsecutionCases().get(0).getCaseStatus());
        assertEquals(hearingResulted.getHearing().getProsecutionCases().get(0).getCaseStatus(),
                applicationsResulted.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getCaseStatus());
    }

    @Test
    public void shouldRetainApplicationCaseStatusWhenProsecutionCaseStatusIsNullAndProceedingsNotConcluded() {
        final UUID caseId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(caseId)
                        .withDefendants(singletonList(Defendant.defendant()
                                .withId(randomUUID())
                                .withOffences(singletonList(Offence.offence()
                                        .withId(randomUUID())
                                        .withJudicialResults(singletonList(JudicialResult.judicialResult()
                                                .withCategory(JudicialResultCategory.INTERMEDIARY)
                                                .build()))
                                        .build()))
                                .build()))
                        .build()))
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(caseId)
                                .withCaseStatus("ACTIVE")
                                .build()))
                        .build()))
                .build();

        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        final ApplicationsResulted applicationsResulted = (ApplicationsResulted) events.stream()
                .filter(ApplicationsResulted.class::isInstance)
                .findFirst()
                .orElseThrow(AssertionError::new);

        assertEquals("ACTIVE", applicationsResulted.getHearing().getProsecutionCases().get(0).getCaseStatus());
        assertEquals("ACTIVE", applicationsResulted.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getCaseStatus());
    }

    @Test
    public void shouldNotNpeWhenApplicationsResultedAndProsecutionCaseHasNullCaseStatus() {
        final UUID caseWithStatusId = randomUUID();
        final UUID caseWithoutStatusId = randomUUID();
        final UUID defendantWithStatusId = randomUUID();
        final UUID defendantWithoutStatusId = randomUUID();
        final UUID offenceWithStatusId = randomUUID();
        final UUID offenceWithoutStatusId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(asList(
                        ProsecutionCase.prosecutionCase()
                                .withId(caseWithStatusId)
                                .withCaseStatus("ACTIVE")
                                .withDefendants(singletonList(Defendant.defendant()
                                        .withId(defendantWithStatusId)
                                        .withOffences(singletonList(Offence.offence()
                                                .withId(offenceWithStatusId)
                                                .withJudicialResults(singletonList(JudicialResult.judicialResult()
                                                        .withCategory(JudicialResultCategory.FINAL)
                                                        .build()))
                                                .build()))
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(caseWithoutStatusId)
                                .withCaseStatus(null)
                                .withDefendants(singletonList(Defendant.defendant()
                                        .withId(defendantWithoutStatusId)
                                        .withOffences(singletonList(Offence.offence()
                                                .withId(offenceWithoutStatusId)
                                                .withJudicialResults(singletonList(JudicialResult.judicialResult()
                                                        .withCategory(JudicialResultCategory.INTERMEDIARY)
                                                        .build()))
                                                .build()))
                                        .build()))
                                .build()))
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(asList(
                                CourtApplicationCase.courtApplicationCase()
                                        .withProsecutionCaseId(caseWithStatusId)
                                        .withCaseStatus("ACTIVE")
                                        .build(),
                                CourtApplicationCase.courtApplicationCase()
                                        .withProsecutionCaseId(caseWithoutStatusId)
                                        .withCaseStatus("ACTIVE")
                                        .build()))
                        .build()))
                .build();

        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        final ApplicationsResulted applicationsResulted = (ApplicationsResulted) events.stream()
                .filter(ApplicationsResulted.class::isInstance)
                .findFirst()
                .orElseThrow(AssertionError::new);

        final ProsecutionCase updatedCaseWithoutStatus = applicationsResulted.getHearing().getProsecutionCases().stream()
                .filter(prosecutionCase -> caseWithoutStatusId.equals(prosecutionCase.getId()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        assertEquals("ACTIVE", updatedCaseWithoutStatus.getCaseStatus());

        final CourtApplicationCase applicationCaseWithStatus = applicationsResulted.getHearing().getCourtApplications().get(0)
                .getCourtApplicationCases().stream()
                .filter(courtApplicationCase -> caseWithStatusId.equals(courtApplicationCase.getProsecutionCaseId()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        assertEquals("INACTIVE", applicationCaseWithStatus.getCaseStatus());

        final CourtApplicationCase applicationCaseWithoutStatus = applicationsResulted.getHearing().getCourtApplications().get(0)
                .getCourtApplicationCases().stream()
                .filter(courtApplicationCase -> caseWithoutStatusId.equals(courtApplicationCase.getProsecutionCaseId()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        assertEquals("ACTIVE", applicationCaseWithoutStatus.getCaseStatus());
    }

    @Test
    public void shouldNotGenerateNextHearingWhenCaseInactiveWithAutoApplication() throws IOException{
        final UUID hearingId = randomUUID();

        final HearingResulted hearingResulted = HearingResulted.hearingResulted()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted.json", HearingResulted.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(hearingResulted.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
    }

    @Test
    public void shouldGenerateNextHearingWhenCaseActiveWithoutAutoApplication() throws IOException{
        final UUID hearingId = randomUUID();

        final HearingResulted hearingResulted = HearingResulted.hearingResulted()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-without-application.json", HearingResulted.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(hearingResulted.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(NextHearingsRequested.class)));
    }

    @Test
    public void shouldNotGenerateNextHearingForCaseWhenNoNextHearing() throws IOException{
        final UUID hearingId = randomUUID();

        final HearingResulted hearingResulted = HearingResulted.hearingResulted()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-without-next-hearing.json", HearingResulted.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(hearingResulted.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(3));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }

    @Test
    public void shouldNotGenerateNextHearingForCaseWhenNextHearingAndNoNewAmendment() throws IOException{
        final UUID hearingId = randomUUID();

        final HearingResulted hearingResulted = HearingResulted.hearingResulted()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-no-new-amendment.json", HearingResulted.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(hearingResulted.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(3));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }

    @Test
    public void shouldNotGenerateNextHearingForCaseWhenNextHearingAndAmendmentAsFalse() throws IOException{
        final UUID hearingId = randomUUID();

        final HearingResulted hearingResulted = HearingResulted.hearingResulted()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-no-new-amendment.json", HearingResulted.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(hearingResulted.getHearing(),ZonedDateTime.now(),null, LocalDate.now(),referenceResultIds).collect(toList());

        assertThat(events.size(), is(3));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }

    @Test
    public void shouldProsecutionCaseDefendantListingStatusChangedV2EventEmittedWithHearingListingStatusWhenHearingResultedForCaseWithApplication() throws IOException{
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.prosecution-cases-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final List<Object> events = hearingAggregate.processHearingResults(prosecutionCasesResultedV2.getHearing(),ZonedDateTime.now(),null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
    }



    @Test
    public void shouldApplyBreachApplicationCreationRequestedAndBreachApplicationsToBeAddedEvents() {
        final AddBreachApplication addBreachApplication = AddBreachApplication
                .addBreachApplication()
                .withBreachedApplications(asList(BreachedApplications.breachedApplications()
                                .withApplicationType(CourtApplicationType.courtApplicationType()
                                        .withId(randomUUID())
                                        .build())
                                .withCourtOrder(CourtOrder.courtOrder()
                                        .withId(randomUUID())
                                        .build())
                                .build(),
                        BreachedApplications.breachedApplications()
                                .withApplicationType(CourtApplicationType.courtApplicationType()
                                        .withId(randomUUID())
                                        .build())
                                .withCourtOrder(CourtOrder.courtOrder()
                                        .withId(randomUUID())
                                        .build())
                                .build()
                ))
                .withMasterDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .build();

        final List<Object> response = hearingAggregate.addBreachApplication(addBreachApplication).collect(Collectors.toList());
        assertThat(response.size(), is(3));
        assertThat(response.get(0).getClass(), is(CoreMatchers.equalTo(BreachApplicationCreationRequested.class)));
        assertThat(response.get(2).getClass(), is(CoreMatchers.equalTo(BreachApplicationsToBeAddedToHearing.class)));
    }

    @Test
    public void shouldApplyExtendCustodyTimeLimitResultedEvent() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(caseId, toMap(defendantId, singletonList(offenceId))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));
        final UUID hearingId = hearing.getId();

        final ExtendCustodyTimeLimitResulted extendCustodyTimeLimitResulted = new ExtendCustodyTimeLimitResulted.Builder()
                .withHearingId(hearingId)
                .withCaseId(caseId)
                .withOffenceId(offenceId)
                .withExtendedTimeLimit(LocalDate.now())
                .build();

        hearingAggregate.apply(extendCustodyTimeLimitResulted);

        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0)
                .getCustodyTimeLimit().getIsCtlExtended(), is(true));
    }

    @Test
    public void shouldNotRaiseHearingPopulateEventWhenAllDefendantsAreYouth() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build()
                )))
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withMasterDefendant(MasterDefendant.masterDefendant().withIsYouth(true).build()).build())
                        .build())))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        assertThat(events.findFirst().isPresent(), is(false));
        assertThat(hearing.getProsecutionCases().size(), is(1));
        assertThat(hearing.getCourtApplications().size(), is(1));
    }

    @Test
    public void shouldRaiseHearingPopulateEventWhenProsecutionCaseAllDefendantsAreYouth() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build()
                )))
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withMasterDefendant(MasterDefendant.masterDefendant().withIsYouth(false).build()).build())
                        .build())))
                .build();

        hearingAggregate.enrichInitiateHearing(hearing);

        final List<HearingPopulatedToProbationCaseworker> events = hearingAggregate.populateHearingToProbationCaseWorker()
                .map(HearingPopulatedToProbationCaseworker.class::cast).collect(toList());

        assertThat(events.get(0).getHearing().getProsecutionCases(), is(nullValue()));
        assertThat(events.get(0).getHearing().getCourtApplications(), is(notNullValue()));
    }

    @Test
    public void shouldRaiseHearingPopulateVejEventWhenProsecutionCaseAllDefendantsAreYouth() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withIsBoxHearing(null)
                .withCourtApplications(null)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final List<VejHearingPopulatedToProbationCaseworker> events = hearingAggregate.populateHearingToVEP()
                .map(VejHearingPopulatedToProbationCaseworker.class::cast).collect(toList());

        assertThat(events.get(0).getHearing().getProsecutionCases(), is(notNullValue()));
        assertThat(events.get(0).getHearing().getCourtApplications(), is(nullValue()));
    }

    @Test
    public void shouldRaiseHearingResultedEventWhenHearingResultsAreSaved() {

        final UUID offenceId = randomUUID();
        final Hearing hearing = getHearing(offenceId);
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        // hearing resulted without listing number
        final Hearing hearingResult = Hearing.hearing().withValuesFrom(hearing).withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                        .withId(randomUUID())
                        .withIsYouth(true)
                        .withOffences(of(Offence.offence()
                                .withId(offenceId)
                                .build()))
                        .build()
                )))
                .build()
        ))).build();

        final Stream<Object> eventStream = hearingAggregate.saveHearingResult(hearingResult, ZonedDateTime.now(), of(randomUUID()));

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(HearingResulted.class));
        int listingNumber = ((HearingResulted) eventList.get(0)).getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getListingNumber();
        assertThat(listingNumber, is(1));
    }

    @Test
    public void shouldRaiseHearingPopulateEventWhenCourtApplicationAllDefendantsAreYouth() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build()
                        )))
                        .build()
                )))
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withMasterDefendant(MasterDefendant.masterDefendant().withIsYouth(true).build()).build())
                        .build())))
                .build();

        hearingAggregate.enrichInitiateHearing(hearing);

        final List<HearingPopulatedToProbationCaseworker> events = hearingAggregate.populateHearingToProbationCaseWorker()
                .map(HearingPopulatedToProbationCaseworker.class::cast).collect(toList());

        assertThat(events.get(0).getHearing().getProsecutionCases(), is(notNullValue()));
        assertThat(events.get(0).getHearing().getCourtApplications(), is(nullValue()));
    }

    @Test
    public void shouldRaiseHearingPopulateVejEventWhenCourtApplicationAllDefendantsAreYouth() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withIsBoxHearing(null)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final List<VejHearingPopulatedToProbationCaseworker> events = hearingAggregate.populateHearingToVEP()
                .map(VejHearingPopulatedToProbationCaseworker.class::cast).collect(toList());

        assertThat(events.get(0).getHearing().getProsecutionCases(), is(notNullValue()));
        assertThat(events.get(0).getHearing().getCourtApplications(), is(nullValue()));
    }


    @Test
    public void shouldNotRaiseHearingPopulateEventWhenBoxWork() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withIsBoxHearing(true)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        assertThat(events.findFirst().isPresent(), is(false));
    }

    @Test
    public void shouldNotRaiseHearingPopulateVejEventWhenBoxWork() {
        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withIsBoxHearing(true)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToVEP();
        assertThat(events.findFirst().isPresent(), is(false));
    }

    @Test
    public void shouldNotRaiseHearingPopulateEventWhenResulted() {

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(false)
                                        .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChanged.prosecutionCaseDefendantListingStatusChanged()
                .withHearing(hearing)
                .withHearingListingStatus(HearingListingStatus.HEARING_RESULTED)
                .build());

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        assertThat(events.findFirst().isPresent(), is(false));
    }

    @Test
    public void shouldNotPopulateProbationCaseWorkerIfHearingIsNull() {
        setField(hearingAggregate, "hearingListingStatus",  HearingListingStatus.HEARING_INITIALISED);
        setField(hearingAggregate, "hearing", null);
        final List<Object> eventStream = hearingAggregate.populateHearingToProbationCaseWorker().toList();
        assertThat(eventStream.size(), is(0));
    }

    @Test
    public void shouldRaiseHearingTrialVacated() {

        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final List<Object> eventStream = hearingAggregate.hearingTrialVacated(hearingId, randomUUID()).collect(toList());
        assertThat(eventStream.size(), is(1));
        final Object object = eventStream.get(0);
        assertThat(object.getClass(), is(CoreMatchers.equalTo(HearingTrialVacated.class)));
        final HearingTrialVacated hearingTrialVacated = (HearingTrialVacated) eventStream.get(0);

        assertThat(hearingTrialVacated.getHearingId(), is(hearingId));

    }

    @Test
    public void shouldNotRaiseHearingTrialVacatedWhenHearingIsNotCreated() {

        final UUID hearingId = randomUUID();

        final List<Object> eventStream = hearingAggregate.hearingTrialVacated(hearingId, randomUUID()).collect(toList());
        assertThat(eventStream.size(), is(0));

    }

    @Test
    public void shouldRaiseHearingPopulateEventForOnlyAdults() {
        final UUID case1Id = randomUUID();
        final UUID case2Id = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()

                        )))
                        .build(), ProsecutionCase.prosecutionCase()
                        .withId(case2Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(defendantId)
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(randomUUID())
                                                .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.enrichInitiateHearing(hearing);

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        final HearingPopulatedToProbationCaseworker event = (HearingPopulatedToProbationCaseworker) events.findFirst().get();
        assertThat(event.getHearing().getProsecutionCases().size(), is(1));
        final ProsecutionCase prosecutionCase = event.getHearing().getProsecutionCases().get(0);
        assertThat(prosecutionCase.getId(), is(case2Id));
        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));

    }

    @Test
    public void shouldRaiseHearingPopulateVejEventWithYouth() {
        final UUID case1Id = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(defendantId)
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build()
                        )))
                        .build(), ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withIsYouth(true)
                                        .build(),
                                Defendant.defendant()
                                        .withId(defendantId)
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(randomUUID())
                                                .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToVEP();
        final VejHearingPopulatedToProbationCaseworker event = (VejHearingPopulatedToProbationCaseworker) events.findFirst().get();
        assertThat(event.getHearing().getProsecutionCases().size(), is(2));
        final ProsecutionCase prosecutionCase = event.getHearing().getProsecutionCases().get(0);
        assertThat(prosecutionCase.getId(), is(case1Id));
        assertThat(prosecutionCase.getDefendants().size(), is(2));
        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));

    }

    @Test
    public void shouldRaiseDeletedProbationEventWhenHearingDeleted() {

        final UUID case1Id = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withIsBoxHearing(false)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                        .withLaaApplnReference(LaaReference.laaReference().build())
                                        .build())))
                                .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.enrichInitiateHearing(hearing);

        hearingAggregate.apply(createHearingDeleted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        final DeletedHearingPopulatedToProbationCaseworker event = (DeletedHearingPopulatedToProbationCaseworker) events.findFirst().get();

        assertThat(event.getHearing().getId(), is(hearingId));
        assertThat(event.getHearing().getProsecutionCases().size(), is(1));
        final ProsecutionCase prosecutionCase = event.getHearing().getProsecutionCases().get(0);
        assertThat(prosecutionCase.getId(), is(case1Id));
        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));

    }

    @Test
    public void shouldRaiseDeletedProbationVejEventWhenHearingDeleted() {

        final UUID case1Id = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                        .withLaaApplnReference(LaaReference.laaReference().build())
                                        .build())))
                                .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(createHearingDeleted(hearing));

        final Stream<Object> events = hearingAggregate.populateHearingToVEP();
        final VejDeletedHearingPopulatedToProbationCaseworker event = (VejDeletedHearingPopulatedToProbationCaseworker) events.findFirst().get();

        assertThat(event.getHearing().getId(), is(hearingId));
        assertThat(event.getHearing().getProsecutionCases().size(), is(1));
        final ProsecutionCase prosecutionCase = event.getHearing().getProsecutionCases().get(0);
        assertThat(prosecutionCase.getId(), is(case1Id));
        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));

    }

    @Test
    public void shouldUpdateHearingWithCaseMarkers() {
        final UUID case1Id = randomUUID();
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(randomUUID())
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                        .withLaaApplnReference(LaaReference.laaReference().build())
                                        .build())))
                                .build()
                        )))
                        .build()
                )))
                .build();
        final Marker marker = Marker.marker().withId(randomUUID()).build();

        hearingAggregate.enrichInitiateHearing(hearing);
        hearingAggregate.updateCaseMarkers(singletonList(marker), case1Id, hearingId);

        final Stream<Object> events = hearingAggregate.populateHearingToProbationCaseWorker();
        final HearingPopulatedToProbationCaseworker event = (HearingPopulatedToProbationCaseworker) events.findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getCaseMarkers().get(0).getId(), is(marker.getId()));
    }

    @Test
    public void shouldUpdateVejHearingWithCaseMarkers() {
        final UUID case1Id = randomUUID();
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(case1Id)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(randomUUID())
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                        .withLaaApplnReference(LaaReference.laaReference().build())
                                        .build())))
                                .build()
                        )))
                        .build()
                )))
                .build();
        final Marker marker = Marker.marker().withId(randomUUID()).build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.updateCaseMarkers(singletonList(marker), case1Id, hearingId);

        final Stream<Object> events = hearingAggregate.populateHearingToVEP();
        final VejHearingPopulatedToProbationCaseworker event = (VejHearingPopulatedToProbationCaseworker) events.findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getCaseMarkers().get(0).getId(), is(marker.getId()));
    }

    @Test
    public void shouldUpdateApplicationInHearingAndRaiseProbationEvent() throws EventStreamException {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withCourtApplications(singletonList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("B")
                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                .build(), hearingId).collect(toList());

        assertThat(((HearingUpdatedWithCourtApplication) events.get(0)).getCourtApplication().getApplicationReference(), is("B"));
        assertThat(((HearingUpdatedWithCourtApplication) events.get(0)).getHearingId(), is(hearingId));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications().get(0).getApplicationReference(), is("B"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getId(), is(hearingId));

    }

    @Test
    public void shouldNotUpdateApplicationWhenHearingIsResulted() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withCourtApplications(singletonList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());
        setField(hearingAggregate, "hearingListingStatus", HearingListingStatus.HEARING_RESULTED);

        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("B")
                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                .build(), hearingId).collect(toList());

        assertThat(events, is(empty()));
        assertThat(hearingAggregate.getHearing().getCourtApplications().get(0).getApplicationReference(), is("A"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deleted", "duplicate"})
    public void shouldNotUpdateApplicationWhenHearingIsDeletedOrDuplicate(final String hearingFlag) {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withCourtApplications(singletonList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());
        setField(hearingAggregate, hearingFlag, true);

        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("B")
                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                .build(), hearingId).collect(toList());

        assertThat(events, is(empty()));
        assertThat(hearingAggregate.getHearing().getCourtApplications().get(0).getApplicationReference(), is("A"));
    }

    @Test
    public void shouldNotUpdateApplicationWhenHearingIsNotKnown() {
        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(randomUUID())
                .build(), randomUUID()).collect(toList());

        assertThat(events, is(empty()));
        assertThat(hearingAggregate.getHearing(), is(nullValue()));
    }

    @Test
    public void shouldRaiseHearingUpdatedWithCourtApplicationWhenHearingHasNoCourtApplications() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(applicationId)
                .build(), hearingId).collect(toList());

        final HearingUpdatedWithCourtApplication hearingUpdatedWithCourtApplication = (HearingUpdatedWithCourtApplication) events.get(0);
        assertThat(hearingUpdatedWithCourtApplication.getHearingId(), is(hearingId));
        assertThat(hearingUpdatedWithCourtApplication.getCourtApplication().getId(), is(applicationId));
        assertThat(hearingAggregate.getHearing().getCourtApplications(), is(nullValue()));
    }

    @Test
    public void shouldRaiseHearingUpdatedWithCourtApplicationWithoutChangingHearingWhenApplicationIsNotOnHearing() {
        final UUID hearingId = randomUUID();
        final UUID applicationOnHearingId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withCourtApplications(singletonList(CourtApplication.courtApplication()
                                .withId(applicationOnHearingId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());

        final UUID editedApplicationId = randomUUID();
        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(editedApplicationId)
                .withApplicationReference("B")
                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                .build(), hearingId).collect(toList());

        final HearingUpdatedWithCourtApplication hearingUpdatedWithCourtApplication = (HearingUpdatedWithCourtApplication) events.get(0);
        assertThat(hearingUpdatedWithCourtApplication.getHearingId(), is(hearingId));
        assertThat(hearingUpdatedWithCourtApplication.getCourtApplication().getId(), is(editedApplicationId));
        assertThat(hearingAggregate.getHearing().getCourtApplications().size(), is(1));
        assertThat(hearingAggregate.getHearing().getCourtApplications().get(0).getId(), is(applicationOnHearingId));
    }

    @ParameterizedTest
    @EnumSource(value = HearingListingStatus.class, names = {"HEARING_RESULTED"}, mode = EnumSource.Mode.EXCLUDE)
    public void shouldUpdateApplicationWhenHearingIsNotResulted(final HearingListingStatus hearingListingStatus) {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withCourtApplications(singletonList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());
        setField(hearingAggregate, "hearingListingStatus", hearingListingStatus);

        final List<Object> events = hearingAggregate.updateApplication(CourtApplication.courtApplication()
                .withId(applicationId)
                .withApplicationReference("B")
                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                .build(), hearingId).collect(toList());

        final HearingUpdatedWithCourtApplication hearingUpdatedWithCourtApplication = (HearingUpdatedWithCourtApplication) events.get(0);
        assertThat(hearingUpdatedWithCourtApplication.getHearingId(), is(hearingId));
        assertThat(hearingUpdatedWithCourtApplication.getCourtApplication().getApplicationReference(), is("B"));
        assertThat(hearingAggregate.getHearing().getCourtApplications().get(0).getApplicationReference(), is("B"));
    }

    @Test
    public void shouldUpdateHearingForAllocationFieldsAndRaiseProbationEvent() throws EventStreamException {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withCourtApplications(asList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());
        sittingDay = ZonedDateTime.now().plusDays(1);
        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .build()
        ).collect(toList());

        assertThat(((HearingUpdatedForAllocationFields) events.get(0)).getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));
    }

    @Test
    public void shouldAddNewApplicationToHearingAndRaiseProbationEvent() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .build())
                .build());
        sittingDay = ZonedDateTime.now().plusDays(1);
        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicationReference("A")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()
        ).collect(toList());

        assertThat(((HearingUpdatedForAllocationFields) events.get(0)).getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications().get(0).getId(), is(applicationId));
    }

    @Test
    public void shouldAddNewApplicationToHearingHasApplicationsAndRaiseProbationEvent() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withCourtApplications(Stream.of(CourtApplication.courtApplication()
                                .withId(randomUUID())
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()).collect(toList()))
                        .build())
                .build());
        sittingDay = ZonedDateTime.now().plusDays(1);
        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicationReference("A")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()
        ).collect(toList());

        assertThat(((HearingUpdatedForAllocationFields) events.get(0)).getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications().get(1).getId(), is(applicationId));
    }

    @Test
    public void shouldAddNewApplicationToHearingWhenExistingApplicationsListIsImmutable() {
        final UUID hearingId = randomUUID();
        final UUID existingApplicationId = randomUUID();
        final UUID newApplicationId = randomUUID();
        final ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withCourtApplications(List.of(CourtApplication.courtApplication()
                                .withId(existingApplicationId)
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()))
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(newApplicationId)
                        .withApplicationReference("B")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()
        ).collect(toList());

        final List<CourtApplication> courtApplications = ((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications();
        assertThat(courtApplications.size(), is(2));
        assertThat(courtApplications.stream().anyMatch(app -> app.getId().equals(existingApplicationId)), is(true));
        assertThat(courtApplications.stream().anyMatch(app -> app.getId().equals(newApplicationId)), is(true));
    }

    @Test
    public void shouldUpdateApplicationToHearingHasApplicationsAndRaiseProbationEvent() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withCourtApplications(Stream.of(CourtApplication.courtApplication()
                                .withId(randomUUID())
                                .withApplicationReference("A")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build(), CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withApplicationReference("C")
                                .withSubject(CourtApplicationParty.courtApplicationParty().build())
                                .build()).collect(toList()))
                        .build())
                .build());
        sittingDay = ZonedDateTime.now().plusDays(1);
        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicationReference("B")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()
        ).collect(toList());

        assertThat(((HearingUpdatedForAllocationFields) events.get(0)).getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications().get(1).getId(), is(applicationId));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtApplications().get(1).getApplicationReference(), is("B"));
    }


    @Test
    public void shouldNotUpdateApplicationToHearingWhenHearingIsNotYetCreated() {
        final UUID applicationId = randomUUID();

        final ZonedDateTime sittingDay = ZonedDateTime.now().plusDays(1);
        final List<Object> events = hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicationReference("B")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()
        ).collect(toList());

        assertThat(events.size(), is(0));


    }

    @Test
    public void shouldUpdateHearingWithNewProsecutionCaseWhenHearingIsExtended() {
        final UUID hearingId = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID defendantId3 = randomUUID();
        final UUID caseId1 = randomUUID();
        final UUID caseId2 = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId1)
                                                .build(),
                                        Defendant.defendant()
                                                .withId(defendantId2)
                                                .build()))).build()))
                        .build()).build());
        final HearingExtendedProcessed hearingExtendedProcessed = HearingExtendedProcessed.hearingExtendedProcessed()
                .withHearingRequest(HearingListingNeeds.hearingListingNeeds()
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId2).withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId3)
                                .build()))).build()))
                        .build())
                .build();
        hearingAggregate.apply(hearingExtendedProcessed);
        final List<Object> objectStream = hearingAggregate.populateHearingToProbationCaseWorker().collect(toList());
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().size(), is(2));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getId(), is(caseId1));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(1).getId(), is(caseId2));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(1).getDefendants().size(), is(1));
    }

    @Test
    public void shouldUpdateVejHearingWithNewProsecutionCaseWhenHearingIsExtended() {
        final UUID hearingId = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID defendantId3 = randomUUID();
        final UUID caseId1 = randomUUID();
        final UUID caseId2 = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId1)
                                                .build(),
                                        Defendant.defendant()
                                                .withId(defendantId2)
                                                .build()))).build()))
                        .build()).build());
        final HearingExtendedProcessed hearingExtendedProcessed = HearingExtendedProcessed.hearingExtendedProcessed()
                .withHearingRequest(HearingListingNeeds.hearingListingNeeds()
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId2).withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId3)
                                .build()))).build()))
                        .build())
                .build();
        hearingAggregate.apply(hearingExtendedProcessed);
        final List<Object> objectStream = hearingAggregate.populateHearingToVEP().collect(toList());
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().size(), is(2));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getId(), is(caseId1));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(1).getId(), is(caseId2));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(1).getDefendants().size(), is(1));
    }

    @Test
    public void shouldUpdateHearingWithNewDefendantWhenHearingIsExtended() {
        final UUID hearingId = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID defendantId3 = randomUUID();
        final UUID caseId1 = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId1)
                                                .build(),
                                        Defendant.defendant()
                                                .withId(defendantId2)
                                                .build()))).build()))
                        .build()).build());
        final HearingExtendedProcessed hearingExtendedProcessed = HearingExtendedProcessed.hearingExtendedProcessed()
                .withHearingRequest(HearingListingNeeds.hearingListingNeeds()
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1).withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId3)
                                .build()))).build()))
                        .build())
                .build();
        hearingAggregate.apply(hearingExtendedProcessed);
        final List<Object> objectStream = hearingAggregate.populateHearingToProbationCaseWorker().collect(toList());
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().size(), is(1));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getId(), is(caseId1));
        assertThat(((HearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getDefendants().size(), is(3));
    }

    @Test
    public void shouldUpdateHearingWithApplicationWhenRepOrderUpdateForHearing() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID subjectId = randomUUID();
        final String laaContractNumber = "LAA123";
        final String orgName = "Org1";
        final String applicationReference = "ABC1234";

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withId(subjectId)
                                .build())
                        .build(),
                        CourtApplication.courtApplication()
                                .withId(randomUUID())
                                .withSubject(CourtApplicationParty.courtApplicationParty()
                                        .withId(subjectId)
                                        .build())
                                .build(),
                        CourtApplication.courtApplication()
                                .withId(randomUUID())
                                .withSubject(CourtApplicationParty.courtApplicationParty()
                                        .withId(randomUUID())
                                        .build())
                                .build())))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final AssociatedDefenceOrganisation associatedDefenceOrganisation = AssociatedDefenceOrganisation.associatedDefenceOrganisation()
                .withDefenceOrganisation(DefenceOrganisation.defenceOrganisation()
                        .withLaaContractNumber(laaContractNumber)
                        .withOrganisation(Organisation.organisation()
                                .withName(orgName)
                                .build())
                        .build())
                .withApplicationReference(applicationReference)
                .withAssociationStartDate(LocalDate.now())
                .withAssociationEndDate(LocalDate.now().plusYears(1))
                .withFundingType(FundingType.REPRESENTATION_ORDER)
                .withIsAssociatedByLAA(true)
                .build();
        hearingAggregate.apply(ApplicationRepOrderUpdatedForHearing.applicationRepOrderUpdatedForHearing()
                .withHearingId(hearingId)
                .withApplicationId(applicationId)
                .withSubjectId(subjectId)
                .withAssociatedDefenceOrganisation(associatedDefenceOrganisation)
                .build());
        hearingAggregate.updateApplicationRepOrder(hearingId, applicationId, subjectId, associatedDefenceOrganisation);
        final Hearing updatedHearing = hearingAggregate.getHearing();
        assertEquals(updatedHearing.getId(), hearingId);
        assertEquals(updatedHearing.getCourtApplications().get(0).getId(), applicationId);
        assertEquals(updatedHearing.getCourtApplications().get(0).getSubject().getId(), subjectId);
        assertEquals(updatedHearing.getCourtApplications().get(0).getSubject().getAssociatedDefenceOrganisation().getFundingType(), FundingType.REPRESENTATION_ORDER);
        assertEquals(updatedHearing.getCourtApplications().get(0).getSubject().getAssociatedDefenceOrganisation().getApplicationReference(), applicationReference);
        assertEquals(updatedHearing.getCourtApplications().get(0).getSubject().getAssociatedDefenceOrganisation().getDefenceOrganisation().getLaaContractNumber(), laaContractNumber);
        assertEquals(updatedHearing.getCourtApplications().get(0).getSubject().getAssociatedDefenceOrganisation().getDefenceOrganisation().getOrganisation().getName(), orgName);

        assertNull(updatedHearing.getCourtApplications().get(1).getSubject().getAssociatedDefenceOrganisation());
        assertNull(updatedHearing.getCourtApplications().get(2).getSubject().getAssociatedDefenceOrganisation());
    }

    @Test
    public void shouldUpdateVejHearingWithNewDefendantWhenHearingIsExtended() {
        final UUID hearingId = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID defendantId3 = randomUUID();
        final UUID caseId1 = randomUUID();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId1)
                                                .build(),
                                        Defendant.defendant()
                                                .withId(defendantId2)
                                                .build()))).build()))
                        .build()).build());
        final HearingExtendedProcessed hearingExtendedProcessed = HearingExtendedProcessed.hearingExtendedProcessed()
                .withHearingRequest(HearingListingNeeds.hearingListingNeeds()
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(caseId1).withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId3)
                                .build()))).build()))
                        .build())
                .build();
        hearingAggregate.apply(hearingExtendedProcessed);
        final List<Object> objectStream = hearingAggregate.populateHearingToVEP().collect(toList());
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().size(), is(1));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getId(), is(caseId1));
        assertThat(((VejHearingPopulatedToProbationCaseworker) objectStream.get(0)).getHearing().getProsecutionCases().get(0).getDefendants().size(), is(3));
    }

    @Test
    public void shouldUpdateListingNumbersOfOffencesOfProsecutionCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                                .withId(caseId1)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(randomUUID())
                                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                                .withId(offenceId1)
                                                                .build(),
                                                        Offence.offence()
                                                                .withId(offenceId2)
                                                                .withListingNumber(11)
                                                                .build())))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                                .withId(offenceId3)
                                                                .build(),
                                                        Offence.offence()
                                                                .withId(offenceId4)
                                                                .withListingNumber(13)
                                                                .build())))
                                                .build()
                                )))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(randomUUID())
                                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                                .withId(randomUUID())
                                                                .build(),
                                                        Offence.offence()
                                                                .withId(randomUUID())
                                                                .withListingNumber(11)
                                                                .build())))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                                .withId(randomUUID())
                                                                .build(),
                                                        Offence.offence()
                                                                .withId(randomUUID())
                                                                .withListingNumber(13)
                                                                .build())))
                                                .build()
                                )))
                                .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateOffencesWithListingNumber(asList(OffenceListingNumbers.offenceListingNumbers()
                        .withOffenceId(offenceId1).withListingNumber(10).build(),
                OffenceListingNumbers.offenceListingNumbers()
                        .withOffenceId(offenceId3).withListingNumber(12).build()
        )).collect(toList());

        ListingNumberUpdated listingNumberUpdated = (ListingNumberUpdated) events.get(0);

        assertThat(listingNumberUpdated.getHearingId(), is(hearingId));
        assertThat(listingNumberUpdated.getOffenceListingNumbers().size(), is(2));
        assertThat(listingNumberUpdated.getOffenceListingNumbers().get(0).getOffenceId(), is(offenceId1));
        assertThat(listingNumberUpdated.getOffenceListingNumbers().get(0).getListingNumber(), is(10));
        assertThat(listingNumberUpdated.getOffenceListingNumbers().get(1).getOffenceId(), is(offenceId3));
        assertThat(listingNumberUpdated.getOffenceListingNumbers().get(1).getListingNumber(), is(12));
        assertThat(listingNumberUpdated.getProsecutionCaseIds().size(), is(1));
        assertThat(listingNumberUpdated.getProsecutionCaseIds().get(0), is(caseId1));
        assertThat(listingNumberUpdated.getCourtApplicationIds(), is(nullValue()));

    }

    @Test
    public void shouldOnlyUpdateWhenHearingIsUnResulted() {
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHasSharedResults(false)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(randomUUID())
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> offences = Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build(),
                Offence.offence().withId(offenceId).withOffenceCode(offenceCode).withOffenceTitle("SexualOffence1").build()
        ).collect(Collectors.toList());

        final List<Offence> newOffences = Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build()
        ).collect(Collectors.toList());

        List<Object> events = hearingAggregate.updateOffence(defendantId, offences, newOffences).collect(toList());
        final HearingOffencesUpdatedV2 hearingOffencesUpdated = (HearingOffencesUpdatedV2) events.get(0);
        assertThat(hearingOffencesUpdated.getHearingId(), is(hearingId));
        List<Offence> offencesInHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
        assertThat(offencesInHearing.size(), is(2));

    }

    @Test
    public void shouldOnlyUpdateWhenHearingHasNoSetWithHasSharedResult() {
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(randomUUID())
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> offences = Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build(),
                Offence.offence().withId(offenceId).withOffenceCode(offenceCode).withOffenceTitle("SexualOffence1").build()
        ).collect(Collectors.toList());

        final List<Offence> newOffences  =  Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build()
        ).collect(Collectors.toList());

        List<Object> events = hearingAggregate.updateOffence(defendantId, offences, newOffences).collect(toList());
        final HearingOffencesUpdatedV2 hearingOffencesUpdated = (HearingOffencesUpdatedV2)events.get(0);
        assertThat(hearingOffencesUpdated.getHearingId(), is(hearingId));
        List<Offence> offencesInHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
        assertThat(offencesInHearing.size(), is(2));

    }

    @Test
    public void ShouldUpdateOffencesOfDefendantInAggregateStateForTheSameDefendant(){
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).withOrderIndex(1).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).withOrderIndex(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> offences  =  Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOrderIndex(2).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build(),
                Offence.offence().withId(offenceId).withOffenceCode(offenceCode).withOrderIndex(1).withOffenceTitle("SexualOffence1").build()
        ).collect(Collectors.toList());

        final List<Offence> newOffences  =  Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOrderIndex(2).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build()
        ).collect(Collectors.toList());


        List<Object> events = hearingAggregate.updateOffence(defendantId, offences, newOffences).collect(toList());
        final HearingOffencesUpdatedV2 hearingOffencesUpdated = (HearingOffencesUpdatedV2)events.get(0);
        assertThat(hearingOffencesUpdated.getHearingId(), is(hearingId));
        List<Offence> offencesOfDef1InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
        assertThat(offencesOfDef1InHearing.size(), is(2));
        assertThat(offencesOfDef1InHearing.get(0).getId(), is(offenceId));
        assertThat(offencesOfDef1InHearing.get(0).getOffenceTitle(), is("SexualOffence1"));
        assertThat(offencesOfDef1InHearing.get(1).getId(), not(is(offenceId)));
        assertThat(offencesOfDef1InHearing.get(1).getOffenceTitle(), is("RegularOffence1"));


        List<Offence> offencesOfDef2InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences();
        assertThat(offencesOfDef2InHearing.size(), is(1));
        assertThat(offencesOfDef2InHearing.get(0).getId(), not(is(offenceId)));
        assertThat(offencesOfDef2InHearing.get(0).getOffenceTitle(), is(nullValue()));
    }

    @Test
    public void ShouldUpdateOffencesOfDefendantInAggregateStateForTheSameDefendantForOnlyUpdatedOffences(){
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).withOrderIndex(1)
                                                        .withSeedingHearing(SeedingHearing.seedingHearing().build()).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).withOrderIndex(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> offences  =  Stream.of(
                Offence.offence().withId(offenceId).withOffenceCode(offenceCode).withOrderIndex(1).withOffenceTitle("SexualOffence1").build()
        ).collect(Collectors.toList());


        List<Object> events = hearingAggregate.updateOffence(defendantId, offences, null).collect(toList());
        final HearingOffencesUpdatedV2 hearingOffencesUpdated = (HearingOffencesUpdatedV2)events.get(0);
        assertThat(hearingOffencesUpdated.getHearingId(), is(hearingId));
        List<Offence> offencesOfDef1InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
        assertThat(offencesOfDef1InHearing.size(), is(1));
        assertThat(offencesOfDef1InHearing.get(0).getId(), is(offenceId));
        assertThat(offencesOfDef1InHearing.get(0).getOffenceTitle(), is("SexualOffence1"));
        assertThat(offencesOfDef1InHearing.get(0).getSeedingHearing(), is(notNullValue()));

        List<Offence> offencesOfDef2InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences();
        assertThat(offencesOfDef2InHearing.size(), is(1));
        assertThat(offencesOfDef2InHearing.get(0).getId(), not(is(offenceId)));
        assertThat(offencesOfDef2InHearing.get(0).getOffenceTitle(), is(nullValue()));
    }

    @Test
    public void ShouldAddOffencesOfDefendantInAggregateStateForTheSameDefendantForOnlyNewOffences(){
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).withOrderIndex(1).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).withOrderIndex(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> newOffences  =  Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOrderIndex(2).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build()
        ).collect(Collectors.toList());


        List<Object> events = hearingAggregate.updateOffence(defendantId, null, newOffences).collect(toList());
        final HearingOffencesUpdatedV2 hearingOffencesUpdated = (HearingOffencesUpdatedV2)events.get(0);
        assertThat(hearingOffencesUpdated.getHearingId(), is(hearingId));
        List<Offence> offencesOfDef1InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
        assertThat(offencesOfDef1InHearing.size(), is(2));
        assertThat(offencesOfDef1InHearing.get(0).getId(), is(offenceId));
        assertThat(offencesOfDef1InHearing.get(1).getId(), not(is(offenceId)));
        assertThat(offencesOfDef1InHearing.get(1).getOffenceTitle(), is("RegularOffence1"));


        List<Offence> offencesOfDef2InHearing = hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences();
        assertThat(offencesOfDef2InHearing.size(), is(1));
        assertThat(offencesOfDef2InHearing.get(0).getId(), not(is(offenceId)));
        assertThat(offencesOfDef2InHearing.get(0).getOffenceTitle(), is(nullValue()));
    }

    @Test
    public void shouldNotUpdateWhenHearingIfOffenceIsNotInHearing() {
        final UUID hearingId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final String offenceCode = new StringGenerator().next();
        final String YOUTH_RESTRICTION = "Section 49 of the Children and Young Persons Act 1933 applies";

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHasSharedResults(false)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now())
                                .withCourtRoomId(randomUUID()).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .withJudiciary(singletonList(JudicialRole.judicialRole().build()))
                        .withProsecutionCases(Lists.newArrayList(ProsecutionCase.prosecutionCase().withId(randomUUID())
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                                .withId(defendantId)
                                                .withMasterDefendantId(defendantId)
                                                .withOffences(singletonList(Offence.offence().withId(offenceId).withListingNumber(1).build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withId(randomUUID())
                                                .withMasterDefendantId(randomUUID())
                                                .withOffences(singletonList(Offence.offence().withId(randomUUID()).withListingNumber(1).build()))
                                                .build()))).build()))
                        .build()).build());

        final List<Offence> offences = Stream.of(
                Offence.offence().withId(randomUUID()).withOffenceCode(randomUUID().toString()).withOffenceTitle("RegularOffence1").withReportingRestrictions(Collections.singletonList(ReportingRestriction.reportingRestriction().withId(randomUUID()).withLabel(YOUTH_RESTRICTION).withOrderedDate(LocalDate.now()).build())).build()
        ).collect(Collectors.toList());

        List<Object> events = hearingAggregate.updateOffence(defendantId, offences, null).collect(toList());
        assertThat(events.isEmpty(), is(true));

    }

    @Test
    public void ShouldUpdateOffencesOfDefendantInAggregateStateForTheSameDefendant1(){
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicant(CourtApplicationParty.courtApplicationParty()
                                .withId(defendantId)
                                .withMasterDefendant(MasterDefendant.masterDefendant().withMasterDefendantId(defendantId)
                                        .withPersonDefendant(PersonDefendant.personDefendant()
                                                .withPersonDetails(Person.person()
                                                        .withAddress(Address.address()
                                                                .withAddress1("address1")
                                                                .build())
                                                        .build())
                                                .build())
                                        .build())
                                .withPersonDetails(Person.person()
                                        .withAddress(Address.address()
                                                .withAddress1("address1")
                                                .build())
                                        .build())
                                .build())
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withId(defendantId)
                                .withMasterDefendant(MasterDefendant.masterDefendant().withMasterDefendantId(defendantId)
                                        .withPersonDefendant(PersonDefendant.personDefendant()
                                                .withPersonDetails(Person.person()
                                                        .withAddress(Address.address()
                                                                .withAddress1("address1")
                                                                .build())
                                                        .build())
                                                .build())
                                        .build())
                                .withPersonDetails(Person.person()
                                        .withAddress(Address.address()
                                                .withAddress1("address1")
                                                .build())
                                        .build())
                                .build())
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate()
                .withId(defendantId)
                .withProsecutionCaseId(randomUUID())
                .withMasterDefendantId(defendantId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person().withAddress(Address.address().withAddress1("addressNew").build()).build())
                        .build())
                .build();

        List<Object> events = hearingAggregate.updateApplicationHearing(defendantUpdate).collect(toList());
        final ApplicationHearingDefendantUpdated applicationHearingDefendantUpdated = (ApplicationHearingDefendantUpdated)events.get(0);
        final CourtApplication courtApplication = applicationHearingDefendantUpdated.getHearing().getCourtApplications().get(0);
        assertThat(applicationHearingDefendantUpdated.getHearing().getId(), is(hearingId));
        assertThat(courtApplication.getApplicant().getMasterDefendant().getPersonDefendant().getPersonDetails().getAddress().getAddress1(), is("addressNew"));
        assertThat(courtApplication.getApplicant().getUpdatedOn(), is(notNullValue()));

    }

    @Test
    public void shouldUpdateVerdictOfOffencesOfProsecutionCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId1)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId3)
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId4)
                                                        .withListingNumber(13)
                                                        .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId3)
                .withVerdictType(VerdictType.verdictType().withCategoryType("categoryType").withId(randomUUID()).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getVerdict(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getVerdict().getVerdictType().getCategoryType(), is("categoryType"));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getId(), is(offenceId4));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getVerdict(), is(nullValue()));
    }


    @Test
    public void shouldDeleteVerdictOfOffencesOfProsecutionCaseForIsDeletedTrue() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId1)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId3)
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId4)
                                                        .withListingNumber(13)
                                                        .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId3)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("cateogry").withCategoryType("categoryType").build())
                .withIsDeleted(true).build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getVerdict(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getVerdict(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getId(), is(offenceId4));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getVerdict(), is(nullValue()));
    }

    @Test
    public void shouldNotDeleteVerdictOfOffencesOfProsecutionCaseForIsDeletedFalse() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId1)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId3)
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId4)
                                                        .withListingNumber(13)
                                                        .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId3)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("cateogry").withCategoryType("categoryType").build())
                .withIsDeleted(false).build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getVerdict(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getVerdict(), is(notNullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getId(), is(offenceId4));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getVerdict(), is(nullValue()));
    }

    @Test
    public void shouldUpdateClearVerdictOfOffencesOfProsecutionCaseForIsDeletedNull() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId1)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId3)
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId4)
                                                        .withListingNumber(13)
                                                        .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId3)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("cateogry").withCategoryType("categoryType").build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getVerdict(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getVerdict(), is(notNullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getId(), is(offenceId4));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getVerdict(), is(nullValue()));
    }


    @Test
    public void shouldProsecutionCaseDefendantListingStatusChangedV2EventEmittedWithHearingListingStatusWhenHearingResultedForApplication() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingForApplicationCreatedV2.hearingForApplicationCreatedV2().withHearing(hearing).withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING).build());

        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        ProsecutionCaseDefendantListingStatusChangedV2 prosecutionCaseDefendantListingStatusChangedV2 = (ProsecutionCaseDefendantListingStatusChangedV2) events.stream().filter(e -> e instanceof ProsecutionCaseDefendantListingStatusChangedV2).findFirst().get();

        assertThat(prosecutionCaseDefendantListingStatusChangedV2.getHearing().getId(), is(hearingId));

        assertThat(prosecutionCaseDefendantListingStatusChangedV2.getHearingListingStatus(), is(HearingListingStatus.HEARING_RESULTED));
    }


    @Test
    public void shouldUpdateVerdictOfOffencesOfCourtApplicationCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId2)
                .withVerdictType(VerdictType.verdictType().withCategoryType("categoryType").withId(randomUUID()).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getVerdict().getVerdictType(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getVerdict().getOffenceId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getVerdict().getVerdictType().getCategoryType(), is("categoryType"));
    }

    @Test
    public void shouldUpdateClearVerdictOfOffencesOfCourtApplicationCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId2)
                        .withIsDeleted(true)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("cateogry").withCategoryType("categoryType").build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getVerdict().getVerdictType(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getVerdict(), is(nullValue()));
    }

    @Test
    public void shouldTestHearingListingStatusAfterHearingInitiate() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID defenceCounselId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final List<Object> events = hearingAggregate.addDefenceCounselToHearing(DefenceCounsel.defenceCounsel()
                .withId(defenceCounselId)
                .withFirstName("FirstName")
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels().get(0).getId(), is(defenceCounselId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels().get(0).getFirstName(), is("FirstName"));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearingListingStatus(), is(HearingListingStatus.HEARING_INITIALISED));

    }

    @Test
    public void shouldNotUpdateVerdictOfCourtApplicationCaseWhenOffenceIsNotLinked() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId2)
                .withVerdictType(VerdictType.verdictType().withCategoryType("categoryType").build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder(), is(nullValue()));

    }

    @Test
    public void shouldUpdateVerdictOfOffencesOfCourtOrderOfCourtApplication() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtOrder(CourtOrder.courtOrder()
                                .withCourtOrderOffences(asList(CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                        .build())
                                                .build(),
                                        CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())
                                                .build()))
                                .build())
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId2)
                .withVerdictType(VerdictType.verdictType().withCategoryType("categoryType").withId(randomUUID()).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getVerdict().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getVerdict().getVerdictType(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getVerdict().getOffenceId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getVerdict().getVerdictType().getCategoryType(), is("categoryType"));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases(), is(nullValue()));

    }

    @Test
    public void shouldNotUpdateVerdictOfCourtOrderOfCourtApplicationWhenCourtOrderIsNotLinkedWithOffences() {
        final UUID hearingId = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtOrder(CourtOrder.courtOrder()
                                .withId(randomUUID())
                                .build())
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withOffenceId(offenceId2)
                .withVerdictType(VerdictType.verdictType().withCategoryType("categoryType").build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases(), is(nullValue()));

    }

    @Test
    public void shouldUpdateVerdictOfCourtApplication() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();


        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithVerdict(Verdict.verdict()
                .withApplicationId(applicationId)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategoryType("categoryType").build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getVerdict().getVerdictType().getCategoryType(), is("categoryType"));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases(), is(nullValue()));


    }

    @Test
    public void shouldUpdatePleaOfCourtApplication() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();


        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withApplicationId(applicationId)
                .withPlea(Plea.plea().withApplicationId(applicationId)
                        .withPleaValue(GUILTY)
                        .build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getPlea().getPleaValue(), is(GUILTY));

    }

    @Test
    public void shouldUpdatePleaOfOffencesOfProsecutionCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID caseId1 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId1)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build(),
                                Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId3)
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId4)
                                                        .withListingNumber(13)
                                                        .build())))
                                        .build()
                        )))
                        .build()
                )))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId3)
                .withPlea(Plea.plea().withPleaValue(GUILTY).withOffenceId(offenceId3).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getPlea().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getPlea(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getPlea().getOffenceId(), is(offenceId3));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(0).getPlea().getPleaValue(), is(GUILTY));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getId(), is(offenceId4));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(1).getOffences().get(1).getPlea(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications(), is(nullValue()));

    }

    @Test
    public void shouldUpdatePleaOfOffencesOfCourtApplicationCase() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId2)
                .withPlea(Plea.plea().withOffenceId(offenceId2).withPleaValue(GUILTY).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getPlea().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getPlea().getPleaValue(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getPlea().getOffenceId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(1).getPlea().getPleaValue(), is(GUILTY));
    }

    @Test
    public void shouldUpdatePleaOfOffencesWhenCourtApplicationCaseDoesNotHAveOffences() {

        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID caseId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(randomUUID())
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()
                        )))
                        .build()
                )))
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(caseId)
                                .withProsecutionCaseIdentifier(ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                                        .withCaseURN("ASBC09834")
                                        .build())
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId2)
                .withPlea(Plea.plea().withOffenceId(offenceId2).withPleaValue(GUILTY).build())
                .build()).collect(toList());
        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getPlea().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getPlea().getPleaValue(), is(GUILTY));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getId(), is(applicationId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences(), is(nullValue()));


    }


    @Test
    public void shouldUpdatePleaWhenCourtApplicationIsLinkedWithHearing() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID caseId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                                .withId(caseId)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build()
                                )))
                                .build()
                        )))
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .build())
                .build());
        sittingDay = ZonedDateTime.now().plusDays(1);
        hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .withCourtApplication(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withApplicationReference("A")
                        .withSubject(CourtApplicationParty.courtApplicationParty().build())
                        .build())
                .build()

        ).collect(toList());

        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId2)
                .withApplicationId(applicationId)
                .withPlea(Plea.plea().withOffenceId(offenceId2).withApplicationId(applicationId).withPleaValue(GUILTY).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getPlea().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getId(), is(applicationId));


    }


    @Test
    public void shouldNotUpdatePleaWhenCourtApplicationIsNotLinkedWithHearing() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID caseId = randomUUID();
        ZonedDateTime sittingDay = ZonedDateTime.now();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                        .withType(HearingType.hearingType().withDescription("Statement").build())
                        .withCourtCentre(CourtCentre.courtCentre().withCode("A001").build())
                        .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                                .withId(caseId)
                                .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                        .withId(randomUUID())
                                        .withOffences(new ArrayList<>(asList(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                        .build(),
                                                Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())))
                                        .build()
                                )))
                                .build()
                        )))
                        .withHearingLanguage(HearingLanguage.ENGLISH)
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId2)
                .withApplicationId(applicationId)
                .withPlea(Plea.plea().withOffenceId(offenceId2).withApplicationId(applicationId).withPleaValue(GUILTY).build())
                .build()).collect(toList());

        assertThat(events.size(), is(0));

    }

    @Test
    public void shouldUpdatePleaOfOffencesOfCourtOrderOfCourtApplication() {
        final UUID hearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID applicationId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtOrder(CourtOrder.courtOrder()
                                .withCourtOrderOffences(asList(CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(offenceId1)
                                                        .withPlea(Plea.plea().withOffenceId(offenceId1).build())
                                                        .build())
                                                .build(),
                                        CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(offenceId2)
                                                        .withListingNumber(11)
                                                        .build())
                                                .build()))
                                .build())
                        .build()))
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());
        final List<Object> events = hearingAggregate.updateHearingWithPlea(PleaModel.pleaModel()
                .withOffenceId(offenceId2)
                .withPlea(Plea.plea().withOffenceId(offenceId2).withPleaValue(GUILTY).build())
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getPlea().getOffenceId(), is(offenceId1));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getPlea().getPleaValue(), is(nullValue()));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getPlea().getOffenceId(), is(offenceId2));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(1).getOffence().getPlea().getPleaValue(), is(GUILTY));
    }

    @Test
    public void shouldAddNewDefenceCounsel() {
        final UUID defenceCounselId = randomUUID();
        final UUID hearingId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final List<Object> events = hearingAggregate.addDefenceCounselToHearing(DefenceCounsel.defenceCounsel()
                .withId(defenceCounselId)
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);
        HearingDefenceCounselAdded hearingDefenceCounselAdded = (HearingDefenceCounselAdded) events.get(0);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels().get(0).getId(), is(defenceCounselId));

        assertThat(hearingDefenceCounselAdded.getHearingId(), is(hearingId));
        assertThat(hearingDefenceCounselAdded.getDefenceCounsel().getId(), is(defenceCounselId));

    }

    @Test
    public void shouldUpdateNewDefenceCounsel() {
        final UUID defenceCounselId = randomUUID();
        final UUID hearingId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withDefenceCounsels(singletonList(DefenceCounsel.defenceCounsel()
                        .withId(defenceCounselId)
                        .build()))
                .build();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final List<Object> events = hearingAggregate.updateHearingWithDefenceCounsel(DefenceCounsel.defenceCounsel()
                .withId(defenceCounselId)
                .withFirstName("FirstName")
                .build()).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels().get(0).getId(), is(defenceCounselId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels().get(0).getFirstName(), is("FirstName"));

        HearingDefenceCounselUpdated hearingDefenceCounselUpdated = (HearingDefenceCounselUpdated) events.get(0);
        assertThat(hearingDefenceCounselUpdated.getHearingId(), is(hearingId));
        assertThat(hearingDefenceCounselUpdated.getDefenceCounsel().getId(), is(defenceCounselId));
        assertThat(hearingDefenceCounselUpdated.getDefenceCounsel().getFirstName(), is("FirstName"));
    }

    // This is for DLQs
    @Test
    public void shouldRemoveDefenceCounselWhenDefenceCounselListIsNull() {
        final UUID defenceCounselId = randomUUID();
        final UUID hearingId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final List<Object> events = hearingAggregate.removeDefenceCounselFromHearing(defenceCounselId).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels(), is(nullValue()));

        HearingDefenceCounselRemoved hearingDefenceCounselRemoved = (HearingDefenceCounselRemoved) events.get(0);

        assertThat(hearingDefenceCounselRemoved.getHearingId(), is(hearingId));
        assertThat(hearingDefenceCounselRemoved.getId(), is(defenceCounselId));
    }

    @Test
    public void shouldRemoveNewDefenceCounsel() {
        final UUID defenceCounselId = randomUUID();
        final UUID hearingId = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withDefenceCounsels(singletonList(DefenceCounsel.defenceCounsel()
                        .withId(defenceCounselId)
                        .build()))
                .build();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final List<Object> events = hearingAggregate.removeDefenceCounselFromHearing(defenceCounselId).collect(toList());

        ProsecutionCaseDefendantListingStatusChanged prosecutionCaseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChanged) events.get(1);

        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getId(), is(hearingId));
        assertThat(prosecutionCaseDefendantListingStatusChanged.getHearing().getDefenceCounsels(), is(nullValue()));

        HearingDefenceCounselRemoved hearingDefenceCounselRemoved = (HearingDefenceCounselRemoved) events.get(0);

        assertThat(hearingDefenceCounselRemoved.getHearingId(), is(hearingId));
        assertThat(hearingDefenceCounselRemoved.getId(), is(defenceCounselId));
    }

    @Test
    public void shouldGetHearingType() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final ZonedDateTime inputDate = ZonedDateTime.now();

        final Hearing hearing = getHearing(caseId, defendantId, inputDate, false);
        createHearingInitiated(hearing);

        final HearingType hearingType = hearingAggregate.getHearingType();
        assertThat(hearingType.getDescription(), is("First hearing"));
    }

    @Test
    public void shouldGetHearingDate() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final ZonedDateTime inputDate = ZonedDateTime.now();

        final Hearing hearing = getHearing(caseId, defendantId, inputDate, false);
        createHearingInitiated(hearing);

        final ZonedDateTime hearingDate = hearingAggregate.getHearingDate();
        assertThat(hearingDate, is(inputDate));
    }

    @Test
    public void shouldGenerateOpaPublicListNotice() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, false);
        createHearingInitiated(hearing);
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);

        final Stream<Object> eventStream = hearingAggregate.generateOpaPublicListNotice(prosecutionCase, defendantId, LocalDate.now());
        final Optional<OpaPublicListNoticeGenerated> event = eventStream.map(OpaPublicListNoticeGenerated.class::cast).findFirst();

        assertThat(event.isPresent(), is(true));
        assertThat(event.get().getOpaNotice(), is(notNullValue()));
    }

    @Test
    public void shouldGenerateOpaPressListNotice() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, false);
        createHearingInitiated(hearing);
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final OnlinePleasAllocation pleasAllocation = OnlinePleasAllocation.onlinePleasAllocation().build();

        final Stream<Object> eventStream = hearingAggregate.generateOpaPressListNotice(prosecutionCase, defendantId, pleasAllocation, LocalDate.now());
        final Optional<OpaPressListNoticeGenerated> event = eventStream.map(OpaPressListNoticeGenerated.class::cast).findFirst();

        assertThat(event.isPresent(), is(true));
        assertThat(event.get().getOpaNotice(), is(notNullValue()));
    }

    @Test
    public void shouldGenerateOpaResultListNotice() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, false);
        createHearingInitiated(hearing);
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);

        final Stream<Object> eventStream = hearingAggregate.generateOpaResultListNotice(prosecutionCase, defendantId, LocalDate.now());
        final Optional<OpaResultListNoticeGenerated> event = eventStream.map(OpaResultListNoticeGenerated.class::cast).findFirst();

        assertThat(event.isPresent(), is(true));
        assertThat(event.get().getOpaNotice(), is(notNullValue()));
    }

    @Test
    public void shouldCheckIsPublicListNoticeAlreadySent() {
        final UUID defendantId = randomUUID();

        final Map<UUID, Set<LocalDate>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaPublicListNoticesSent", noticeSentMap);

        final boolean noticeAlreadySent = hearingAggregate.isPublicListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(noticeAlreadySent, is(false));
    }

    @Test
    public void shouldCheckIsPublicListNoticeAlreadySentWhenNoticeAlreadySent() {
        final UUID defendantId = randomUUID();
        final Map<UUID, Set<LocalDate>> noticeSentMap = getNoticeSentMap(defendantId);

        setField(hearingAggregate, "opaPublicListNoticesSent", noticeSentMap);

        final boolean noticeAlreadySent = hearingAggregate.isPublicListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(noticeAlreadySent, is(true));
    }

    @Test
    public void shouldCheckIsPressListNoticeAlreadySent() {
        final UUID defendantId = randomUUID();

        final Map<UUID, Set<LocalDate>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaPressListNoticesSent", noticeSentMap);

        final boolean noticeAlreadySent = hearingAggregate.isPressListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(noticeAlreadySent, is(false));
    }

    @Test
    public void shouldCheckIsPressListNoticeAlreadySentWhenNoticeAlreadySent() {
        final UUID defendantId = randomUUID();
        final Map<UUID, Set<LocalDate>> noticeSentMap = getNoticeSentMap(defendantId);

        setField(hearingAggregate, "opaPressListNoticesSent", noticeSentMap);

        final boolean noticeAlreadySent = hearingAggregate.isPressListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(noticeAlreadySent, is(true));
    }

    @Test
    public void shouldCheckIsResultListNoticeAlreadySent() {
        final UUID defendantId = randomUUID();

        final Map<UUID, Set<LocalDate>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaResultListNoticesSent", noticeSentMap);

        final boolean resultListNoticeAlreadySent = hearingAggregate.isResultListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(resultListNoticeAlreadySent, is(false));
    }

    @Test
    public void shouldCheckIsResultListNoticeAlreadySentWhenNoticeAlreadySent() {
        final UUID defendantId = randomUUID();
        final Map<UUID, Set<LocalDate>> noticeSentMap = getNoticeSentMap(defendantId);

        setField(hearingAggregate, "opaResultListNoticesSent", noticeSentMap);

        final boolean resultListNoticeAlreadySent = hearingAggregate.isResultListNoticeAlreadySent(defendantId, LocalDate.now());

        assertThat(resultListNoticeAlreadySent, is(true));
    }

    @Test
    public void shouldDeactivatePublicListNotice() {
        final UUID defendantId = randomUUID();
        final OpaPublicListNoticeDeactivated event = OpaPublicListNoticeDeactivated.opaPublicListNoticeDeactivated().withDefendantId(defendantId).build();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaPublicListNoticesSent", noticeSentMap);

        hearingAggregate.apply(event);

        assertThat(noticeSentMap.containsKey(defendantId), is(false));
    }

    @Test
    public void shouldDeactivatePressListNotice() {
        final UUID defendantId = randomUUID();
        final OpaPressListNoticeDeactivated event = OpaPressListNoticeDeactivated.opaPressListNoticeDeactivated().withDefendantId(defendantId).build();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaPressListNoticesSent", noticeSentMap);

        hearingAggregate.apply(event);

        assertThat(noticeSentMap.containsKey(defendantId), is(false));
    }

    @Test
    public void shouldDeactivateResultListNotice() {
        final UUID defendantId = randomUUID();
        final OpaResultListNoticeDeactivated event = OpaResultListNoticeDeactivated.opaResultListNoticeDeactivated().withDefendantId(defendantId).build();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, emptySet());

        setField(hearingAggregate, "opaResultListNoticesSent", noticeSentMap);

        hearingAggregate.apply(event);

        assertThat(noticeSentMap.containsKey(defendantId), is(false));
    }

    @Test
    public void shouldCheckOpaPublicListCriteriaSuccess() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, false);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPublicListCriteria(defendantId, requestDate);

        assertThat(result, is(true));
    }

    @Test
    public void shouldCheckOpaPublicListCriteriaWithYouthDefendant() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), true, false);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPublicListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldCheckOpaPublicListCriteriaWithResultShared() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, true);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPublicListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldCheckOpaPublicListCriteriaWithSameHearingDateAndRequestDate() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now(), false, false);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPublicListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldCheckOpaPressListCriteriaSuccess() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false, false);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPressListCriteria(requestDate);

        assertThat(result, is(true));
    }

    @Test
    public void shouldCheckOpaPressListCriteriaWithRequestDateSameAsHearingDate() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now(), false, false);
        createHearingInitiated(hearing);

        final boolean result = hearingAggregate.checkOpaPressListCriteria(requestDate);

        assertThat(result, is(false));
    }
    @Test
    public void shouldCheckOpaPressListCriteriaWithResultShared() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false);
        createHearingResulted(ZonedDateTime.now(), hearing);

        final boolean result = hearingAggregate.checkOpaPressListCriteria(requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldCheckOpaResultListCriteriaSuccess() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false);
        createHearingResulted(ZonedDateTime.now(), hearing);


        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(true));
    }
    @Test
    public void shouldCheckOpaResultListCriteriaWithoutResultNotShared() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false);
        createHearingResulted(null, hearing);

        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }


    @Test
    public void shouldCheckOpaResultListCriteriaWithYouth() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), true);
        createHearingResulted(ZonedDateTime.now(), hearing);

        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(false));

    }

    @Test
    public void shouldCheckOpaResultListCriteriaSuccessWith4daysAfterResulted() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false);
        createHearingResulted(ZonedDateTime.now().minusDays(4), hearing);

        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(true));
    }

    @Test
    public void shouldCheckOpaResultListCriteriaWith5daysAfterResulted() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();

        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now().plusDays(1), false);
        createHearingResulted(ZonedDateTime.now().minusDays(5), hearing);

        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldCheckOpaResultListCriteriaWithResultedOnHearingDate() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate requestDate = LocalDate.now();
        final Hearing hearing = getHearing(caseId, defendantId, ZonedDateTime.now(), false);
        createHearingResulted(ZonedDateTime.now(), hearing);

        final boolean result = hearingAggregate.checkOpaResultListCriteria(defendantId, requestDate);

        assertThat(result, is(false));
    }

    @Test
    public void shouldBuildDeactivateOpaPublicListNoticeEvent() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();

        final Stream<Object> eventStream = hearingAggregate.generateDeactivateOpaPublicListNotice(caseId, defendantId, hearingId);
        final Optional<OpaPublicListNoticeDeactivated> optionalEvent = eventStream.map(OpaPublicListNoticeDeactivated.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaPublicListNoticeDeactivated event = optionalEvent.get();
        assertThat(event.getCaseId(), is(caseId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
    }

    @Test
    public void shouldBuildDeactivateOpaPressListNoticeEvent() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();

        final Stream<Object> eventStream = hearingAggregate.generateDeactivateOpaPressListNotice(caseId, defendantId, hearingId);
        final Optional<OpaPressListNoticeDeactivated> optionalEvent = eventStream.map(OpaPressListNoticeDeactivated.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaPressListNoticeDeactivated event = optionalEvent.get();
        assertThat(event.getCaseId(), is(caseId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
    }

    @Test
    public void shouldBuildDeactivateOpaResultListNoticeEvent() {
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();

        final Stream<Object> eventStream = hearingAggregate.generateDeactivateOpaResultListNotice(caseId, defendantId, hearingId);
        final Optional<OpaResultListNoticeDeactivated> optionalEvent = eventStream.map(OpaResultListNoticeDeactivated.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaResultListNoticeDeactivated event = optionalEvent.get();
        assertThat(event.getCaseId(), is(caseId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
    }

    @Test
    public void shouldAddOpaPublicListNoticeEvent() {
        final UUID notificationId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();
        final LocalDate triggerDate = LocalDate.now();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();

        setField(hearingAggregate, "opaPublicListNoticesSent", noticeSentMap);

        final Stream<Object> eventStream = hearingAggregate.opaPublicListNoticeSent(notificationId, hearingId, defendantId, triggerDate);
        final Optional<OpaPublicListNoticeSent> optionalEvent = eventStream.map(OpaPublicListNoticeSent.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaPublicListNoticeSent event = optionalEvent.get();
        assertThat(event.getNotificationId(), is(notificationId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
        assertThat(event.getTriggerDate(), is(triggerDate));

        hearingAggregate.opaPublicListNoticeSent(notificationId, hearingId, defendantId, LocalDate.now().minusDays(1));

        final Set<Object> objects = noticeSentMap.get(defendantId);
        assertThat(objects.size(), is(2));
    }

    @Test
    public void shouldAddOpaPressListNoticeEvent() {
        final UUID notificationId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();
        final LocalDate triggerDate = LocalDate.now();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();

        setField(hearingAggregate, "opaPressListNoticesSent", noticeSentMap);

        final Stream<Object> eventStream = hearingAggregate.opaPressListNoticeSent(notificationId, hearingId, defendantId, triggerDate);
        final Optional<OpaPressListNoticeSent> optionalEvent = eventStream.map(OpaPressListNoticeSent.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaPressListNoticeSent event = optionalEvent.get();
        assertThat(event.getNotificationId(), is(notificationId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
        assertThat(event.getTriggerDate(), is(triggerDate));

        hearingAggregate.opaPressListNoticeSent(notificationId, hearingId, defendantId, LocalDate.now().minusDays(1));

        final Set<Object> objects = noticeSentMap.get(defendantId);
        assertThat(objects.size(), is(2));
    }

    @Test
    public void shouldAddOpaResultListNoticeEvent() {
        final UUID notificationId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID hearingId = randomUUID();
        final LocalDate triggerDate = LocalDate.now();

        final Map<UUID, Set<Object>> noticeSentMap = new HashMap<>();

        setField(hearingAggregate, "opaResultListNoticesSent", noticeSentMap);

        final Stream<Object> eventStream = hearingAggregate.opaResultListNoticeSent(notificationId, hearingId, defendantId, triggerDate);
        final Optional<OpaResultListNoticeSent> optionalEvent = eventStream.map(OpaResultListNoticeSent.class::cast).findFirst();

        assertThat(optionalEvent.isPresent(), is(true));
        final OpaResultListNoticeSent event = optionalEvent.get();
        assertThat(event.getNotificationId(), is(notificationId));
        assertThat(event.getDefendantId(), is(defendantId));
        assertThat(event.getHearingId(), is(hearingId));
        assertThat(event.getTriggerDate(), is(triggerDate));

        hearingAggregate.opaResultListNoticeSent(notificationId, hearingId, defendantId, LocalDate.now().minusDays(1));

        final Set<Object> objects = noticeSentMap.get(defendantId);
        assertThat(objects.size(), is(2));
    }

    @Test
    public void shouldRaiseRelatedHearingAndStatusChangeEventWithMultipleCaseAndOneDefendantAndOffences() {
        final Optional<JsonObject> relatedHearingRequestedJsonObject =
                Optional.of(getJsonObjectResponseFromJsonResource("json/progression.event.related-hearing-requested.json"));

        final RelatedHearingRequested extendHearingRequested = jsonObjectToObjectConverter.convert(relatedHearingRequestedJsonObject.get(), RelatedHearingRequested.class);
        final UUID seedingHearingId = extendHearingRequested.getSeedingHearing().getSeedingHearingId();
        final UpdateRelatedHearingCommand updateRelatedHearingCommand = UpdateRelatedHearingCommand.updateRelatedHearingCommand()
                .withHearingRequest(extendHearingRequested.getHearingRequest())
                .withIsAdjourned(extendHearingRequested.getIsAdjourned())
                .withSeedingHearing(extendHearingRequested.getSeedingHearing())
                .withShadowListedOffences(extendHearingRequested.getShadowListedOffences())
                .build();
        final HearingListingNeeds hearingListingNeeds = updateRelatedHearingCommand.getHearingRequest();

        final Optional<JsonObject> hearingJsonObject =
                Optional.of(getJsonObjectResponseFromJsonResource("json/progression-hearing.json"));
        final Hearing hearing = jsonObjectToObjectConverter.convert(hearingJsonObject.get(), Hearing.class);

        final HearingListingStatus hearingListingStatus = HearingListingStatus.HEARING_INITIALISED;

        setField(hearingAggregate, "hearing", hearing);
        setField(hearingAggregate, "hearingListingStatus", hearingListingStatus);

        final List<Object> eventStream = hearingAggregate.updateRelatedHearing(hearingListingNeeds,
                updateRelatedHearingCommand.getIsAdjourned(),
                updateRelatedHearingCommand.getExtendedHearingFrom(),
                updateRelatedHearingCommand.getIsPartiallyAllocated(),
                updateRelatedHearingCommand.getSeedingHearing(),
                updateRelatedHearingCommand.getShadowListedOffences()).collect(toList());

        assertThat(eventStream.size(), is(2));
        ProsecutionCaseDefendantListingStatusChangedV2 caseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChangedV2) eventStream.get(0);
        assertThat(caseDefendantListingStatusChanged.getHearing().getSeedingHearing(), notNullValue());
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().size(), is(2));
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(1).getDefendants().size(), is(1));
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId()
                .equals(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(1).getDefendants().get(0).getId()), is(false));

        RelatedHearingUpdated relatedHearingUpdated = (RelatedHearingUpdated) eventStream.get(1);
        assertThat(relatedHearingUpdated.getSeedingHearing().getSeedingHearingId(), is(seedingHearingId));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().size(), is(2));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(1).getDefendants().size(), is(1));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(0).getDefendants().get(0).getId()
                .equals(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(1).getDefendants().get(0).getId()), is(false));
    }

    @Test
    public void shouldRaiseRelatedHearingAndStatusChangeEventWithMultipleCaseAndMultipleDefendantAndOffences() {
        final Optional<JsonObject> relatedHearingRequestedJsonObject =
                Optional.of(getJsonObjectResponseFromJsonResource("json/progression.event.related-hearing-requested-2.json"));

        final RelatedHearingRequested extendHearingRequested = jsonObjectToObjectConverter.convert(relatedHearingRequestedJsonObject.get(), RelatedHearingRequested.class);
        final UUID seedingHearingId = extendHearingRequested.getSeedingHearing().getSeedingHearingId();
        final UpdateRelatedHearingCommand updateRelatedHearingCommand = UpdateRelatedHearingCommand.updateRelatedHearingCommand()
                .withHearingRequest(extendHearingRequested.getHearingRequest())
                .withIsAdjourned(extendHearingRequested.getIsAdjourned())
                .withSeedingHearing(extendHearingRequested.getSeedingHearing())
                .withShadowListedOffences(extendHearingRequested.getShadowListedOffences())
                .build();
        final HearingListingNeeds hearingListingNeeds = updateRelatedHearingCommand.getHearingRequest();

        final Optional<JsonObject> hearingJsonObject =
                Optional.of(getJsonObjectResponseFromJsonResource("json/progression-hearing.json"));
        final Hearing hearing = jsonObjectToObjectConverter.convert(hearingJsonObject.get(), Hearing.class);

        final HearingListingStatus hearingListingStatus = HearingListingStatus.HEARING_INITIALISED;

        setField(hearingAggregate, "hearing", hearing);
        setField(hearingAggregate, "hearingListingStatus", hearingListingStatus);

        final List<Object> eventStream = hearingAggregate.updateRelatedHearing(hearingListingNeeds,
                updateRelatedHearingCommand.getIsAdjourned(),
                updateRelatedHearingCommand.getExtendedHearingFrom(),
                updateRelatedHearingCommand.getIsPartiallyAllocated(),
                updateRelatedHearingCommand.getSeedingHearing(),
                updateRelatedHearingCommand.getShadowListedOffences()).collect(toList());

        assertThat(eventStream.size(), is(2));
        ProsecutionCaseDefendantListingStatusChangedV2 caseDefendantListingStatusChanged = (ProsecutionCaseDefendantListingStatusChangedV2) eventStream.get(0);
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().size(), is(2));
        assertThat(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId()
                .equals(caseDefendantListingStatusChanged.getHearing().getProsecutionCases().get(1).getDefendants().get(0).getId()), is(false));

        RelatedHearingUpdated relatedHearingUpdated = (RelatedHearingUpdated) eventStream.get(1);
        assertThat(relatedHearingUpdated.getSeedingHearing().getSeedingHearingId(), is(seedingHearingId));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().size(), is(2));
        assertThat(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(0).getDefendants().get(0).getId()
                .equals(relatedHearingUpdated.getHearingRequest().getProsecutionCases().get(1).getDefendants().get(0).getId()), is(false));
    }

    @Test
    public void testCommandUpdateHearingForAllocationFieldWithoutCourtApplicationInPayload() {
        final ZonedDateTime sittingDay = ZonedDateTime.now();

        final Optional<JsonObject> hearingJsonObject =
                Optional.of(getJsonObjectResponseFromJsonResource("json/hearing-without-courtApplication.json"));
        final Hearing hearing = jsonObjectToObjectConverter.convert(hearingJsonObject.get(), Hearing.class);
        setField(hearingAggregate, "hearing", hearing);
        setField(hearingAggregate, "hearingListingStatus", HearingListingStatus.HEARING_INITIALISED);


        final List<Object> events =  hearingAggregate.updateAllocationFields(UpdateHearingForAllocationFields.updateHearingForAllocationFields()
                .withType(HearingType.hearingType().withDescription("Application").build())
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withHearingLanguage(HearingLanguage.WELSH)
                .withCourtCentre(CourtCentre.courtCentre().withCode("A002").build())
                .build()

        ).collect(toList());

        assertThat(events.size(), is(3));
        assertThat(((HearingUpdatedForAllocationFields) events.get(0)).getHearingLanguage(), is(HearingLanguage.WELSH));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((HearingPopulatedToProbationCaseworker) events.get(1)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));

        assertThat(((VejHearingPopulatedToProbationCaseworker) events.get(2)).getHearing().getHearingDays().get(0).getSittingDay(), is(sittingDay));
        assertThat(((VejHearingPopulatedToProbationCaseworker) events.get(2)).getHearing().getType().getDescription(), is("Application"));
        assertThat(((VejHearingPopulatedToProbationCaseworker) events.get(2)).getHearing().getCourtCentre().getCode(), is("A002"));
        assertThat(((VejHearingPopulatedToProbationCaseworker) events.get(2)).getHearing().getHearingLanguage(), is(HearingLanguage.WELSH));

    }

    /**
     * Returns the JsonObject for the given json resource @param resourceName
     * @param resourceName The json file resource name
     * @return The Json Object
     */
    private JsonObject getJsonObjectResponseFromJsonResource(String resourceName) {
        String response = null;
        try {
            response = Resources.toString(getResource(resourceName), defaultCharset());
        } catch (final Exception ignored) {
        }
        return new StringToJsonObjectConverter().convert(response);
    }

    @Test
    public void should_boxWorkComplete_whenHearingResulted(){
        final Stream<Object> objectStream = hearingAggregate.boxworkComplete();
        assertThat(objectStream.collect(toList()).size(),is(0));
    }

    @Test
    public void shouldGetSavedListingStatusChanged(){
        final ProsecutionCaseDefendantListingStatusChangedV2 savedListingStatusChanged = hearingAggregate.getSavedListingStatusChanged();
        assertThat(savedListingStatusChanged.getHearingListingStatus(),is(HearingListingStatus.HEARING_RESULTED));
    }

    @Test
    public void shouldReturnEmptyStreamWhenInputIsNull_updateListDefendantRequest(){
        final Stream<Object> objectStream = hearingAggregate.updateListDefendantRequest(null, null);
        assertThat(objectStream.collect(toList()).size(), is(0));
    }

    @Test
    public void shouldReturnEmptyStreamWhenInputIsNull_createListDefendantRequest(){
        final Stream<Object> objectStream = hearingAggregate.createListDefendantRequest(null);
        assertThat(objectStream.collect(toList()).size(), is(0));
    }

    @Test
    public void shouldReturnEmptyStreamWhenUnscheduledHearingListedFromThisHearingIsTrue_listUnscheduledHearing(){
        ReflectionUtil.setField(hearingAggregate, "unscheduledHearingListedFromThisHearing",true);
        final UUID hearingId = randomUUID();
        final Stream<Object> objectStream = hearingAggregate.listUnscheduledHearing(Hearing.hearing().withId(hearingId).build());
        assertThat(objectStream.collect(toList()).size(), is(0));
    }


    @Test
    public void shouldRecordUnscheduledHearing(){
        final UUID hearingId = randomUUID();
        final List<UUID> uuidList = Stream.of(randomUUID(),randomUUID(),randomUUID()).collect(toList());
        final Stream<Object> objectStream = hearingAggregate.recordUnscheduledHearing(hearingId, uuidList);
        assertThat(((UnscheduledHearingRecorded)objectStream.collect(toList()).get(0)).getHearingId(), is(hearingId));
    }

    @Test
    void shouldAllCourtDocumentsShared() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID userGroupId = randomUUID();
        final UUID userId = randomUUID();
        final UUID sharedByUser = randomUUID();

        final List<Object> events = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, userGroupId, userId, sharedByUser).collect(toList());

        assertThat(events.size(), is(1));
        final AllCourtDocumentsShared allCourtDocumentsShared = (AllCourtDocumentsShared) events.get(0);
        assertThat(allCourtDocumentsShared.getCaseId(), is(caseId));
        assertThat(allCourtDocumentsShared.getDefendantId(), is(defendantId));
        assertThat(allCourtDocumentsShared.getApplicationHearingId(), is(hearingId));
        assertThat(allCourtDocumentsShared.getUserId(), is(userId));
        assertThat(allCourtDocumentsShared.getUserGroupId(), is(userGroupId));
        assertThat(allCourtDocumentsShared.getSharedByUser(), is(sharedByUser));
        assertThat(allCourtDocumentsShared.getDateShared().toLocalDate(), is(LocalDate.now()));

    }

    @Test
    void shouldAllCourtDocumentsSharedWhenSameDefendantInDifferentCase() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID caseId2 = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID userGroupId = randomUUID();
        final UUID userId = randomUUID();
        final UUID sharedByUser = randomUUID();

        final List<Object> events = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, userGroupId, userId, sharedByUser).collect(toList());

        assertThat(events.size(), is(1));
        final AllCourtDocumentsShared allCourtDocumentsShared = (AllCourtDocumentsShared) events.get(0);
        assertThat(allCourtDocumentsShared.getCaseId(), is(caseId));
        assertThat(allCourtDocumentsShared.getDefendantId(), is(defendantId));
        assertThat(allCourtDocumentsShared.getApplicationHearingId(), is(hearingId));
        assertThat(allCourtDocumentsShared.getUserId(), is(userId));
        assertThat(allCourtDocumentsShared.getUserGroupId(), is(userGroupId));
        assertThat(allCourtDocumentsShared.getSharedByUser(), is(sharedByUser));
        assertThat(allCourtDocumentsShared.getDateShared().toLocalDate(), is(LocalDate.now()));

        hearingAggregate.apply(events);

        final List<Object> events2 = hearingAggregate.shareAllCourtDocuments(hearingId, caseId2, defendantId, userGroupId, userId, sharedByUser).collect(toList());
        assertThat(events2.size(), is(1));
        final AllCourtDocumentsShared allCourtDocumentsShared2 = (AllCourtDocumentsShared) events.get(0);
        assertThat(allCourtDocumentsShared2.getCaseId(), is(caseId));
        assertThat(allCourtDocumentsShared2.getDefendantId(), is(defendantId));
        assertThat(allCourtDocumentsShared2.getApplicationHearingId(), is(hearingId));
        assertThat(allCourtDocumentsShared2.getUserId(), is(userId));
        assertThat(allCourtDocumentsShared2.getUserGroupId(), is(userGroupId));
        assertThat(allCourtDocumentsShared2.getSharedByUser(), is(sharedByUser));
        assertThat(allCourtDocumentsShared2.getDateShared().toLocalDate(), is(LocalDate.now()));

        hearingAggregate.apply(events2);

        final List<Object> events3 = hearingAggregate.shareAllCourtDocuments(hearingId, caseId2, defendantId, userGroupId, null, sharedByUser).collect(toList());
        assertThat(events3.size(), is(1));
        final DuplicateShareAllCourtDocumentsRequestReceived duplicateEvent = (DuplicateShareAllCourtDocumentsRequestReceived) events3.get(0);
        assertThat(duplicateEvent.getCaseId(), is(caseId2));
        assertThat(duplicateEvent.getDefendantId(), is(defendantId));
        assertThat(duplicateEvent.getApplicationHearingId(), is(hearingId));
        assertNull(duplicateEvent.getUserId());
        assertThat(duplicateEvent.getUserGroupId(), is(userGroupId));
        assertThat(duplicateEvent.getSharedByUser(), is(sharedByUser));
        assertThat(duplicateEvent.getDateShared().toLocalDate(), is(LocalDate.now()));
    }

    @Test
    void shouldNotAllCourtDocumentsSharedWhenAlreadyShared() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID userGroupId = randomUUID();
        final UUID sharedByUser = randomUUID();

        hearingAggregate.apply(hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, userGroupId, null, sharedByUser));

        final List<Object> events = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, userGroupId, null, sharedByUser).collect(toList());

        assertThat(events.size(), is(1));
        final DuplicateShareAllCourtDocumentsRequestReceived duplicateEvent = (DuplicateShareAllCourtDocumentsRequestReceived) events.get(0);
        assertThat(duplicateEvent.getCaseId(), is(caseId));
        assertThat(duplicateEvent.getApplicationHearingId(), is(hearingId));
        assertNull(duplicateEvent.getUserId());
        assertThat(duplicateEvent.getUserGroupId(), is(userGroupId));
        assertThat(duplicateEvent.getSharedByUser(), is(sharedByUser));

        final List<Object> events2 = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId2, userGroupId, null, sharedByUser).collect(toList());
        assertThat(events2.size(), is(1));
        final AllCourtDocumentsShared allCourtDocumentsShared = (AllCourtDocumentsShared) events2.get(0);
        assertThat(allCourtDocumentsShared.getCaseId(), is(caseId));
        assertThat(allCourtDocumentsShared.getDefendantId(), is(defendantId2));
        assertThat(allCourtDocumentsShared.getApplicationHearingId(), is(hearingId));
        assertNull(allCourtDocumentsShared.getUserId());
        assertThat(allCourtDocumentsShared.getUserGroupId(), is(userGroupId));
        assertThat(allCourtDocumentsShared.getSharedByUser(), is(sharedByUser));
        assertThat(allCourtDocumentsShared.getDateShared().toLocalDate(), is(LocalDate.now()));

    }

    @Test
    void shouldNotAllCourtDocumentsSharedWhenAlreadySharedForUser() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID userId = randomUUID();
        final UUID sharedByUser = randomUUID();

        hearingAggregate.apply(hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, null, userId, sharedByUser));

        final List<Object> events = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId, null, userId, sharedByUser).collect(toList());

        assertThat(events.size(), is(1));
        final DuplicateShareAllCourtDocumentsRequestReceived duplicateEvent = (DuplicateShareAllCourtDocumentsRequestReceived) events.get(0);
        assertThat(duplicateEvent.getCaseId(), is(caseId));
        assertThat(duplicateEvent.getApplicationHearingId(), is(hearingId));
        assertThat(duplicateEvent.getUserId(), is(userId));
        assertNull(duplicateEvent.getUserGroupId());
        assertThat(duplicateEvent.getSharedByUser(), is(sharedByUser));

        final List<Object> events2 = hearingAggregate.shareAllCourtDocuments(hearingId, caseId, defendantId2, null, userId, sharedByUser).collect(toList());

        assertThat(events2.size(), is(1));
        final AllCourtDocumentsShared allCourtDocumentsShared = (AllCourtDocumentsShared) events2.get(0);
        assertThat(allCourtDocumentsShared.getCaseId(), is(caseId));
        assertThat(allCourtDocumentsShared.getDefendantId(), is(defendantId2));
        assertThat(allCourtDocumentsShared.getApplicationHearingId(), is(hearingId));
        assertNull(allCourtDocumentsShared.getUserGroupId());
        assertThat(allCourtDocumentsShared.getUserId(), is(userId));
        assertThat(allCourtDocumentsShared.getSharedByUser(), is(sharedByUser));
        assertThat(allCourtDocumentsShared.getDateShared().toLocalDate(), is(LocalDate.now()));

    }

    private HearingDeleted createHearingDeleted(final Hearing hearing) {
        return HearingDeleted.hearingDeleted().withHearingId(hearing.getId()).build();
    }

    private void createHearingInitiated(final Hearing hearing) {
        final HearingInitiateEnriched event = HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build();

        hearingAggregate.apply(event);
    }

    private void createHearingResulted(final ZonedDateTime resultedDate,  final Hearing hearing) {
        final HearingResulted event = HearingResulted.hearingResulted().withHearing(hearing).withSharedTime(resultedDate).build();

        hearingAggregate.apply(event);
    }

    private HearingResulted createHearingResulted(final Hearing hearing) {
        return HearingResulted.hearingResulted().withHearing(hearing).build();
    }

    private Hearing getHearing(final UUID caseId, final UUID defendantId, final ZonedDateTime hearingDate, final boolean youth) {
        return getHearing(caseId, defendantId, hearingDate, youth, true);
    }

    private Hearing getHearing(final UUID caseId, final UUID defendantId, final ZonedDateTime hearingDate, final boolean youth, final boolean resultShared) {
        return Hearing.hearing()
                .withId(randomUUID())
                .withHasSharedResults(resultShared)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withEarliestNextHearingDate(hearingDate)
                .withHearingDays(asList(HearingDay.hearingDay().withSittingDay(hearingDate).build()))
                .withType(HearingType.hearingType().withDescription("First hearing").build())
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withId(caseId)
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(defendantId)
                                .withIsYouth(youth)
                                .withOffences(of(Offence.offence()
                                        .withId(randomUUID())
                                        .withListingNumber(1)
                                        .build()))
                                .build()
                        )))
                        .build()
                )))
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withMasterDefendant(MasterDefendant.masterDefendant().withIsYouth(false).build()).build())
                        .build())))
                .build();
    }

    private Map<UUID, Set<LocalDate>> getNoticeSentMap(final UUID defendantId) {
        final Set<LocalDate> dateSet = new HashSet<>();
        dateSet.add(LocalDate.now());
        final Map<UUID, Set<LocalDate>> noticeSentMap = new HashMap<>();
        noticeSentMap.put(defendantId, dateSet);

        return noticeSentMap;
    }

    private Hearing getHearing(final UUID offenceId) {
        return Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(JurisdictionType.CROWN)
                .withProsecutionCases(new ArrayList<>(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(new ArrayList<>(asList(Defendant.defendant()
                                .withId(randomUUID())
                                .withIsYouth(true)
                                .withOffences(of(Offence.offence()
                                        .withId(offenceId)
                                        .withListingNumber(1)
                                        .build()))
                                .build()
                        )))
                        .build()
                )))
                .withCourtApplications(new ArrayList<>(asList(CourtApplication.courtApplication()
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withMasterDefendant(MasterDefendant.masterDefendant().withIsYouth(false).build()).build())
                        .build())))
                .build();
    }

    private HearingDaysWithoutCourtCentreCorrected createHearingDaysWithoutCourtCentreCorrected() {
        return HearingDaysWithoutCourtCentreCorrected.hearingDaysWithoutCourtCentreCorrected()
                .withHearingDays(asList(HearingDay.hearingDay()
                        .withCourtCentreId(UUID.randomUUID())
                        .withCourtRoomId(UUID.randomUUID())
                        .withListedDurationMinutes(30)
                        .withListingSequence(1)
                        .withSittingDay(ZonedDateTime.now())
                        .build()))
                .withId(UUID.randomUUID())
                .build();
    }

    @Test
    public void shouldCreateHearingDefendantRequest() {
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());

        final List<Object> eventStream = hearingAggregate.createHearingDefendantRequest(listDefendantRequests).collect(toList());

        assertThat(eventStream.size(), is(1));
        final HearingDefendantRequestCreated hearingDefendantRequestCreated = (HearingDefendantRequestCreated) eventStream.get(0);
        assertThat(hearingDefendantRequestCreated.getDefendantRequests().size(), is(1));
    }

    @Test
    public void shouldUpdateDefendantHearingResult() {
        final UUID hearingId  = randomUUID();
        final List<SharedResultLine> sharedResultLines = new ArrayList<>();
        sharedResultLines.add(SharedResultLine.sharedResultLine()
                .build());

        final List<Object> eventStream = hearingAggregate.updateDefendantHearingResult(hearingId, sharedResultLines).collect(toList());

        assertThat(eventStream.size(), is(1));
        final ProsecutionCaseDefendantHearingResultUpdated prosecutionCaseDefendantHearingResultUpdated = (ProsecutionCaseDefendantHearingResultUpdated) eventStream.get(0);
        assertThat(prosecutionCaseDefendantHearingResultUpdated.getHearingId(), is(hearingId));
    }

    @Test
    public void shouldCreateHearingApplicationRequest() {
        final List<SharedResultLine> sharedResultLines = new ArrayList<>();
        sharedResultLines.add(SharedResultLine.sharedResultLine()
                .build());

        final List<CourtApplicationPartyListingNeeds> list = new ArrayList<>();
        list.add(CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                .withCourtApplicationId(randomUUID())
                .build());

        final List<Object> eventStream = hearingAggregate.createHearingApplicationRequest(list).collect(toList());

        assertThat(eventStream.size(), is(1));
        final HearingApplicationRequestCreated hearingApplicationRequestCreated = (HearingApplicationRequestCreated) eventStream.get(0);
        assertThat(hearingApplicationRequestCreated.getApplicationRequests().size(), is(1));
    }

    @Test
    public void shouldUpdateExistingApplicationListingNeedsWhenSameCourtApplicationIdAndPartyIdReceived() {
        final UUID courtApplicationId = randomUUID();
        final UUID courtApplicationPartyId = randomUUID();

        final SummonsApprovedOutcome originalOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(false)
                .withProsecutorEmailAddress("original@test.com")
                .build();
        final SummonsApprovedOutcome updatedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(true)
                .withProsecutorEmailAddress("updated@test.com")
                .build();

        final List<CourtApplicationPartyListingNeeds> firstRequest = singletonList(
                CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                        .withCourtApplicationId(courtApplicationId)
                        .withCourtApplicationPartyId(courtApplicationPartyId)
                        .withSummonsApprovedOutcome(originalOutcome)
                        .build());

        final List<CourtApplicationPartyListingNeeds> secondRequest = singletonList(
                CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                        .withCourtApplicationId(courtApplicationId)
                        .withCourtApplicationPartyId(courtApplicationPartyId)
                        .withSummonsApprovedOutcome(updatedOutcome)
                        .build());

        hearingAggregate.createHearingApplicationRequest(firstRequest).collect(toList());
        hearingAggregate.createHearingApplicationRequest(secondRequest).collect(toList());

        final List<Object> summonsEvents = hearingAggregate.createSummonsData(
                CourtCentre.courtCentre().build(), ZonedDateTime.now(), new ArrayList<>(), new ArrayList<>()).collect(toList());

        assertThat(summonsEvents.size(), is(1));
        final SummonsDataPrepared prepared = (SummonsDataPrepared) summonsEvents.get(0);
        final List<CourtApplicationPartyListingNeeds> result = prepared.getSummonsData().getCourtApplicationPartyListingNeeds();
        assertThat(result.size(), is(1));
        assertThat(result.get(0).getSummonsApprovedOutcome(), is(updatedOutcome));
    }

    @Test
    public void shouldAddNewApplicationWhenCourtApplicationIdDiffers() {
        final UUID firstApplicationId = randomUUID();
        final UUID secondApplicationId = randomUUID();

        final List<CourtApplicationPartyListingNeeds> firstRequest = singletonList(
                CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                        .withCourtApplicationId(firstApplicationId)
                        .withCourtApplicationPartyId(randomUUID())
                        .build());

        final List<CourtApplicationPartyListingNeeds> secondRequest = singletonList(
                CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                        .withCourtApplicationId(secondApplicationId)
                        .withCourtApplicationPartyId(randomUUID())
                        .build());

        hearingAggregate.createHearingApplicationRequest(firstRequest).collect(toList());
        hearingAggregate.createHearingApplicationRequest(secondRequest).collect(toList());

        final List<Object> summonsEvents = hearingAggregate.createSummonsData(
                CourtCentre.courtCentre().build(), ZonedDateTime.now(), new ArrayList<>(), new ArrayList<>()).collect(toList());

        assertThat(summonsEvents.size(), is(1));
        final SummonsDataPrepared prepared = (SummonsDataPrepared) summonsEvents.get(0);
        final List<CourtApplicationPartyListingNeeds> result = prepared.getSummonsData().getCourtApplicationPartyListingNeeds();
        assertThat(result.size(), is(2));
    }

    @Test
    public void shouldUpdateOnlyMatchingPartyWhenSameApplicationHasMultipleParties() {
        final UUID courtApplicationId = randomUUID();
        final UUID firstPartyId = randomUUID();
        final UUID secondPartyId = randomUUID();

        final SummonsApprovedOutcome originalOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(false)
                .build();
        final SummonsApprovedOutcome updatedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(true)
                .build();

        final List<CourtApplicationPartyListingNeeds> initialRequests = new ArrayList<>();
        initialRequests.add(CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                .withCourtApplicationId(courtApplicationId)
                .withCourtApplicationPartyId(firstPartyId)
                .withSummonsApprovedOutcome(originalOutcome)
                .build());
        initialRequests.add(CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                .withCourtApplicationId(courtApplicationId)
                .withCourtApplicationPartyId(secondPartyId)
                .withSummonsApprovedOutcome(originalOutcome)
                .build());

        final List<CourtApplicationPartyListingNeeds> updateRequest = singletonList(
                CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                        .withCourtApplicationId(courtApplicationId)
                        .withCourtApplicationPartyId(firstPartyId)
                        .withSummonsApprovedOutcome(updatedOutcome)
                        .build());

        hearingAggregate.createHearingApplicationRequest(initialRequests).collect(toList());
        hearingAggregate.createHearingApplicationRequest(updateRequest).collect(toList());

        final List<Object> summonsEvents = hearingAggregate.createSummonsData(
                CourtCentre.courtCentre().build(), ZonedDateTime.now(), new ArrayList<>(), new ArrayList<>()).collect(toList());

        assertThat(summonsEvents.size(), is(1));
        final SummonsDataPrepared prepared = (SummonsDataPrepared) summonsEvents.get(0);
        final List<CourtApplicationPartyListingNeeds> result = prepared.getSummonsData().getCourtApplicationPartyListingNeeds();
        assertThat(result.size(), is(2));
        final CourtApplicationPartyListingNeeds updatedParty = result.stream()
                .filter(n -> firstPartyId.equals(n.getCourtApplicationPartyId()))
                .findFirst().orElseThrow();
        final CourtApplicationPartyListingNeeds unchangedParty = result.stream()
                .filter(n -> secondPartyId.equals(n.getCourtApplicationPartyId()))
                .findFirst().orElseThrow();
        assertThat(updatedParty.getSummonsApprovedOutcome(), is(updatedOutcome));
        assertThat(unchangedParty.getSummonsApprovedOutcome(), is(originalOutcome));
    }

    @Test
    public void shouldCreateSummonsData(){
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());

        hearingAggregate.createHearingDefendantRequest(listDefendantRequests).collect(toList());

        final List<SharedResultLine> sharedResultLines = new ArrayList<>();
        sharedResultLines.add(SharedResultLine.sharedResultLine()
                .build());

        final List<CourtApplicationPartyListingNeeds> list = new ArrayList<>();
        list.add(CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                .withCourtApplicationId(randomUUID())
                .build());

        hearingAggregate.createHearingApplicationRequest(list).collect(toList());

        final List<ConfirmedProsecutionCaseId> confirmedProsecutionCaseIds = new ArrayList<>();
        final List<UUID> confirmedApplicationIds = new ArrayList<>();

        final Stream<Object> eventStream = hearingAggregate.createSummonsData(CourtCentre.courtCentre().build(),
                ZonedDateTime.now(),confirmedProsecutionCaseIds, confirmedApplicationIds);

        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(SummonsDataPrepared.class));
    }

    @Test
    public void shouldEnrichInitiateHearing(){
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final Stream<Object> eventStream = hearingAggregate.enrichInitiateHearing(hearing);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingInitiateEnriched.class));
    }

    @Test
    public void shouldUpdateListDefendantRequest(){
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withDefendantId(randomUUID())
                .build());
        ConfirmedHearing confirmedHearing = ConfirmedHearing.confirmedHearing().build();
        final Stream<Object> eventStream = hearingAggregate.updateListDefendantRequest(listDefendantRequests,confirmedHearing);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(ExtendHearingDefendantRequestUpdated.class));
    }

    @Test
    public void shouldCreateHearingForApplication(){
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final List<ListHearingRequest> listHearingRequests = new ArrayList<>();
        listHearingRequests.add(ListHearingRequest.listHearingRequest()
                .withHearingType(HearingType.hearingType()
                        .withId(randomUUID())
                        .build())
                .build());

        final Stream<Object> eventStream = hearingAggregate.createHearingForApplication(hearing,HearingListingStatus.HEARING_INITIALISED, listHearingRequests);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingForApplicationCreatedV2.class));
    }

    @Test
    public void shouldAssignDefendantRequestFromCurrentHearingToExtendHearing() {
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());

        hearingAggregate.createHearingDefendantRequest(listDefendantRequests).collect(toList());
        final Stream<Object> eventStream =  hearingAggregate.assignDefendantRequestFromCurrentHearingToExtendHearing(randomUUID(),randomUUID());

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(DefendantRequestFromCurrentHearingToExtendHearingCreated.class));
    }

    @Test
    public void shouldAssignDefendantRequestToExtendHearing() {
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());
        final Stream<Object> eventStream =  hearingAggregate.assignDefendantRequestToExtendHearing(randomUUID(),listDefendantRequests);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(DefendantRequestToExtendHearingCreated.class));
    }

    @Test
    public void shouldNotAssignDefendantRequestFromCurrentHearingToExtendHearing() {
        final Stream<Object> eventStream =  hearingAggregate.assignDefendantRequestFromCurrentHearingToExtendHearing(randomUUID(),randomUUID());

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.size(), is(0));
    }

    @Test
    public void shouldListUnscheduledHearing() {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final Stream<Object> eventStream =  hearingAggregate.listUnscheduledHearing(hearing);

        final List<?> eventList = eventStream.toList();
        assertThat(eventList.get(0), instanceOf(ProsecutionCaseDefendantListingStatusChangedV2.class));
        assertThat(eventList.get(1), instanceOf(UnscheduledHearingListingRequested.class));
    }


    @Test
    public void shouldProcessHearingUpdated() {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final ConfirmedHearing confirmedHearing = ConfirmedHearing.confirmedHearing().build();
        final Stream<Object> eventStream =  hearingAggregate.processHearingUpdated(confirmedHearing, hearing);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(HearingUpdatedProcessed.class));
    }

    @Test
    public void shouldProcessHearingExtended() {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final HearingListingNeeds hearingRequest = HearingListingNeeds.hearingListingNeeds().build();
        final List<UUID> shadowListedOffences = new ArrayList<>();
        shadowListedOffences.add(randomUUID());
        final Stream<Object> eventStream =  hearingAggregate.processHearingExtended(hearingRequest, shadowListedOffences);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(HearingExtendedProcessed.class));
    }

    @Test
    public void shouldCreateListDefendantRequest() {
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());

        hearingAggregate.createHearingDefendantRequest(listDefendantRequests).collect(toList());
        final Stream<Object> eventStream =  hearingAggregate.createListDefendantRequest(ConfirmedHearing.confirmedHearing().build());

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(ExtendHearingDefendantRequestCreated.class));
    }

    @Test
    public void shouldNotRaiseRecordUpdateMatchedDefendantDetailRequest() {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate()
                .withId(randomUUID())
                .withProsecutionCaseId(randomUUID())
                .build();
        final Stream<Object> eventStream =  hearingAggregate.recordUpdateMatchedDefendantDetailRequest(defendantUpdate);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.size(), is(0));
    }

    @Test
    public void shouldRaiseRecordUpdateMatchedDefendantDetailRequestForApplication() {
        final Hearing hearing = CoreTestTemplates.hearingForApplication(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate()
                .withId(randomUUID())
                .withProsecutionCaseId(randomUUID())
                .build();
        final Stream<Object> eventStream = hearingAggregate.recordUpdateMatchedDefendantDetailRequest(defendantUpdate);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.size(), is(1));
        assertThat(eventList.get(0), instanceOf(ProsecutionCaseUpdateDefendantsWithMatchedRequestedV2.class));

    }

    @Test
    public void shouldRecordUpdateMatchedDefendantDetailRequest() {
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate()
                .withId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId())
                .withProsecutionCaseId(randomUUID())
                .build();
        final Stream<Object> eventStream =  hearingAggregate.recordUpdateMatchedDefendantDetailRequest(defendantUpdate);

        final List<?> eventList = eventStream.collect(toList());
        assertThat(eventList.get(0), instanceOf(ProsecutionCaseUpdateDefendantsWithMatchedRequestedV2.class));
    }

    @Test
    public void shouldEnrichInitiateHearingWhenHearingDefendantRequestIsPresent() {
        final List<ListDefendantRequest> listDefendantRequests = new ArrayList<>();
        listDefendantRequests.add(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build());

        hearingAggregate.createHearingDefendantRequest(listDefendantRequests).collect(toList());

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final Stream<Object> eventStream = hearingAggregate.enrichInitiateHearing(hearing);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingInitiateEnriched.class));
    }

    @Test
    public void shouldPreferConfirmedNumberOfGroupCasesOverStoredValueWhenEnrichingInitiateHearing() {
        final UUID hearingId = randomUUID();
        givenStoredGroupHearingWithNumberOfGroupCases(hearingId, 3);

        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(hearingId, 2);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(2));
        assertThat(hearingAggregate.getHearing().getNumberOfGroupCases(), is(2));
    }

    @Test
    public void shouldKeepStoredNumberOfGroupCasesWhenConfirmedValueIsNullWhenEnrichingInitiateHearing() {
        final UUID hearingId = randomUUID();
        givenStoredGroupHearingWithNumberOfGroupCases(hearingId, 3);

        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(hearingId, null);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(3));
    }

    @Test
    public void shouldPreferConfirmedNumberOfGroupCasesOverStoredValueWhenEnrichingInitiateHearingWithDefendantRequests() {
        final UUID hearingId = randomUUID();
        givenStoredGroupHearingWithNumberOfGroupCases(hearingId, 3);
        givenHearingDefendantRequest();

        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(hearingId, 2);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(2));
    }

    @Test
    public void shouldKeepStoredNumberOfGroupCasesWhenConfirmedValueIsNullWhenEnrichingInitiateHearingWithDefendantRequests() {
        final UUID hearingId = randomUUID();
        givenStoredGroupHearingWithNumberOfGroupCases(hearingId, 3);
        givenHearingDefendantRequest();

        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(hearingId, null);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(3));
    }

    @Test
    public void shouldUseConfirmedNumberOfGroupCasesWhenNoStoredHearingWhenEnrichingInitiateHearing() {
        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(randomUUID(), 2);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(2));
    }

    @Test
    public void shouldKeepUpdatedNumberOfGroupCasesFromHearingUpdatedAndUseItWhenEnrichingInitiateHearing() {
        final UUID hearingId = randomUUID();
        givenStoredGroupHearingWithNumberOfGroupCases(hearingId, 3);

        hearingAggregate.processHearingUpdated(ConfirmedHearing.confirmedHearing().withId(hearingId).withNumberOfGroupCases(2).build(),
                groupHearing(hearingId, 2)).collect(toList());
        assertThat(hearingAggregate.getHearing().getNumberOfGroupCases(), is(2));

        final HearingInitiateEnriched enriched = enrichInitiateHearingWithNumberOfGroupCases(hearingId, null);

        assertThat(enriched.getHearing().getNumberOfGroupCases(), is(2));
    }

    private void givenStoredGroupHearingWithNumberOfGroupCases(final UUID hearingId, final Integer numberOfGroupCases) {
        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(groupHearing(hearingId, numberOfGroupCases))
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());
    }

    private void givenHearingDefendantRequest() {
        hearingAggregate.createHearingDefendantRequest(singletonList(ListDefendantRequest.listDefendantRequest()
                .withProsecutionCaseId(randomUUID())
                .withDefendantId(randomUUID())
                .build())).collect(toList());
    }

    private HearingInitiateEnriched enrichInitiateHearingWithNumberOfGroupCases(final UUID hearingId, final Integer numberOfGroupCases) {
        final List<Object> events = hearingAggregate.enrichInitiateHearing(groupHearing(hearingId, numberOfGroupCases)).collect(toList());
        assertThat(events.get(0), instanceOf(HearingInitiateEnriched.class));
        return (HearingInitiateEnriched) events.get(0);
    }

    private Hearing groupHearing(final UUID hearingId, final Integer numberOfGroupCases) {
        return Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.MAGISTRATES)
                .withHearingLanguage(HearingLanguage.ENGLISH)
                .withHasSharedResults(false)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                .withType(HearingType.hearingType().withDescription("First hearing").build())
                .withCourtCentre(CourtCentre.courtCentre().withCode("B30PG00").build())
                .withIsGroupProceedings(true)
                .withNumberOfGroupCases(numberOfGroupCases)
                .build();
    }

    @Test
    public void shouldNotLoseDefendantAddedToHearingWhenHearingInitiateEnrichedUsesStalePayload() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID firstDefendantId = randomUUID();
        final UUID secondDefendantId = randomUUID();
        final UUID firstOffenceId = randomUUID();
        final UUID secondOffenceId = randomUUID();

        hearingAggregate.createHearingDefendantRequest(singletonList(ListDefendantRequest.listDefendantRequest()
                .withDefendantId(firstDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .build())).collect(toList());

        final Hearing hearingWithFirstDefendantOnly = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.MAGISTRATES)
                .withHearingLanguage(HearingLanguage.ENGLISH)
                .withHasSharedResults(false)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                .withType(HearingType.hearingType().withDescription("First hearing").build())
                .withCourtCentre(CourtCentre.courtCentre().withCode("B30PG00").build())
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(firstDefendantId)
                                .withIsYouth(false)
                                .withOffences(new ArrayList<>(singletonList(Offence.offence()
                                        .withId(firstOffenceId)
                                        .withListingNumber(1)
                                        .build())))
                                .build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithFirstDefendantOnly)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        hearingAggregate.createHearingDefendantRequest(singletonList(ListDefendantRequest.listDefendantRequest()
                .withDefendantId(secondDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .build())).collect(toList());

        final Defendant secondDefendant = Defendant.defendant()
                .withId(secondDefendantId)
                .withIsYouth(false)
                .withOffences(new ArrayList<>(singletonList(Offence.offence()
                        .withId(secondOffenceId)
                        .withListingNumber(1)
                        .build())))
                .build();
        hearingAggregate.addDefendant(hearingId, prosecutionCaseId, singletonList(secondDefendant)).collect(toList());

        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));

        final Hearing staleEnrichedHearingFromCommand = Hearing.hearing()
                .withValuesFrom(hearingWithFirstDefendantOnly)
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(staleEnrichedHearingFromCommand).collect(toList());
        assertThat(enrichEvents.get(0), instanceOf(HearingInitiateEnriched.class));

        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);

        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));
        assertThat(hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));

        final List<HearingPopulatedToProbationCaseworker> probationEvents = hearingAggregate.populateHearingToProbationCaseWorker()
                .map(HearingPopulatedToProbationCaseworker.class::cast)
                .collect(toList());

        assertThat(probationEvents.get(0).getHearing().getProsecutionCases().get(0).getDefendants().size(), is(2));
    }

    @Test
    public void shouldPreserveOffenceOrderWhenEnrichInitiateHearingMergesAggregateOffencesWithStalePayload() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID firstOffenceId = UUID.fromString("3789ab16-0bb7-4ef1-87ef-c936bf0364f1");
        final UUID secondOffenceId = UUID.fromString("4789ab16-0bb7-4ef1-87ef-c936bf0364f1");

        final Hearing hearingWithTwoOffences = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(
                                        Offence.offence().withId(firstOffenceId).build(),
                                        Offence.offence().withId(secondOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithTwoOffences)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        hearingAggregate.getNewOffences().add(secondOffenceId);

        final Hearing staleEnrichedHearingFromCommand = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(singletonList(Offence.offence().withId(firstOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(staleEnrichedHearingFromCommand).collect(toList());
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);
        final List<Offence> offences = hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();

        assertThat(offences.size(), is(2));
        assertThat(offences.get(0).getId(), is(firstOffenceId));
        assertThat(offences.get(1).getId(), is(secondOffenceId));
    }

    @Test
    public void shouldNotReAddListedDefendantWhenEnrichInitiateHearingUsesPartialConfirmPayload() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID confirmedDefendantId = randomUUID();
        final UUID unconfirmedDefendantId = randomUUID();

        final Hearing hearingWithTwoDefendants = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(asList(
                                Defendant.defendant().withId(confirmedDefendantId).withOffences(new ArrayList<>()).build(),
                                Defendant.defendant().withId(unconfirmedDefendantId).withOffences(new ArrayList<>()).build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithTwoDefendants)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        final Hearing partialConfirmPayload = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(confirmedDefendantId)
                                .withOffences(new ArrayList<>())
                                .build())))
                        .build())))
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(partialConfirmPayload).collect(toList());
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);
        final List<Defendant> defendants = hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants();

        assertThat(defendants.size(), is(1));
        assertThat(defendants.get(0).getId(), is(confirmedDefendantId));
    }

    @Test
    public void shouldNotAddGroupMemberCasesWhenEnrichInitiateHearingForGroupProceedings() {
        final UUID hearingId = randomUUID();
        final UUID groupId = randomUUID();
        final ProsecutionCase masterCase = groupCase(randomUUID(), groupId, true);

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withIsGroupProceedings(true)
                        .withProsecutionCases(new ArrayList<>(asList(masterCase,
                                groupCase(randomUUID(), groupId, false),
                                groupCase(randomUUID(), groupId, false))))
                        .build())
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        final Hearing confirmPayload = Hearing.hearing()
                .withId(hearingId)
                .withIsGroupProceedings(true)
                .withProsecutionCases(new ArrayList<>(singletonList(groupCase(masterCase.getId(), groupId, true))))
                .build();

        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) hearingAggregate.enrichInitiateHearing(confirmPayload).collect(toList()).get(0);
        final List<UUID> caseIds = hearingInitiateEnriched.getHearing().getProsecutionCases().stream().map(ProsecutionCase::getId).collect(toList());

        assertThat(caseIds, is(singletonList(masterCase.getId())));
    }

    @Test
    public void shouldAddCasesMissingFromPayloadWhenEnrichInitiateHearingForNonGroupProceedings() {
        final UUID hearingId = randomUUID();
        final UUID confirmedCaseId = randomUUID();
        final UUID unconfirmedCaseId = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(Hearing.hearing()
                        .withId(hearingId)
                        .withProsecutionCases(new ArrayList<>(asList(caseWithDefendant(confirmedCaseId), caseWithDefendant(unconfirmedCaseId))))
                        .build())
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        final Hearing confirmPayload = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(caseWithDefendant(confirmedCaseId))))
                .build();

        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) hearingAggregate.enrichInitiateHearing(confirmPayload).collect(toList()).get(0);
        final List<UUID> caseIds = hearingInitiateEnriched.getHearing().getProsecutionCases().stream().map(ProsecutionCase::getId).collect(toList());

        assertThat(caseIds, is(asList(confirmedCaseId, unconfirmedCaseId)));
    }

    private static ProsecutionCase groupCase(final UUID caseId, final UUID groupId, final boolean isGroupMaster) {
        return ProsecutionCase.prosecutionCase()
                .withValuesFrom(caseWithDefendant(caseId))
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(true)
                .withIsGroupMaster(isGroupMaster)
                .build();
    }

    private static ProsecutionCase caseWithDefendant(final UUID caseId) {
        return ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withDefendants(new ArrayList<>(singletonList(Defendant.defendant().withId(randomUUID()).withOffences(new ArrayList<>()).build())))
                .build();
    }

    @Test
    public void shouldNotReAddListedOffenceWhenEnrichInitiateHearingUsesPartialConfirmPayload() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID confirmedOffenceId = UUID.fromString("3789ab16-0bb7-4ef1-87ef-c936bf0364f1");
        final UUID unconfirmedOffenceId = UUID.fromString("4789ab16-0bb7-4ef1-87ef-c936bf0364f1");

        final Hearing hearingWithTwoOffences = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(
                                        Offence.offence().withId(confirmedOffenceId).withListingNumber(1).build(),
                                        Offence.offence().withId(unconfirmedOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithTwoOffences)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        final Hearing partialConfirmPayload = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(singletonList(Offence.offence()
                                        .withId(confirmedOffenceId)
                                        .withListingNumber(1)
                                        .build())))
                                .build())))
                        .build())))
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(partialConfirmPayload).collect(toList());
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);
        final List<Offence> offences = hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();

        assertThat(offences.size(), is(1));
        assertThat(offences.get(0).getId(), is(confirmedOffenceId));
        assertThat(offences.get(0).getListingNumber(), is(1));
    }

    @Test
    public void shouldPreferPayloadListingNumberWhenEnrichInitiateHearingMergesSharedOffence() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID confirmedOffenceId = UUID.fromString("3789ab16-0bb7-4ef1-87ef-c936bf0364f1");
        final UUID unconfirmedOffenceId = UUID.fromString("4789ab16-0bb7-4ef1-87ef-c936bf0364f1");

        final Hearing hearingWithTwoOffences = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(
                                        Offence.offence().withId(confirmedOffenceId).withListingNumber(2).build(),
                                        Offence.offence().withId(unconfirmedOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithTwoOffences)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        final Hearing partialConfirmPayload = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(singletonList(Offence.offence()
                                        .withId(confirmedOffenceId)
                                        .withListingNumber(1)
                                        .build())))
                                .build())))
                        .build())))
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(partialConfirmPayload).collect(toList());
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);
        final List<Offence> offences = hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();

        assertThat(offences.size(), is(1));
        assertThat(offences.get(0).getId(), is(confirmedOffenceId));
        assertThat(offences.get(0).getListingNumber(), is(1));
    }

    @Test
    public void shouldPreserveOffenceOrderWhenEnrichInitiateHearingUsesAddedOffencesMovedToHearingEvent() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID firstOffenceId = UUID.fromString("3789ab16-0bb7-4ef1-87ef-c936bf0364f1");
        final UUID secondOffenceId = UUID.fromString("4789ab16-0bb7-4ef1-87ef-c936bf0364f1");

        final Hearing hearingWithTwoOffences = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(asList(
                                        Offence.offence().withId(firstOffenceId).build(),
                                        Offence.offence().withId(secondOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV2.prosecutionCaseDefendantListingStatusChangedV2()
                .withHearing(hearingWithTwoOffences)
                .withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING)
                .build());

        hearingAggregate.apply(AddedOffencesMovedToHearing.addedOffencesMovedToHearing()
                .withHearingId(hearingId)
                .withCaseId(prosecutionCaseId)
                .withDefendantId(defendantId)
                .withIsHearingInitiateEnriched(false)
                .withNewOffences(singletonList(Offence.offence().withId(secondOffenceId).build()))
                .build());

        assertThat(hearingAggregate.getNewOffences().contains(secondOffenceId), is(true));

        final Hearing staleEnrichedHearingFromCommand = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(new ArrayList<>(singletonList(Defendant.defendant()
                                .withId(defendantId)
                                .withOffences(new ArrayList<>(singletonList(Offence.offence().withId(firstOffenceId).build())))
                                .build())))
                        .build())))
                .build();

        final List<Object> enrichEvents = hearingAggregate.enrichInitiateHearing(staleEnrichedHearingFromCommand).collect(toList());
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) enrichEvents.get(0);
        final List<Offence> offences = hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();

        assertThat(offences.size(), is(2));
        assertThat(offences.get(0).getId(), is(firstOffenceId));
        assertThat(offences.get(1).getId(), is(secondOffenceId));
    }

    @Test
    public void shouldUpdateDefendant(){
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        hearingAggregate.enrichInitiateHearing(hearing);

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate().build();
        final Stream<Object> eventStream = hearingAggregate.updateDefendant(randomUUID(),defendantUpdate);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingDefendantUpdated.class));
    }

    @Test
    public void shouldUpdateDefendantWithLaaContract(){
        final String LAA_CONTRACT = "LAA_CONTRACT_NUMBER";
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        final UUID defendantId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        hearingAggregate.enrichInitiateHearing(hearing);
        final UUID OFFENCE_ID = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();


        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate()
                .withId(defendantId)
                .withOffences(asList(
                        Offence.offence()
                                .withId(OFFENCE_ID)
                                .withLaaApplnReference(LaaReference.laaReference()
                                        .withLaaContractNumber(LAA_CONTRACT)
                                        .build())
                                .build()
                        )
                )
                .build();
        final Stream<Object> eventStream = hearingAggregate.updateDefendant(randomUUID(),defendantUpdate);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingDefendantUpdated.class));
        assertThat(((HearingDefendantUpdated)events.get(0)).getDefendant().getOffences().get(0).getLaaApplnReference().getLaaContractNumber(), equalTo(LAA_CONTRACT));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getLaaApplnReference().getLaaContractNumber(), equalTo(LAA_CONTRACT));
    }

    @Test
    public void shouldNotUpdateDefendantWhenHearingIsResulted(){
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false)).build();
        hearingAggregate.enrichInitiateHearing(hearing);

        hearingAggregate.apply(createHearingResulted(hearing));

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate().build();
        final List events = hearingAggregate.updateDefendant(randomUUID(),defendantUpdate).collect(toList());
        assertThat(events.isEmpty(), is(true));

    }

    @Test
    public void shouldRaiseHearingDefendantUpdatedWhenProsecutionCasesIsNullInTheHearing(){
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing().withId(hearingId).build();
        hearingAggregate.enrichInitiateHearing(hearing);

        final DefendantUpdate defendantUpdate = DefendantUpdate.defendantUpdate().build();
        final Stream<Object> eventStream = hearingAggregate.updateDefendant(hearingId,defendantUpdate);
        final List events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingDefendantUpdated.class));
    }

    @Test
    public void shouldProsecutionCaseDefendantListingStatusChangedV2EventEmittedWithHearingListingStatusWhenHearingResultedForApplication_NoDuplicateJudicialResults() {
        final UUID hearingId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withId(applicationId)
                        .withCourtOrder(CourtOrder.courtOrder()
                                .withCourtOrderOffences(Arrays.asList(CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(randomUUID())
                                                        .withJudicialResults(new ArrayList(Arrays.asList(buildRelatedNextHearingJudicialResultWithAmendmentAs(buildNextHearing(hearingId), false))))
                                                        .withVerdict(Verdict.verdict().withOffenceId(randomUUID()).build())
                                                        .build())
                                                .build(),
                                        CourtOrderOffence.courtOrderOffence()
                                                .withOffence(Offence.offence()
                                                        .withId(randomUUID())
                                                        .withJudicialResults(new ArrayList(Arrays.asList(buildRelatedNextHearingJudicialResultWithAmendmentAs(buildNextHearing(hearingId), false))))
                                                        .withListingNumber(11)
                                                        .build())
                                                .build()))
                                .build())
                        .withJudicialResults(new ArrayList(asList(buildRelatedNextHearingJudicialResultWithAmendmentAs(buildNextHearing(hearingId),false))))
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(new ArrayList<>(asList(Offence.offence()
                                                .withId(offenceId1)
                                                .withVerdict(Verdict.verdict().withOffenceId(offenceId1).build())
                                                .build(),
                                        Offence.offence()
                                                .withId(offenceId2)
                                                .withListingNumber(11)
                                                .build())))
                                .build()))
                        .build()))
                .build();

        hearingAggregate.apply(HearingForApplicationCreatedV2.hearingForApplicationCreatedV2().withHearing(hearing).withHearingListingStatus(HearingListingStatus.SENT_FOR_LISTING).build());

        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        ProsecutionCaseDefendantListingStatusChangedV2 prosecutionCaseDefendantListingStatusChangedV2 = (ProsecutionCaseDefendantListingStatusChangedV2) events.stream().filter(e -> e instanceof ProsecutionCaseDefendantListingStatusChangedV2).findFirst().get();
        assertThat(prosecutionCaseDefendantListingStatusChangedV2.getHearing().getCourtApplications().get(0).getJudicialResults().size(), is(1));
    }

    private JudicialResult buildRelatedNextHearingJudicialResultWithAmendmentAs(final NextHearing nextHearing, final boolean isNewAmendment) {
        return JudicialResult.judicialResult()
                .withJudicialResultId(randomUUID())
                .withIsUnscheduled(true)
                .withNextHearing(nextHearing)
                .withIsNewAmendment(isNewAmendment)
                .withOrderedDate(LocalDate.now())
                .build();
    }

    private static NextHearing buildNextHearing(final UUID existingHearingId) {
        return NextHearing.nextHearing()
                .withExistingHearingId(existingHearingId)
                .withCourtCentre(CourtCentre.courtCentre()
                        .withCode(COMMITTING_COURT_CODE)
                        .withName(COMMITTING_COURT_NAME)
                        .build())
                .build();
    }

    @Test
    public void shouldApplicationIssueDateBeFirstCreationDateWhenAmendAndReshared() throws IOException {
        final UUID hearingId = randomUUID();
        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.prosecution-cases-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();
        final Hearing hearing = prosecutionCasesResultedV2.getHearing();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);

        final UUID resultId = UUID.fromString("d0695ca5-fdac-429a-888d-a909adce4cd9");
        final LocalDate issueDate = LocalDate.now().minusDays(2);
        hearingAggregate.apply(Stream.of(InitiateApplicationForCaseRequested.initiateApplicationForCaseRequested()
                        .withApplicationId(randomUUID())
                        .withDefendant(defendant)
                        .withHearing(hearing)
                        .withIsAmended(false)
                        .withIssueDate(issueDate)
                        .withNextHearing(NextHearing.nextHearing().build())
                        .withProsecutionCase(prosecutionCase)
                        .withResultId(resultId)
                .build()));


         final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(5));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(4).getClass(), is(CoreMatchers.equalTo(DeleteApplicationForCaseRequested.class)));
        InitiateApplicationForCaseRequested initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(3);

        assertThat(initiateApplicationForCaseRequested.getIssueDate(), is(issueDate));
    }

    @Test
    public void shouldRaiseDeleteApplicationForCaseRequestedEventWhenHearingResultedWithReshared() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.prosecution-cases-resulted-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing = prosecutionCasesResultedV2.getHearing();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final Offence offence = prosecutionCase.getDefendants().get(0).getOffences().get(0);
        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        InitiateApplicationForCaseRequested initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        assertThat(initiateApplicationForCaseRequested.getIssueDate(), is(LocalDate.now()));
        UUID applicationId = initiateApplicationForCaseRequested.getApplicationId();

        hearingAggregate.apply(events);

        final ProsecutionCasesResultedV2 secondResult = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(prosecutionCasesResultedV2)
                .withHearing(Hearing.hearing().withValuesFrom(hearing)
                        .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                                .withValuesFrom(prosecutionCase)
                                .withDefendants(asList(Defendant.defendant()
                                        .withValuesFrom(defendant)
                                        .withOffences(asList(Offence.offence()
                                                .withValuesFrom(offence)
                                                .withJudicialResults(asList(offence.getJudicialResults().get(0),
                                                        JudicialResult.judicialResult()
                                                                .withValuesFrom(offence.getJudicialResults().get(1))
                                                                .withAmendmentReason("test")
                                                                .build()))
                                                .build()))
                                        .build()))
                                .build()))
                        .build())
                .build();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(secondResult.getHearing(), ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(5));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) secondEvents.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(true));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), is(applicationId));
        assertThat(initiateApplicationForCaseRequested.getIssueDate(), is(LocalDate.now()));
        DeleteApplicationForCaseRequested deleteApplicationForCaseRequested = (DeleteApplicationForCaseRequested) secondEvents.get(4);
        assertThat(deleteApplicationForCaseRequested.getApplicationId(), is(applicationId));
        assertThat(deleteApplicationForCaseRequested.getSeedingHearingId(), is(hearingId));
    }


    @Test
    public void shouldRaiseDeleteApplicationForCaseRequestedEventWhenHearingResultMultipleDefendantAndMultipleOffencesWithReshared() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.prosecution-cases-resulted-2-defendant-2-offences-v2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing = prosecutionCasesResultedV2.getHearing();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant1 = prosecutionCase.getDefendants().get(0);
        final Defendant defendant2 = prosecutionCase.getDefendants().get(1);
        final List<Object> events = hearingAggregate.processHearingResults(hearing, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());

        assertThat(events.size(), is(7));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        InitiateApplicationForCaseRequested initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(4);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(5);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        UUID application3Id = initiateApplicationForCaseRequested.getApplicationId();
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) events.get(6);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        UUID application4Id = initiateApplicationForCaseRequested.getApplicationId();

        hearingAggregate.apply(events);

        final ProsecutionCasesResultedV2 secondResult = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(prosecutionCasesResultedV2)
                .withHearing(Hearing.hearing().withValuesFrom(hearing)
                        .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                                .withValuesFrom(hearing.getProsecutionCases().get(0))
                                .withDefendants(asList(Defendant.defendant()
                                                .withValuesFrom(defendant1)
                                                .withOffences(asList(Offence.offence()
                                                                .withValuesFrom(defendant1.getOffences().get(0))
                                                                .withJudicialResults(asList(JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant1.getOffences().get(0).getJudicialResults().get(0))
                                                                                .withIsNewAmendment(false)
                                                                                .build(),
                                                                        JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant1.getOffences().get(0).getJudicialResults().get(1))
                                                                                .withIsNewAmendment(false)
                                                                                .build()))
                                                                .build(),
                                                        Offence.offence()
                                                                .withValuesFrom(defendant1.getOffences().get(1))
                                                                .withJudicialResults(asList(JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant1.getOffences().get(1).getJudicialResults().get(0))
                                                                                .withIsNewAmendment(false)
                                                                                .build(),
                                                                        JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant1.getOffences().get(1).getJudicialResults().get(1))
                                                                                .withIsNewAmendment(false)
                                                                                .build()))
                                                                .build()))
                                                .build(),
                                        Defendant.defendant()
                                                .withValuesFrom(defendant1)
                                                .withOffences(asList(Offence.offence()
                                                                .withValuesFrom(defendant2.getOffences().get(0))
                                                                .withJudicialResults(asList(JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant2.getOffences().get(0).getJudicialResults().get(0))
                                                                                .withIsNewAmendment(true)
                                                                                .build(),
                                                                        JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant2.getOffences().get(0).getJudicialResults().get(1))
                                                                                .withIsNewAmendment(true)
                                                                                .build()))
                                                                .build(),
                                                        Offence.offence()
                                                                .withValuesFrom(defendant2.getOffences().get(1))
                                                                .withJudicialResults(asList(JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant2.getOffences().get(1).getJudicialResults().get(0))
                                                                                .withIsNewAmendment(true)
                                                                                .build(),
                                                                        JudicialResult.judicialResult()
                                                                                .withValuesFrom(defendant2.getOffences().get(1).getJudicialResults().get(1))
                                                                                .withIsNewAmendment(true)
                                                                                .build()))
                                                                .build()))
                                                .build()))

                                .build()))
                        .build())
                .build();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(secondResult.getHearing(), ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(7));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) secondEvents.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(true));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), is(application3Id));
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) secondEvents.get(4);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(true));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), is(application4Id));
        DeleteApplicationForCaseRequested deleteApplicationForCaseRequested = (DeleteApplicationForCaseRequested) secondEvents.get(5);
        assertThat(deleteApplicationForCaseRequested.getApplicationId(), is(application3Id));
        assertThat(deleteApplicationForCaseRequested.getSeedingHearingId(), is(hearingId));
        deleteApplicationForCaseRequested = (DeleteApplicationForCaseRequested) secondEvents.get(6);
        assertThat(deleteApplicationForCaseRequested.getApplicationId(), is(application4Id));
        assertThat(deleteApplicationForCaseRequested.getSeedingHearingId(), is(hearingId));
    }

    @Test
    public void shouldRaiseDeleteApplicationForCaseRequestedEventWhenHearingResultMultiDefAndMultiOffencesWithResharedWithAutoAndNonAutoApplications() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-multidefs-multioffs-auto-non-auto-apps-1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final ProsecutionCase prosecutionCase1 = hearing1.getProsecutionCases().get(0);
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(7));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        InitiateApplicationForCaseRequested initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) eventsV1.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) eventsV1.get(4);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) eventsV1.get(5);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        UUID application3Id = initiateApplicationForCaseRequested.getApplicationId();
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) eventsV1.get(6);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(false));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), nullValue());
        UUID application4Id = initiateApplicationForCaseRequested.getApplicationId();

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-multidefs-multioffs-auto-non-auto-apps-2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();
        final ProsecutionCase prosecutionCase2 = hearing2.getProsecutionCases().get(0);

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(6));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        initiateApplicationForCaseRequested = (InitiateApplicationForCaseRequested) secondEvents.get(3);
        assertThat(initiateApplicationForCaseRequested.getIsAmended(), is(true));
        assertThat(initiateApplicationForCaseRequested.getOldApplicationId(), is(application3Id));
        DeleteApplicationForCaseRequested deleteApplicationForCaseRequested = (DeleteApplicationForCaseRequested) secondEvents.get(4);
        assertThat(deleteApplicationForCaseRequested.getApplicationId(), is(application3Id));
        assertThat(deleteApplicationForCaseRequested.getSeedingHearingId(), is(hearingId));
        deleteApplicationForCaseRequested = (DeleteApplicationForCaseRequested) secondEvents.get(5);
        assertThat(deleteApplicationForCaseRequested.getApplicationId(), is(application4Id));
        assertThat(deleteApplicationForCaseRequested.getSeedingHearingId(), is(hearingId));
    }

    @Test
    public void shouldDeleteApplicationWhenCaseIsAmendedWithNonAutoApplicationResult() throws IOException{
        final UUID hearingId = randomUUID();
        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-v1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();
        final Hearing hearing = prosecutionCasesResultedV2.getHearing();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final UUID resultId = UUID.fromString("d0695ca5-fdac-429a-888d-a909adce4cd9");
        final LocalDate issueDate = LocalDate.now().minusDays(2);
        hearingAggregate.apply(Stream.of(InitiateApplicationForCaseRequested.initiateApplicationForCaseRequested()
                .withApplicationId(randomUUID())
                .withDefendant(defendant)
                .withHearing(hearing)
                .withIsAmended(true)
                .withIssueDate(issueDate)
                .withNextHearing(NextHearing.nextHearing().build())
                .withProsecutionCase(prosecutionCase)
                .withResultId(resultId)
                .withOldApplicationId(randomUUID())
                .build()));
        final List<Object> events = hearingAggregate.processHearingResults(prosecutionCasesResultedV2.getHearing(),ZonedDateTime.now(),null, LocalDate.now(),referenceResultIds).collect(toList());
        assertThat(events.size(), is(4));
        assertThat(events.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(events.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(events.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(events.get(3).getClass(), is(CoreMatchers.equalTo(DeleteApplicationForCaseRequested.class)));
    }

    @Test
    public void shouldNotRaiseDeleteNextHearingEventInReshareWhenAllNextHearingResultsAreNotDeletedFromResults() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-removed-not-from-all-results_1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-removed-not-from-all-results_2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(3));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }

    @Test
    public void shouldRaiseDeleteNextHearingEventInReshareWhenAllNextHearingResultsAreDeletedFromResults() throws IOException {
        final UUID hearingId = randomUUID();


        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-removed-not-from-all-results_1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-removed-not-from-all-results_2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(3));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }


    @Test
    public void shouldNotDeleteNextHearingWhenCaseIsAmendedButNotAnyAmendmentForJudicialResultWhichCreatesNextHearing() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-new-amendment-for-judicial-result-which-dont-creates-next-hearing-1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-new-amendment-for-judicial-result-which-dont-creates-next-hearing-2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(),referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(3));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
    }

    @Test
    public void shouldNotDeleteNextHearingWhenCaseIsAmendedButNotAnyAmendmentForJudicialResultWhichCreatesNextHearingForCourtApplication() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-new-amendment-for-judicial-result-which-dont-creates-next-hearing-1_for_application.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(2);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
        assertThat(eventsV1.get(3).getClass(), is(CoreMatchers.equalTo(ApplicationsResulted.class)));

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-next-hearing-new-amendment-for-judicial-result-which-dont-creates-next-hearing-2_for_application.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(3));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ApplicationsResulted.class)));
    }



    @Test
    public void shouldRaiseNextHearingDeletedEventWhenNextHearingCreatedFirstResultAndAmendedWithAutoApplicationInSecondResult() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-next-hearing-after-amend-auto-application-1.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
        final UUID nextHearingId = nextHearingsRequested.getHearing().getId();

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-next-hearing-after-amend-auto-application-2.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(6));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(secondEvents.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        assertThat(secondEvents.get(4).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        final DeleteNextHearingsRequested deleteNextHearingsRequested = (DeleteNextHearingsRequested) secondEvents.get(5);
        assertThat(deleteNextHearingsRequested.getHearingId(), is(nextHearingId));
        assertThat(deleteNextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
    }

    @Test
    public void shouldRaiseNextHearingDeletedEventWhenNextHearingCreatedFirstResultAndAmendedWithAutoApplicationInSecondResultAndNotAllOffencesAreAmended() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-next-hearing-after-amend-auto-application-3.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
        final UUID nextHearingId = nextHearingsRequested.getHearing().getId();

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-next-hearing-after-amend-auto-application-4.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(6));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(secondEvents.get(3).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        assertThat(secondEvents.get(4).getClass(), is(CoreMatchers.equalTo(InitiateApplicationForCaseRequested.class)));
        final DeleteNextHearingsRequested deleteNextHearingsRequested = (DeleteNextHearingsRequested) secondEvents.get(5);
        assertThat(deleteNextHearingsRequested.getHearingId(), is(nextHearingId));
        assertThat(deleteNextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
    }

    @Test
    public void shouldRaiseDeletePreviousHearingsAndCreateNextHearingWhenNextHearingCreatedFirstResultAndAmendedSecondResultWithSameAdjournmentDetails() throws IOException {
        final UUID hearingId = randomUUID();

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV1 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-next-hearing-requested.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing1 = prosecutionCasesResultedV1.getHearing();
        final List<Object> eventsV1 = hearingAggregate.processHearingResults(hearing1, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());

        assertThat(eventsV1.size(), is(4));
        assertThat(eventsV1.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(eventsV1.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(eventsV1.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        final NextHearingsRequested nextHearingsRequested = (NextHearingsRequested) eventsV1.get(3);
        assertThat(nextHearingsRequested.getSeedingHearing().getSeedingHearingId(), is(hearingId));
        final UUID nextHearingId = nextHearingsRequested.getHearing().getId();

        hearingAggregate.apply(eventsV1);

        final ProsecutionCasesResultedV2 prosecutionCasesResultedV2 = ProsecutionCasesResultedV2.prosecutionCasesResultedV2()
                .withValuesFrom(convertFromFile("json/progression.event.hearing-resulted-with-delete-hearing-and-next-hearing-requested-after-amend.json", ProsecutionCasesResultedV2.class, hearingId.toString())).build();

        final Hearing hearing2 = prosecutionCasesResultedV2.getHearing();

        final List<Object> secondEvents = hearingAggregate.processHearingResults(hearing2, ZonedDateTime.now(), null, LocalDate.now(), referenceResultIds).collect(toList());
        assertThat(secondEvents.size(), is(4));

        assertThat(secondEvents.get(0).getClass(), is(CoreMatchers.equalTo(ProsecutionCaseDefendantListingStatusChangedV2.class)));
        assertThat(secondEvents.get(1).getClass(), is(CoreMatchers.equalTo(HearingResulted.class)));
        assertThat(secondEvents.get(2).getClass(), is(CoreMatchers.equalTo(ProsecutionCasesResultedV2.class)));
        assertThat(secondEvents.get(3).getClass(), is(CoreMatchers.equalTo(DeletePreviousHearingsAndCreateNextHearing.class)));
        final DeletePreviousHearingsAndCreateNextHearing deletePreviousHearingsAndCreateNextHearing = (DeletePreviousHearingsAndCreateNextHearing) secondEvents.get(3);
        assertThat(deletePreviousHearingsAndCreateNextHearing.getCreateNextHearing().getHearing().getId(), is(nextHearingId));
        assertThat(deletePreviousHearingsAndCreateNextHearing.getCreateNextHearing().getSeedingHearing().getSeedingHearingId(), is(hearingId));
    }





    @Test
    public void shouldRaiseCourtApplicationHearingDeletedWhenIsNotResulted(){
        final UUID applicationId = randomUUID();
        final UUID seedingHearingId = randomUUID();
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                .setJurisdictionType(JurisdictionType.CROWN)
                .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        final List<Object> events = hearingAggregate.deleteCourtApplicationHearing(hearing.getId(), applicationId, seedingHearingId).collect(toList());

        assertThat(events.size(), is(1));
        final CourtApplicationHearingDeleted courtApplicationHearingDeleted = (CourtApplicationHearingDeleted) events.get(0);

        assertThat(courtApplicationHearingDeleted.getHearingId(), is(hearing.getId()));
        assertThat(courtApplicationHearingDeleted.getApplicationId(), is(applicationId));
        assertThat(courtApplicationHearingDeleted.getSeedingHearingId(), is(seedingHearingId));

    }

    @Test
    public void shouldRaiseDeleteCourtApplicationHearingIgnoredWhenIsResulted(){
        final UUID applicationId = randomUUID();
        final UUID seedingHearingId = randomUUID();
        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(toMap(randomUUID(), toMap(randomUUID(), singletonList(randomUUID()))))
                        .setConvicted(false)
                        .setCourtApplication(asList(CourtApplication.courtApplication()
                                .withId(applicationId)
                                .withJudicialResults(asList(JudicialResult.judicialResult().withJudicialResultId(randomUUID()).build()))
                                .build())))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        final List<Object> events = hearingAggregate.deleteCourtApplicationHearing(hearing.getId(), applicationId, seedingHearingId).collect(toList());

        assertThat(events.size(), is(1));
        final DeleteCourtApplicationHearingIgnored courtApplicationHearingIgnored = (DeleteCourtApplicationHearingIgnored) events.get(0);

        assertThat(courtApplicationHearingIgnored.getHearingId(), is(hearing.getId()));
        assertThat(courtApplicationHearingIgnored.getApplicationId(), is(applicationId));
        assertThat(courtApplicationHearingIgnored.getSeedingHearingId(), is(seedingHearingId));

    }

    @Test
    public void shouldNotMoveOffencesWhenHearingHasOneCaseMultipleSeedingHearingForExtendedHearing(){

        final UUID seedingHearingId = randomUUID();
        final UUID seedingHearingId2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(toMap(randomUUID(), toMap(randomUUID(), asList(offenceId1, offenceId2, randomUUID()))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId2))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));

    }

    @Test
    void shouldNotMoveOffenceWhenExtendedHearingHasMultipleCaseMultipleSeedingHearing(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID case2 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID defendant2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, toMap(defendant1, asList(offenceId1, offenceId2, offenceId3)),
                                case2, toMap(defendant2, asList(offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));
    }

    @Test
    void shouldNotMoveOffenceWhenExtendedHearingHasMultipleCaseMultipleSeedingHearingAndOneCaseDeletedWithRaceCondition(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID case2 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID defendant2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, toMap(defendant1, asList(offenceId1, offenceId2, offenceId3)),
                                case2, toMap(defendant2, asList(offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.removeOffenceFromHearing(hearing.getId(), Arrays.asList(offenceId1, offenceId2, offenceId3), true).collect(toList());


        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));

    }

    @Test
    void shouldNotMoveDefendantIfDefendantDoesNotHaveSeededOffencesWhenHearingHasMultipleCaseForExtendedHearing(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID case2 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID defendant2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2), defendant2, asList(offenceId3, offenceId4)),
                                case2, Map.of(defendant1, asList(randomUUID()))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));
    }



    @Test
    public void shouldNotMoveOffencesWhenHearingResultedByFirstHearingWithOneCase(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1Id = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(toMap(case1Id, toMap(randomUUID(), asList(offenceId1, offenceId2))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));

    }

    @Test
    public void shouldMoveNewOffenceWhenHearingResultedByFirstHearingWithMultipleCase(){
        final UUID seedingHearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID offenceNewId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(randomUUID(), toMap(randomUUID(), asList(offenceId1, offenceId2)),
                                randomUUID(), toMap(randomUUID(), asList(offenceId3, offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId,offenceId3, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(HearingOffencesUpdatedV2.hearingOffencesUpdatedV2()
                        .withHearingId(hearing.getId())
                        .withDefendantId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId())
                        .withNewOffences(singletonList(Offence.offence()
                                .withId(offenceNewId)
                                .build()))
                .build());

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(1));

        final OffencesMovedToNewNextHearing offencesMovedToNewNextHearing = (OffencesMovedToNewNextHearing) events.get(0);
        assertThat(offencesMovedToNewNextHearing.getHearingId(), is (moveOffencesFromNextHearing.getNewHearingId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getId(), is(hearing.getProsecutionCases().get(0).getId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().get(0).getId(), is(offenceNewId));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getNewDefendants(), is(nullValue()));
    }

    @Test
    public void shouldMoveNewOffenceWhenHearingResultedByFirstHearingWithMultipleCaseForRaceConditions(){
        final UUID seedingHearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID offenceNewId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(randomUUID(), toMap(randomUUID(), asList(offenceId1, offenceId2)),
                                randomUUID(), toMap(randomUUID(), asList(offenceId3, offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId,offenceId3, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(HearingOffencesUpdatedV2.hearingOffencesUpdatedV2()
                .withHearingId(hearing.getId())
                .withDefendantId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId())
                .withNewOffences(singletonList(Offence.offence()
                        .withId(offenceNewId)
                        .build()))
                .build());

        hearingAggregate.removeOffenceFromHearing(hearing.getId(), Arrays.asList(offenceId1, offenceId2, offenceNewId), true).collect(toList());


        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(1));

        final OffencesMovedToNewNextHearing offencesMovedToNewNextHearing = (OffencesMovedToNewNextHearing) events.get(0);
        assertThat(offencesMovedToNewNextHearing.getHearingId(), is (moveOffencesFromNextHearing.getNewHearingId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getId(), is(hearing.getProsecutionCases().get(0).getId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().get(0).getId(), is(offenceNewId));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getNewDefendants(), is(nullValue()));
    }


    @Test
    public void shouldMoveNewOffenceWhenExtendedHearingResultedByFirstHearingWithMultipleCase(){
        final UUID seedingHearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID offenceNewId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(randomUUID(), toMap(randomUUID(), asList(offenceId1, offenceId2, offenceId3)),
                                randomUUID(), toMap(randomUUID(), asList(offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(HearingOffencesUpdatedV2.hearingOffencesUpdatedV2()
                .withHearingId(hearing.getId())
                .withDefendantId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId())
                .withNewOffences(singletonList(Offence.offence()
                        .withId(offenceNewId)
                        .build()))
                .build());

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(1));

        final OffencesMovedToNewNextHearing offencesMovedToNewNextHearing = (OffencesMovedToNewNextHearing) events.get(0);
        assertThat(offencesMovedToNewNextHearing.getHearingId(), is (moveOffencesFromNextHearing.getNewHearingId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getId(), is(hearing.getProsecutionCases().get(0).getId()));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().size(), is(1));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getSeededDefendants().get(0).getSeededOffences().get(0).getId(), is(offenceNewId));
        assertThat(offencesMovedToNewNextHearing.getSeededCase().get(0).getNewDefendants(), is(nullValue()));
    }

    @Test
    public void shouldNotMoveNewOffenceWhenHearingResultedByFirstHearingWithMultipleCaseThenNewOffenceDeletedFromHearing(){
        final UUID seedingHearingId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        final UUID offenceId4 = randomUUID();
        final UUID offenceNewId = randomUUID();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(randomUUID(), toMap(randomUUID(), asList(offenceId1, offenceId2)),
                                randomUUID(), toMap(randomUUID(), asList(offenceId3, offenceId4))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId,offenceId3, seedingHearingId, offenceId4, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));
        hearingAggregate.apply(HearingOffencesUpdatedV2.hearingOffencesUpdatedV2()
                .withHearingId(hearing.getId())
                .withDefendantId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId())
                .withNewOffences(singletonList(Offence.offence()
                        .withId(offenceNewId)
                        .build()))
                .build());
        hearingAggregate.apply(OffencesRemovedFromHearing.offencesRemovedFromHearing()
                        .withHearingId(hearing.getId())
                        .withOffenceIds(singletonList(offenceNewId))
                        .withDefendantIds(new ArrayList<>())
                        .withProsecutionCaseIds(new ArrayList())
                .build());

        final MoveOffencesFromOldNextHearing moveOffencesFromNextHearing = MoveOffencesFromOldNextHearing.moveOffencesFromOldNextHearing()
                .withNewHearingId(randomUUID())
                .withOldHearingId(hearing.getId())
                .withSeedingHearingId(seedingHearingId)
                .build();

        final List<Object> events = hearingAggregate.moveOffencesFromHearing(moveOffencesFromNextHearing).collect(toList());
        assertThat(events.size(), is(0));

    }


    @Test
    public void shouldMoveOffencesToHearingForExistingDefendant(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();


        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId, offenceId2, seedingHearingId))
                        .setConvicted(false))
                .build();

        hearingAggregate.apply(createHearingResulted(hearing));

        final MoveOffencesToNewNextHearing moveOffencesToNextHearing = MoveOffencesToNewNextHearing.moveOffencesToNewNextHearing()
                .withHearingId(hearing.getId())
                .withSeededCase(singletonList(SeededCase.seededCase()
                        .withId(case1)
                        .withSeededDefendants(singletonList(SeededDefendant.seededDefendant()
                                .withId(defendant1)
                                .withSeededOffences(singletonList(Offence.offence()
                                        .withId(offenceId3)
                                        .build()))
                                .build()))
                        .build()))
                .build();

        final List<Object> events = hearingAggregate.moveOffencesToHearing(moveOffencesToNextHearing).collect(toList());
        assertThat(events.size(), is(1));
        final AddedOffencesMovedToHearing addedOffencesMovedToHearing = (AddedOffencesMovedToHearing) events.get(0);
        assertThat(addedOffencesMovedToHearing.getHearingId(), is(hearing.getId()));
        assertThat(addedOffencesMovedToHearing.getDefendantId(), is(defendant1));
        assertThat(addedOffencesMovedToHearing.getNewOffences().size(), is(1));
        assertThat(addedOffencesMovedToHearing.getNewOffences().get(0).getId(), is(offenceId3));

    }


    @Test
    public void shouldKeepsSeedHearingsWhenHearingEnrich(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                        .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                        .setJurisdictionType(JurisdictionType.CROWN)
                                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                                        .setConvicted(false))
                                .build())
                .build());

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                        .setConvicted(false))
                .build();
        final Stream<Object> eventStream = hearingAggregate.enrichInitiateHearing(hearing);

        final List<Object> events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingInitiateEnriched.class));
        final HearingInitiateEnriched hearingInitiateEnriched = (HearingInitiateEnriched) events.get(0);
        assertThat(hearingInitiateEnriched.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getSeedingHearing(), is(nullValue()));

        final Stream<Object> events2 = hearingAggregate.populateHearingToProbationCaseWorker();
        final HearingPopulatedToProbationCaseworker event = (HearingPopulatedToProbationCaseworker) events2.findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getSeedingHearing(), is(notNullValue()));
        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getSeedingHearing().getSeedingHearingId(), is(seedingHearingId));

    }

    @Test
    public void shouldAddOffencesWhenHearingEnrichedAfter(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                                .setConvicted(false))
                        .build())
                .build());

        AddedOffencesMovedToHearing addedOffencesMovedToHearing = (AddedOffencesMovedToHearing) hearingAggregate.moveOffencesToHearing(MoveOffencesToNewNextHearing.moveOffencesToNewNextHearing()
                .withHearingId(randomUUID())
                .withSeededCase(singletonList(SeededCase.seededCase()
                        .withId(case1)
                        .withSeededDefendants(singletonList(SeededDefendant.seededDefendant()
                                .withId(defendant1)
                                .withSeededOffences(singletonList(Offence.offence()
                                        .withId(offenceId2)
                                        .build()))
                                .build()))
                        .build()))
                .build()).toList().get(0);
        assertThat(addedOffencesMovedToHearing.getIsHearingInitiateEnriched(), is(false));

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                        .setConvicted(false))
                .build();

        final Stream<Object> eventStream = hearingAggregate.enrichInitiateHearing(hearing);

        final List<Object> events = eventStream.collect(toList());
        assertThat(events.get(0), Matchers.instanceOf(HearingInitiateEnriched.class));

        final Stream<Object> events2 = hearingAggregate.populateHearingToProbationCaseWorker();
        HearingPopulatedToProbationCaseworker event = (HearingPopulatedToProbationCaseworker) events2.findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));

        final Hearing hearing2 = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                        .setConvicted(false))
                .build();
        final Stream<Object> events3 = hearingAggregate.updateDefendantListingStatus(hearing2, HearingListingStatus.HEARING_INITIALISED, false, new ArrayList<>());
        event = (HearingPopulatedToProbationCaseworker) events3.filter(obj -> obj instanceof HearingPopulatedToProbationCaseworker).findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));
        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(1).getId(), is(offenceId2));

        assertThat(hearingAggregate.getNewOffences().contains(offenceId2), is(true));

    }

    @Test
    public void shouldNotAddOffencesWhenHearingEnrichedBefore(){
        final UUID seedingHearingId = randomUUID();
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                                .setConvicted(false))
                        .build())
                .build());

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                        .setSeedingHearingIds(Map.of(offenceId1, seedingHearingId))
                        .setConvicted(false))
                .build();

         hearingAggregate.enrichInitiateHearing(hearing);

        final Stream<Object> eventStream = hearingAggregate.moveOffencesToHearing(MoveOffencesToNewNextHearing.moveOffencesToNewNextHearing()
                .withHearingId(randomUUID())
                .withSeededCase(singletonList(SeededCase.seededCase()
                        .withId(case1)
                        .withSeededDefendants(singletonList(SeededDefendant.seededDefendant()
                                .withId(defendant1)
                                .withSeededOffences(singletonList(Offence.offence()
                                        .withId(offenceId2)
                                        .build()))
                                .build()))
                        .build()))
                .build());



        final List<Object> events = eventStream.collect(toList());
        AddedOffencesMovedToHearing addedOffencesMovedToHearing = (AddedOffencesMovedToHearing) events.get(0);
        assertThat(addedOffencesMovedToHearing.getIsHearingInitiateEnriched(), is(true));


        final Stream<Object> events2 = hearingAggregate.populateHearingToProbationCaseWorker();
        final HearingPopulatedToProbationCaseworker event = (HearingPopulatedToProbationCaseworker) events2.findFirst().get();

        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(1));
        assertThat(event.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));

        assertThat(hearingAggregate.getNewOffences().contains(offenceId2), is(true));
    }


    @Test
    void shouldAddWholeCaseToAggregateIfTheCaseIsNotThere(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID case2 = randomUUID();
        final UUID defendant2 = randomUUID();
        final UUID offenceId2 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                .setConvicted(false))
                        .build())
                .build());

        final List<ProsecutionCase> cases = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case2, Map.of(defendant2, asList(offenceId2))))
                        .setConvicted(false))
                .build().getProsecutionCases();


        final CaseAddedToHearingBdf caseAddedToHearingBdf = hearingAggregate.addCasesToHearingBdf(randomUUID(), cases)
                .filter( CaseAddedToHearingBdf.class::isInstance)
                .map(CaseAddedToHearingBdf.class::cast).toList().get(0);

        assertThat(caseAddedToHearingBdf.getProsecutionCases().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(1));

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(2));

    }

    @Test
    void shouldAddWholeCaseToAggregateIfTheCaseIsNull(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID case2 = randomUUID();
        final UUID defendant2 = randomUUID();
        final UUID offenceId2 = randomUUID();

        Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                        .setConvicted(false))
                .build();
        hearing = Hearing.hearing().withValuesFrom(hearing).withProsecutionCases(null).build();
        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(hearing)
                .build());

        final List<ProsecutionCase> cases = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case2, Map.of(defendant2, asList(offenceId2))))
                        .setConvicted(false))
                .build().getProsecutionCases();


        final CaseAddedToHearingBdf caseAddedToHearingBdf = hearingAggregate.addCasesToHearingBdf(randomUUID(), cases)
                .filter( CaseAddedToHearingBdf.class::isInstance)
                .map(CaseAddedToHearingBdf.class::cast).toList().get(0);

        assertThat(caseAddedToHearingBdf.getProsecutionCases().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(1));

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(1));

    }

    @Test
    void shouldAddOnlySelectedDefendantsToAggregateIfTheDefendantIsNotThere(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID defendant2 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final UUID defendant3 = randomUUID();
        final UUID offenceId3 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                .setConvicted(false))
                        .build())
                .build());
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));

        final List<ProsecutionCase> cases = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1), defendant2, asList(offenceId2), defendant3, asList(offenceId3))))
                        .setConvicted(false))
                .build().getProsecutionCases();


        final CaseAddedToHearingBdf caseAddedToHearingBdf = hearingAggregate.addCasesToHearingBdf(randomUUID(), cases)
                .filter( CaseAddedToHearingBdf.class::isInstance)
                .map(CaseAddedToHearingBdf.class::cast).toList().get(0);

        assertThat(caseAddedToHearingBdf.getProsecutionCases().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().size(), is(3));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(1).getOffences().size(), is(1));

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(3));

    }

    @Test
    void shouldAddOnlySelectedOffencesToAggregateIfTheOffenceIsNotThere(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1))))
                                .setConvicted(false))
                        .build())
                .build());
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(1));

        final List<ProsecutionCase> cases = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2, offenceId3))))
                        .setConvicted(false))
                .build().getProsecutionCases();


        final CaseAddedToHearingBdf caseAddedToHearingBdf = hearingAggregate.addCasesToHearingBdf(randomUUID(), cases)
                .filter( CaseAddedToHearingBdf.class::isInstance)
                .map(CaseAddedToHearingBdf.class::cast).toList().get(0);

        assertThat(caseAddedToHearingBdf.getProsecutionCases().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(3));


        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(3));

    }

    @Test
    void shouldNotUpdateAggregateIfAllOfTheAreInAggregate(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();

        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2, offenceId3))))
                                .setConvicted(false))
                        .build())
                .build());
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(3));

        final List<ProsecutionCase> cases = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId2, offenceId3))))
                        .setConvicted(false))
                .build().getProsecutionCases();


        final CaseAddedToHearingBdf caseAddedToHearingBdf = hearingAggregate.addCasesToHearingBdf(randomUUID(), cases)
                .filter( CaseAddedToHearingBdf.class::isInstance)
                .map(CaseAddedToHearingBdf.class::cast).toList().get(0);

        assertThat(caseAddedToHearingBdf.getProsecutionCases().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(caseAddedToHearingBdf.getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(2));

        assertThat(hearingAggregate.getHearing().getProsecutionCases().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().size(), is(1));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size(), is(3));

    }

    public <T> T convertFromFile(final String url, final Class<T> clazz, String hearingId) throws IOException {
        final String content = readFileToString(new File(this.getClass().getClassLoader().getResource(url).getFile())).replace("HEARING_ID", hearingId);
        return OBJECT_MAPPER.readValue(content, clazz);
    }

    @Test
    public void shouldUnallocateHearingWhenCourtroomIsRemoved() {
        // Given
        final UUID hearingId = randomUUID();
        final Integer estimatedMinutes = 30;
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtCentre(CourtCentre.courtCentre().build())
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.unallocateHearingWhenCourtroomIsRemoved(hearingId, estimatedMinutes);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(2));
        assertThat(events.get(0), instanceOf(HearingUnallocatedCourtroomRemoved.class));
        assertThat(events.get(1), instanceOf(ProsecutionCaseDefendantListingStatusChangedV2.class));

        final HearingUnallocatedCourtroomRemoved unallocatedEvent = (HearingUnallocatedCourtroomRemoved) events.get(0);
        assertThat(unallocatedEvent.getHearingId(), is(hearingId));
        assertThat(unallocatedEvent.getEstimatedMinutes(), is(estimatedMinutes));
    }

    @Test
    public void shouldReturnEmptyStreamWhenHearingIsDeleted() {
        // Given
        final UUID hearingId = randomUUID();
        final Integer estimatedMinutes = 30;
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());
        hearingAggregate.apply(HearingDeleted.hearingDeleted()
                .withHearingId(hearingId)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.unallocateHearingWhenCourtroomIsRemoved(hearingId, estimatedMinutes);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(0));
    }


    @Test
    public void shouldReturnEmptyStreamWhenHearingIsResulted() {
        // Given
        final UUID hearingId = randomUUID();
        final Integer estimatedMinutes = 30;
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());
        hearingAggregate.apply(HearingResulted.hearingResulted()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.unallocateHearingWhenCourtroomIsRemoved(hearingId, estimatedMinutes);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(0));
    }

    @Test
    public void shouldNotGenerateProsecutionCaseDefendantListingStatusChangedV2EventWhenUnallocatingHearingForMags() {
        // Given
        final UUID hearingId = randomUUID();
        final Integer estimatedMinutes = 45;
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.MAGISTRATES)
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.unallocateHearingWhenCourtroomIsRemoved(hearingId, estimatedMinutes);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(0));
    }

    @Test
    public void shouldUpdateHearingListingStatusToSentForListingWhenUnallocatingHearing() {
        // Given
        final UUID hearingId = randomUUID();
        final Integer estimatedMinutes = 60;
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtCentre(CourtCentre.courtCentre().build())
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.unallocateHearingWhenCourtroomIsRemoved(hearingId, estimatedMinutes);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(2));

    }

    @Test
    public void shouldPreserveIsYouthFromHearing_whenPayloadMissing_onAdhocRelatedHearingUpdate() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final Defendant hearingDefendant = Defendant.defendant()
                .withId(defendantId)
                .withProsecutionCaseId(caseId)
                .withIsYouth(true)
                .withOffences(singletonList(Offence.offence().withId(offenceId).build()))
                .build();

        final ProsecutionCase hearingCase = ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withDefendants(singletonList(hearingDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(hearingCase))
                .build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched().withHearing(hearing).build());

        final Defendant payloadDefendant = Defendant.defendant()
                .withId(defendantId)
                .withProsecutionCaseId(caseId)
                .withOffences(singletonList(Offence.offence().withId(offenceId).build()))
                .build();

        final ProsecutionCase payloadCase = ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withDefendants(singletonList(payloadDefendant))
                .build();

        final HearingListingNeeds hearingListingNeeds = HearingListingNeeds.hearingListingNeeds()
                .withId(hearingId)
                .withProsecutionCases(new ArrayList<>(singletonList(payloadCase)))
                .build();

        final Stream<Object> events = hearingAggregate.updateRelatedHearingForAdhocHearing(hearingListingNeeds, false);
        final Optional<RelatedHearingUpdatedForAdhocHearing> relatedHearingUpdated = events
                .filter(RelatedHearingUpdatedForAdhocHearing.class::isInstance)
                .map(RelatedHearingUpdatedForAdhocHearing.class::cast)
                .findFirst();

        assertThat(relatedHearingUpdated.isPresent(), is(true));
        final Defendant mergedDefendant = relatedHearingUpdated.get()
                .getHearingRequest()
                .getProsecutionCases()
                .get(0)
                .getDefendants()
                .get(0);
        assertThat(mergedDefendant.getIsYouth(), is(true));
    }

    @Test
    public void shouldUpdateSearchIndexAndViewStoreV2WithCorrectValues() {
        // Given
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();
        final HearingListingStatus hearingListingStatus = HearingListingStatus.HEARING_INITIALISED;
        final Boolean notifyNCES = true;

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.updateSearchIndexAndViewStoreV2(hearing, hearingListingStatus, notifyNCES);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(1));
        assertThat(events.get(0), instanceOf(ProsecutionCaseDefendantListingStatusChangedV2.class));

        final ProsecutionCaseDefendantListingStatusChangedV2 listingStatusEvent =
                (ProsecutionCaseDefendantListingStatusChangedV2) events.get(0);
        assertThat(listingStatusEvent.getHearing(), is(hearing));
        assertThat(listingStatusEvent.getHearingListingStatus(), is(hearingListingStatus));
        assertThat(listingStatusEvent.getNotifyNCES(), is(notifyNCES));
    }

    @Test
    public void shouldUpdateSearchIndexAndViewStoreV2WithSentForListingStatus() {
        // Given
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.MAGISTRATES)
                .build();
        final HearingListingStatus hearingListingStatus = HearingListingStatus.SENT_FOR_LISTING;
        final Boolean notifyNCES = false;

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.updateSearchIndexAndViewStoreV2(hearing, hearingListingStatus, notifyNCES);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(1));

        final ProsecutionCaseDefendantListingStatusChangedV2 listingStatusEvent =
                (ProsecutionCaseDefendantListingStatusChangedV2) events.get(0);
        assertThat(listingStatusEvent.getHearingListingStatus(), is(HearingListingStatus.SENT_FOR_LISTING));
        assertThat(listingStatusEvent.getNotifyNCES(), is(false));
    }


    @Test
    public void shouldUpdateSearchIndexAndViewStoreV2WithNotifyNCESAsTrue() {
        // Given
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();
        final HearingListingStatus hearingListingStatus = HearingListingStatus.HEARING_INITIALISED;
        final Boolean notifyNCES = true;

        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.updateSearchIndexAndViewStoreV2(hearing, hearingListingStatus, notifyNCES);

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(1));

        final ProsecutionCaseDefendantListingStatusChangedV2 listingStatusEvent =
                (ProsecutionCaseDefendantListingStatusChangedV2) events.get(0);
        assertThat(listingStatusEvent.getNotifyNCES(), is(true));
    }

    @Test
    void shouldRaiseReplayHearingConfirmedEventIfHearingWasCreated(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();
        hearingAggregate.apply(ProsecutionCaseDefendantListingStatusChangedV3.prosecutionCaseDefendantListingStatusChangedV3()
                .withHearing(CoreTestTemplates.hearing(defaultArguments()
                                .setJurisdictionType(JurisdictionType.CROWN)
                                .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2, offenceId3))))
                                .setConvicted(false))
                        .build())
                .build());

        final ReplayHearingConfirmed replayHearingConfirmed =  ReplayHearingConfirmed.replayHearingConfirmed()
                .withConfirmedHearing(ConfirmedHearing.confirmedHearing()
                        .withId(randomUUID())
                        .build())
                .build();

        List<Object> events =  hearingAggregate.replayHearingConfirmed(replayHearingConfirmed).toList();

        assertThat(events.size(), is(1));
        assertThat(events.get(0).getClass().getName(), is("uk.gov.justice.progression.courts.HearingConfirmedReplayed"));


    }

    @Test
    void shouldMarkReplayHearingConfirmedEventUntilHearingIsCreatedV3(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();

        final ReplayHearingConfirmed replayHearingConfirmed =  ReplayHearingConfirmed.replayHearingConfirmed()
                .withConfirmedHearing(ConfirmedHearing.confirmedHearing()
                        .withId(randomUUID())
                        .build())
                .build();

        List<Object> events =  hearingAggregate.replayHearingConfirmed(replayHearingConfirmed).toList();

        assertThat(events.size(), is(1));
        assertThat(events.get(0).getClass().getName(), is("uk.gov.justice.progression.courts.MarkedHearingConfirmedForReplay"));

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2, offenceId3))))
                        .setConvicted(false))
                .build();

        List<Object> events2 =  hearingAggregate.updateDefendantListingStatusV3(hearing, HearingListingStatus.HEARING_INITIALISED, false,  ListNextHearingsV3.listNextHearingsV3().build()).toList();
        assertThat(events2.size(), is(4));
        assertThat(events2.stream().anyMatch(e -> e.getClass().getName().equals("uk.gov.justice.core.courts.ProsecutionCaseDefendantListingStatusChangedV3")), is(true));
        assertThat(events2.stream().anyMatch(e -> e.getClass().getName().equals("uk.gov.justice.progression.courts.HearingConfirmedReplayed")), is(true));
        HearingConfirmedReplayed hearingConfirmedReplayed = events2.stream()
                .filter(e -> e.getClass().getName().equals("uk.gov.justice.progression.courts.HearingConfirmedReplayed"))
                .map(HearingConfirmedReplayed.class::cast)
                .findAny().orElseThrow();

        assertThat(hearingConfirmedReplayed.getConfirmedHearing(), notNullValue());
        assertThat(hearingConfirmedReplayed.getHearingInProgression(), notNullValue());

    }

    @Test
    void shouldMarkReplayHearingConfirmedEventUntilHearingIsCreatedV2(){
        final UUID case1 = randomUUID();
        final UUID defendant1 = randomUUID();
        final UUID offenceId1 = randomUUID();

        final UUID offenceId2 = randomUUID();
        final UUID offenceId3 = randomUUID();

        final ReplayHearingConfirmed replayHearingConfirmed =  ReplayHearingConfirmed.replayHearingConfirmed()
                .withConfirmedHearing(ConfirmedHearing.confirmedHearing()
                        .withId(randomUUID())
                        .build())
                .build();

        List<Object> events =  hearingAggregate.replayHearingConfirmed(replayHearingConfirmed).toList();

        assertThat(events.size(), is(1));
        assertThat(events.get(0).getClass().getName(), is("uk.gov.justice.progression.courts.MarkedHearingConfirmedForReplay"));

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments()
                        .setJurisdictionType(JurisdictionType.CROWN)
                        .setStructure(Map.of(case1, Map.of(defendant1, asList(offenceId1, offenceId2, offenceId3))))
                        .setConvicted(false))
                .build();

        List<Object> events2 =  hearingAggregate.updateDefendantListingStatus(hearing, HearingListingStatus.HEARING_INITIALISED, false,  new ArrayList<>()).toList();
        assertThat(events2.size(), is(4));
        assertThat(events2.stream().anyMatch(e -> e.getClass().getName().equals("uk.gov.justice.core.courts.ProsecutionCaseDefendantListingStatusChangedV2")), is(true));
        assertThat(events2.stream().anyMatch(e -> e.getClass().getName().equals("uk.gov.justice.progression.courts.HearingConfirmedReplayed")), is(true));
        HearingConfirmedReplayed hearingConfirmedReplayed = events2.stream()
                .filter(e -> e.getClass().getName().equals("uk.gov.justice.progression.courts.HearingConfirmedReplayed"))
                .map(HearingConfirmedReplayed.class::cast)
                .findAny().orElseThrow();

        assertThat(hearingConfirmedReplayed.getConfirmedHearing(), notNullValue());
        assertThat(hearingConfirmedReplayed.getHearingInProgression(), notNullValue());
    }

    @Test
    public void shouldCreateEventHearingRemoveDuplicateApplicationBdf() {
        // Given
        List<CourtApplication> courtApplicationList = getDuplicateCourtApplications();

        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtApplications(courtApplicationList)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();


        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.removeDuplicateApplicationByBdf();

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(1));

        final EventHearingRemoveDuplicateApplicationBdf hearingRemoveDuplicateApplicationBdf =
                (EventHearingRemoveDuplicateApplicationBdf) events.get(0);
        assertThat(hearingRemoveDuplicateApplicationBdf.getHearing().getCourtApplications().size(), is(5));
    }

    @Test
    public void shouldCreateEventHearingRemoveDuplicateApplicationBdfWithNoApplication() {
        // Given
        final UUID hearingId = randomUUID();
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withJurisdictionType(JurisdictionType.CROWN)
                .build();


        hearingAggregate.apply(HearingInitiateEnriched.hearingInitiateEnriched()
                .withHearing(hearing)
                .build());

        // When
        final Stream<Object> eventStream = hearingAggregate.removeDuplicateApplicationByBdf();

        // Then
        final List<Object> events = eventStream.collect(toList());
        assertThat(events.size(), is(1));

        final EventHearingRemoveDuplicateApplicationBdf hearingRemoveDuplicateApplicationBdf =
                (EventHearingRemoveDuplicateApplicationBdf) events.get(0);
        assertTrue(hearingRemoveDuplicateApplicationBdf.getHearing().getCourtApplications() == null);
    }

    private List<CourtApplication> getDuplicateCourtApplications() {
        // Given set of 5 unique court applications
        UUID caId1 = UUID.randomUUID();
        UUID caId2 = UUID.randomUUID();
        UUID caId3 = UUID.randomUUID();
        UUID caId4 = UUID.randomUUID();
        UUID caId5 = UUID.randomUUID();

        List<CourtApplication> courtApplicationList = asList(CourtApplication.courtApplication().withId(caId1).build(),
                CourtApplication.courtApplication().withId(caId1).build(),
                CourtApplication.courtApplication().withId(caId2).build(),
                CourtApplication.courtApplication().withId(caId1).build(),
                CourtApplication.courtApplication().withId(caId1).build(),
                CourtApplication.courtApplication().withId(caId2).build(),
                CourtApplication.courtApplication().withId(caId3).build(),
                CourtApplication.courtApplication().withId(caId4).build(),
                CourtApplication.courtApplication().withId(caId5).build(),
                CourtApplication.courtApplication().withId(caId4).build(),
                CourtApplication.courtApplication().withId(caId5).build());
        return courtApplicationList;
    }

    @Test
    public void shouldAmendSummonsDataAndProduceSummonsDataPreparedEvent() {
        final UUID defendantId = randomUUID();
        final UUID caseId = randomUUID();

        hearingAggregate.createHearingDefendantRequest(singletonList(
                ListDefendantRequest.listDefendantRequest()
                        .withDefendantId(defendantId)
                        .withProsecutionCaseId(caseId)
                        .build())).collect(toList());

        setField(hearingAggregate, "hearing",
                Hearing.hearing()
                        .withCourtCentre(CourtCentre.courtCentre().withId(randomUUID()).withCode("testCode").build())
                        .withHearingDays(of(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .build());

        final SummonsApprovedOutcome summonsApprovedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(true)
                .withSummonsSuppressed(false)
                .build();

        final List<Object> events = hearingAggregate.amendSummonsData(summonsApprovedOutcome).collect(toList());

        assertThat(events.size(), is(1));
        assertThat(events.get(0), Matchers.instanceOf(SummonsDataPrepared.class));
        final SummonsDataPrepared prepared = (SummonsDataPrepared) events.get(0);
        assertThat(prepared.getSummonsData().getListDefendantRequests().get(0).getSummonsApprovedOutcome(), is(summonsApprovedOutcome));
        assertThat(prepared.getIsSummonsAmended(), is(true));
    }

    @Test
    public void shouldAmendSummonsDataAndPopulateConfirmedApplicationIds() {
        final UUID applicationId = randomUUID();

        final List<CourtApplicationPartyListingNeeds> list = new ArrayList<>();
        list.add(CourtApplicationPartyListingNeeds.courtApplicationPartyListingNeeds()
                .withCourtApplicationId(applicationId)
                .build());

        hearingAggregate.createHearingApplicationRequest(list).collect(toList());

        setField(hearingAggregate, "hearing",
                Hearing.hearing()
                        .withCourtCentre(CourtCentre.courtCentre().withId(randomUUID()).withCode("testCode").build())
                        .withHearingDays(of(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .build());

        final SummonsApprovedOutcome summonsApprovedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(true)
                .withSummonsSuppressed(false)
                .build();

        final List<Object> events = hearingAggregate.amendSummonsData(summonsApprovedOutcome).collect(toList());

        assertThat(events.size(), is(1));
        final SummonsDataPrepared prepared = (SummonsDataPrepared) events.get(0);
        assertThat(prepared.getSummonsData().getConfirmedApplicationIds(), notNullValue());
        assertThat(prepared.getSummonsData().getConfirmedApplicationIds().size(), is(1));
        assertThat(prepared.getSummonsData().getConfirmedApplicationIds().get(0), is(applicationId));
    }

    @Test
    public void shouldReturnEmptyStreamWhenNoListDefendantRequestsAndNoApplicationListingNeeds() {
        setField(hearingAggregate, "hearing",
                Hearing.hearing()
                        .withCourtCentre(CourtCentre.courtCentre().withId(randomUUID()).withCode("testCode").build())
                        .withHearingDays(of(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build()))
                        .build());

        final SummonsApprovedOutcome summonsApprovedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withPersonalService(true)
                .withSummonsSuppressed(false)
                .build();

        final List<Object> events = hearingAggregate.amendSummonsData(summonsApprovedOutcome).collect(toList());

        assertThat(events.size(), is(0));
    }

    @Test
    public void shouldReturnTrueForIsResultedWhenHearingListingStatusIsHearingResulted() {
        setField(hearingAggregate, "hearingListingStatus", HearingListingStatus.HEARING_RESULTED);

        assertThat(hearingAggregate.isResulted(), is(true));
    }

    @Test
    public void shouldReturnFalseForIsResultedWhenHearingListingStatusIsNotHearingResulted() {
        setField(hearingAggregate, "hearingListingStatus", HearingListingStatus.SENT_FOR_LISTING);

        assertThat(hearingAggregate.isResulted(), is(false));
    }
}
