package uk.gov.moj.cpp.progression.aggregate;

import static java.time.ZoneOffset.UTC;
import static java.time.ZonedDateTime.now;
import static java.util.Collections.emptyList;
import static java.util.Optional.empty;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.justice.core.courts.CourtCentre.courtCentre;
import static uk.gov.justice.core.courts.CustodialEstablishment.custodialEstablishment;
import static uk.gov.justice.core.courts.Defendant.defendant;
import static uk.gov.justice.core.courts.DefendantUpdate.defendantUpdate;
import static uk.gov.justice.core.courts.HearingType.hearingType;
import static uk.gov.justice.core.courts.JurisdictionType.MAGISTRATES;
import static uk.gov.justice.core.courts.ListHearingRequest.listHearingRequest;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.core.courts.Person.person;
import static uk.gov.justice.core.courts.PersonDefendant.personDefendant;
import static uk.gov.justice.core.courts.ProsecutionCase.prosecutionCase;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.progression.command.UpdateMatchedDefendantCustodialInformation.updateMatchedDefendantCustodialInformation;

import uk.gov.justice.core.courts.CustodialEstablishment;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantUpdate;
import uk.gov.justice.core.courts.DefendantsAddedToCourtProceedings;
import uk.gov.justice.core.courts.ListHearingRequest;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCaseCreated;
import uk.gov.justice.core.courts.ProsecutionCaseDefendantUpdated;
import uk.gov.moj.cpp.progression.events.DefendantCustodialInformationUpdateRequested;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CHD-3388: lastUpdated on the defendant's custodial establishment is stamped when the establishment
 * is set or changed, kept when it is unchanged, and copied from the source case to matched cases.
 */
class CaseAggregateCustodialEstablishmentLastUpdatedTest {

    private static final ZonedDateTime STORED_LAST_UPDATED = ZonedDateTime.of(2026, 1, 15, 10, 30, 0, 0, UTC);
    private static final ZonedDateTime SOURCE_LAST_UPDATED = ZonedDateTime.of(2026, 3, 1, 9, 0, 0, 0, UTC);

    private final UUID caseId = randomUUID();
    private final UUID defendantId = randomUUID();
    private final UUID masterDefendantId = randomUUID();
    private final UUID prisonAId = randomUUID();
    private final UUID prisonBId = randomUUID();

    private CaseAggregate caseAggregate;

    @BeforeEach
    void setUp() {
        caseAggregate = new CaseAggregate();
    }

    @Test
    void shouldStampLastUpdatedWhenEditCaseChangesThePrison() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));
        final ZonedDateTime before = now(UTC);

        final List<Object> events = caseAggregate.updateDefendantDetails(defendantUpdateWith(prison(prisonBId, "Prison B", null)), emptyList()).collect(toList());

        final ZonedDateTime after = now(UTC);
        assertThat(events, hasSize(2));
        final CustodialEstablishment updated = custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0));
        assertThat(updated.getId(), is(prisonBId));
        assertThat(updated.getLastUpdated(), isBetween(before, after));
        final DefendantCustodialInformationUpdateRequested updateRequested = (DefendantCustodialInformationUpdateRequested) events.get(1);
        assertThat(updateRequested.getCustodialEstablishment().getLastUpdated(), is(updated.getLastUpdated()));
    }

    @Test
    void shouldStampLastUpdatedWhenEditCaseSetsAPrisonForTheFirstTime() {
        givenStoredDefendantWith(null);
        final ZonedDateTime before = now(UTC);

        final List<Object> events = caseAggregate.updateDefendantDetails(defendantUpdateWith(prison(prisonAId, "Prison A", null)), emptyList()).collect(toList());

        assertThat(events, hasSize(2));
        assertThat(custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0)).getLastUpdated(), isBetween(before, now(UTC)));
    }

    @Test
    void shouldKeepStoredLastUpdatedWhenEditCaseLeavesThePrisonUnchanged() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));

        final List<Object> events = caseAggregate.updateDefendantDetails(defendantUpdateWith(prison(prisonAId, "Prison A", null)), emptyList()).collect(toList());

        assertThat(events, hasSize(1));
        assertThat(custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0)).getLastUpdated(), is(STORED_LAST_UPDATED));
    }

    @Test
    void shouldIgnoreAnIncomingLastUpdatedWhenThePrisonIsUnchanged() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));

        final List<Object> events = caseAggregate.updateDefendantDetails(defendantUpdateWith(prison(prisonAId, "Prison A", SOURCE_LAST_UPDATED)), emptyList()).collect(toList());

        assertThat(events, hasSize(1));
        assertThat(custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0)).getLastUpdated(), is(STORED_LAST_UPDATED));
    }

    @Test
    void shouldNotDateAnUnchangedPrisonThatWasStoredUndated() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", null));

        final List<Object> events = caseAggregate.updateDefendantDetails(defendantUpdateWith(prison(prisonAId, "Prison A", null)), emptyList()).collect(toList());

        assertThat(events, hasSize(1));
        assertThat(custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0)).getLastUpdated(), is(nullValue()));
    }

    @Test
    void shouldStampLastUpdatedWhenApplicationResultsChangeThePrison() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));
        final ZonedDateTime before = now(UTC);

        final List<Object> events = caseAggregate.updateDefendantCustodialInformation(caseId, masterDefendantId, defendantId, prison(prisonBId, "Prison B", null)).collect(toList());

        final ZonedDateTime after = now(UTC);
        assertThat(events, hasSize(2));
        final CustodialEstablishment updated = custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0));
        assertThat(updated.getLastUpdated(), isBetween(before, after));
        final DefendantCustodialInformationUpdateRequested updateRequested = (DefendantCustodialInformationUpdateRequested) events.get(1);
        assertThat(updateRequested.getCustodialEstablishment().getLastUpdated(), is(updated.getLastUpdated()));
    }

    @Test
    void shouldKeepStoredLastUpdatedWhenApplicationResultsRepeatTheSamePrison() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));

        final List<Object> events = caseAggregate.updateDefendantCustodialInformation(caseId, masterDefendantId, defendantId, prison(prisonAId, "Prison A", null)).collect(toList());

        assertThat(events, hasSize(2));
        assertThat(custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0)).getLastUpdated(), is(STORED_LAST_UPDATED));
        final DefendantCustodialInformationUpdateRequested updateRequested = (DefendantCustodialInformationUpdateRequested) events.get(1);
        assertThat(updateRequested.getCustodialEstablishment().getLastUpdated(), is(STORED_LAST_UPDATED));
    }

    @Test
    void shouldCopyTheSourceLastUpdatedToAMatchedDefendant() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));

        final List<Object> events = caseAggregate.updateDefendantCustodialInformationDetails(updateMatchedDefendantCustodialInformation()
                .withCaseId(caseId)
                .withMasterDefendantId(masterDefendantId)
                .withDefendants(List.of(defendantId))
                .withCustodialEstablishment(uk.gov.moj.cpp.progression.command.CustodialEstablishment.custodialEstablishment()
                        .withId(prisonBId)
                        .withName("Prison B")
                        .withCustody("Prison")
                        .withLastUpdated(SOURCE_LAST_UPDATED)
                        .build())
                .build()).collect(toList());

        assertThat(events, hasSize(1));
        final CustodialEstablishment updated = custodialEstablishmentOf((ProsecutionCaseDefendantUpdated) events.get(0));
        assertThat(updated.getId(), is(prisonBId));
        assertThat(updated.getLastUpdated(), is(SOURCE_LAST_UPDATED));
    }

    @Test
    void shouldNotUpdateAMatchedDefendantWhenOnlyTheLastUpdatedDiffers() {
        givenStoredDefendantWith(prison(prisonAId, "Prison A", STORED_LAST_UPDATED));

        final List<Object> events = caseAggregate.updateDefendantCustodialInformationDetails(updateMatchedDefendantCustodialInformation()
                .withCaseId(caseId)
                .withMasterDefendantId(masterDefendantId)
                .withDefendants(List.of(defendantId))
                .withCustodialEstablishment(uk.gov.moj.cpp.progression.command.CustodialEstablishment.custodialEstablishment()
                        .withId(prisonAId)
                        .withName("Prison A")
                        .withCustody("Prison")
                        .withLastUpdated(SOURCE_LAST_UPDATED)
                        .build())
                .build()).collect(toList());

        assertThat(events, hasSize(0));
    }

    @Test
    void shouldDateAPrisonPresentWhenTheCaseIsCreated() {
        final ZonedDateTime before = now(UTC);

        final List<Object> events = caseAggregate.createProsecutionCase(prosecutionCaseWith(List.of(
                caseDefendant(defendantId, prison(prisonAId, "Prison A", null)),
                caseDefendant(randomUUID(), null))), emptyList()).collect(toList());

        final ZonedDateTime after = now(UTC);
        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(ProsecutionCaseCreated.class));
        final List<Defendant> defendants = ((ProsecutionCaseCreated) events.get(0)).getProsecutionCase().getDefendants();
        assertThat(defendants.get(0).getPersonDefendant().getCustodialEstablishment().getLastUpdated(), isBetween(before, after));
        assertThat(defendants.get(1).getPersonDefendant().getCustodialEstablishment(), is(nullValue()));
    }

    @Test
    void shouldKeepALastUpdatedAlreadyPresentWhenTheCaseIsCreated() {
        final List<Object> events = caseAggregate.createProsecutionCase(prosecutionCaseWith(List.of(
                caseDefendant(defendantId, prison(prisonAId, "Prison A", SOURCE_LAST_UPDATED)))), emptyList()).collect(toList());

        final List<Defendant> defendants = ((ProsecutionCaseCreated) events.get(0)).getProsecutionCase().getDefendants();
        assertThat(defendants.get(0).getPersonDefendant().getCustodialEstablishment().getLastUpdated(), is(SOURCE_LAST_UPDATED));
    }

    @Test
    void shouldDateAPrisonPresentWhenDefendantsAreAddedToTheCase() {
        caseAggregate.apply(new ProsecutionCaseCreated(prosecutionCaseWith(List.of(caseDefendant(randomUUID(), null))), null));
        final ZonedDateTime before = now(UTC);

        final List<Object> events = caseAggregate.defendantsAddedToCourtProceedings(
                new ArrayList<>(List.of(caseDefendant(defendantId, prison(prisonAId, "Prison A", null)))),
                List.of(futureListHearingRequest()), empty()).collect(toList());

        final ZonedDateTime after = now(UTC);
        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(DefendantsAddedToCourtProceedings.class));
        final Defendant added = ((DefendantsAddedToCourtProceedings) events.get(0)).getDefendants().get(0);
        assertThat(added.getPersonDefendant().getCustodialEstablishment().getLastUpdated(), isBetween(before, after));
    }

    private void givenStoredDefendantWith(final CustodialEstablishment custodialEstablishment) {
        final Map<UUID, Defendant> defendantsMap = new HashMap<>();
        defendantsMap.put(defendantId, defendant()
                .withId(defendantId)
                .withProsecutionCaseId(caseId)
                .withMasterDefendantId(masterDefendantId)
                .withPersonDefendant(personDefendant()
                        .withPersonDetails(person().build())
                        .withCustodialEstablishment(custodialEstablishment)
                        .build())
                .build());
        setField(caseAggregate, "defendantsMap", defendantsMap);
    }

    private DefendantUpdate defendantUpdateWith(final CustodialEstablishment custodialEstablishment) {
        return defendantUpdate()
                .withId(defendantId)
                .withProsecutionCaseId(caseId)
                .withMasterDefendantId(masterDefendantId)
                .withPersonDefendant(personDefendant()
                        .withPersonDetails(person().build())
                        .withCustodialEstablishment(custodialEstablishment)
                        .build())
                .build();
    }

    private Defendant caseDefendant(final UUID id, final CustodialEstablishment custodialEstablishment) {
        return defendant()
                .withId(id)
                .withProsecutionCaseId(caseId)
                .withMasterDefendantId(id)
                .withOffences(new ArrayList<>(List.of(offence()
                        .withId(randomUUID())
                        .withOffenceDefinitionId(randomUUID())
                        .withOffenceCode("TFL123")
                        .withOffenceTitle("Offence title")
                        .withWording("Offence wording")
                        .withStartDate(now(UTC).toLocalDate())
                        .build())))
                .withPersonDefendant(personDefendant()
                        .withPersonDetails(person().build())
                        .withCustodialEstablishment(custodialEstablishment)
                        .build())
                .build();
    }

    private ProsecutionCase prosecutionCaseWith(final List<Defendant> defendants) {
        return prosecutionCase()
                .withId(caseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier()
                        .withCaseURN("TESTURN01")
                        .withProsecutionAuthorityId(randomUUID())
                        .withProsecutionAuthorityCode("TFL")
                        .build())
                .withDefendants(new ArrayList<>(defendants))
                .build();
    }

    private static ListHearingRequest futureListHearingRequest() {
        return listHearingRequest()
                .withCourtCentre(courtCentre().withId(randomUUID()).build())
                .withHearingType(hearingType().withId(randomUUID()).withDescription("First hearing").build())
                .withJurisdictionType(MAGISTRATES)
                .withListDefendantRequests(new ArrayList<>())
                .withListedStartDateTime(now(UTC).plusDays(7))
                .build();
    }

    private static CustodialEstablishment prison(final UUID id, final String name, final ZonedDateTime lastUpdated) {
        return custodialEstablishment()
                .withId(id)
                .withName(name)
                .withCustody("Prison")
                .withLastUpdated(lastUpdated)
                .build();
    }

    private static CustodialEstablishment custodialEstablishmentOf(final ProsecutionCaseDefendantUpdated prosecutionCaseDefendantUpdated) {
        assertThat(prosecutionCaseDefendantUpdated.getDefendant().getPersonDefendant(), is(notNullValue()));
        return prosecutionCaseDefendantUpdated.getDefendant().getPersonDefendant().getCustodialEstablishment();
    }

    private static Matcher<ZonedDateTime> isBetween(final ZonedDateTime from, final ZonedDateTime to) {
        return new TypeSafeMatcher<>() {
            @Override
            protected boolean matchesSafely(final ZonedDateTime actual) {
                return !actual.isBefore(from) && !actual.isAfter(to);
            }

            @Override
            public void describeTo(final Description description) {
                description.appendText("a date time between ").appendValue(from).appendText(" and ").appendValue(to);
            }
        };
    }
}
