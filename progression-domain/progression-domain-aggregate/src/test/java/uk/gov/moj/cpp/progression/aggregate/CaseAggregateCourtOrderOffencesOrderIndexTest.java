package uk.gov.moj.cpp.progression.aggregate;

import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.core.courts.ProsecutionCase.prosecutionCase;
import static uk.gov.justice.core.courts.ProsecutionCaseCreated.prosecutionCaseCreated;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned.courtOrderOffencesOrderIndexAssigned;
import static uk.gov.justice.progression.courts.DefendantOffenceOrderIndexes.defendantOffenceOrderIndexes;

import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.progression.courts.CourtOrderOffencesOrderIndexAssigned;
import uk.gov.justice.progression.courts.DefendantOffenceOrderIndexes;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class CaseAggregateCourtOrderOffencesOrderIndexTest {

    private final UUID caseId = randomUUID();
    private final UUID applicationId = randomUUID();
    private final UUID hearingId = randomUUID();
    private final UUID firstDefendantId = randomUUID();
    private final UUID secondDefendantId = randomUUID();
    private final UUID firstOffenceId = randomUUID();
    private final UUID secondOffenceId = randomUUID();
    private final UUID thirdOffenceId = randomUUID();

    private CaseAggregate caseAggregate;

    @BeforeEach
    public void setUp() {
        caseAggregate = new CaseAggregate();
    }

    @Test
    public void shouldStartFromSeedWhenDefendantOffencesAreBelowIt() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 1), offence(secondOffenceId, 2)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId, secondOffenceId);

        assertThat(assigned.getApplicationId(), is(applicationId));
        assertThat(assigned.getHearingId(), is(hearingId));
        assertThat(assigned.getCaseId(), is(caseId));
        assertThat(assigned.getDefendantOffenceOrderIndexes(), hasSize(2));
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 500);
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(1), firstDefendantId, secondOffenceId, 501);
    }

    @Test
    public void shouldStartAfterDefendantMaxOrderIndexWhenItIsAboveSeed() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 600)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 601);
    }

    @Test
    public void shouldTreatMissingOffenceOrderIndexAsZero() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, null)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 500);
    }

    @Test
    public void shouldNumberEachDefendantSeparately() {
        createCase(
                defendant(firstDefendantId, offence(firstOffenceId, 1), offence(secondOffenceId, 2)),
                defendant(secondDefendantId, offence(thirdOffenceId, 700)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId, thirdOffenceId, secondOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 500);
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(1), secondDefendantId, thirdOffenceId, 701);
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(2), firstDefendantId, secondOffenceId, 501);
    }

    @Test
    public void shouldContinueFromLastAssignedOrderIndexOfDefendantForNextCourtOrder() {
        createCase(
                defendant(firstDefendantId, offence(firstOffenceId, 1), offence(secondOffenceId, 2)),
                defendant(secondDefendantId, offence(thirdOffenceId, 1)));
        assign(firstOffenceId, secondOffenceId);

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId, thirdOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 502);
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(1), secondDefendantId, thirdOffenceId, 500);
    }

    @Test
    public void shouldContinueFromLastAssignedOrderIndexAfterReplay() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 1)));
        caseAggregate.apply(courtOrderOffencesOrderIndexAssigned()
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withDefendantOffenceOrderIndexes(asList(
                        defendantOffenceOrderIndex(firstDefendantId, firstOffenceId, 503),
                        defendantOffenceOrderIndex(firstDefendantId, firstOffenceId, 501)))
                .build());

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 504);
    }

    @Test
    public void shouldRaiseEventWithNoOrderIndexesWhenNoOffenceIsOnProsecutionCase() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 1)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(randomUUID(), randomUUID());

        assertThat(assigned.getApplicationId(), is(applicationId));
        assertThat(assigned.getHearingId(), is(hearingId));
        assertThat(assigned.getCaseId(), is(caseId));
        assertThat(assigned.getDefendantOffenceOrderIndexes(), is(empty()));
    }

    @Test
    public void shouldRaiseEventWithNoOrderIndexesWhenProsecutionCaseDoesNotExist() {
        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId);

        assertThat(assigned.getCaseId(), is(caseId));
        assertThat(assigned.getDefendantOffenceOrderIndexes(), is(empty()));
    }

    @Test
    public void shouldNumberOnlyTheOffencesFoundOnProsecutionCase() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 1), offence(secondOffenceId, 2)));

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId, randomUUID(), secondOffenceId);

        assertThat(assigned.getDefendantOffenceOrderIndexes(), hasSize(2));
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 500);
        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(1), firstDefendantId, secondOffenceId, 501);
    }

    @Test
    public void shouldNotMoveOrderIndexOnWhenNoOffenceWasFound() {
        createCase(defendant(firstDefendantId, offence(firstOffenceId, 1)));
        assign(randomUUID());

        final CourtOrderOffencesOrderIndexAssigned assigned = assign(firstOffenceId);

        assertOrderIndex(assigned.getDefendantOffenceOrderIndexes().get(0), firstDefendantId, firstOffenceId, 500);
    }

    private CourtOrderOffencesOrderIndexAssigned assign(final UUID... offenceIds) {
        final List<Object> events = caseAggregate.assignCourtOrderOffencesOrderIndex(applicationId, hearingId, caseId, asList(offenceIds)).collect(toList());
        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(CourtOrderOffencesOrderIndexAssigned.class));
        return (CourtOrderOffencesOrderIndexAssigned) events.get(0);
    }

    private void createCase(final Defendant... defendants) {
        caseAggregate.apply(prosecutionCaseCreated()
                .withProsecutionCase(prosecutionCase()
                        .withId(caseId)
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN("TESTURN01").build())
                        .withDefendants(asList(defendants))
                        .build())
                .build());
    }

    private Defendant defendant(final UUID defendantId, final Offence... offences) {
        return Defendant.defendant()
                .withId(defendantId)
                .withMasterDefendantId(defendantId)
                .withProsecutionCaseId(caseId)
                .withOffences(asList(offences))
                .build();
    }

    private static Offence offence(final UUID offenceId, final Integer orderIndex) {
        return Offence.offence()
                .withId(offenceId)
                .withOrderIndex(orderIndex)
                .build();
    }

    private static DefendantOffenceOrderIndexes defendantOffenceOrderIndex(final UUID defendantId, final UUID offenceId, final int orderIndex) {
        return defendantOffenceOrderIndexes()
                .withDefendantId(defendantId)
                .withOffenceId(offenceId)
                .withOrderIndex(orderIndex)
                .build();
    }

    private static void assertOrderIndex(final DefendantOffenceOrderIndexes actual, final UUID defendantId, final UUID offenceId, final int orderIndex) {
        assertThat(actual.getDefendantId(), is(defendantId));
        assertThat(actual.getOffenceId(), is(offenceId));
        assertThat(actual.getOrderIndex(), is(orderIndex));
    }
}
