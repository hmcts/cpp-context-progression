package uk.gov.moj.cpp.progression.aggregate;

import static java.lang.reflect.Modifier.isStatic;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.justice.core.courts.BoxHearingRequest.boxHearingRequest;
import static uk.gov.justice.core.courts.CourtApplicationType.courtApplicationType;
import static uk.gov.justice.core.courts.CourtHearingRequest.courtHearingRequest;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.InitiateCourtApplicationProceedings.initiateCourtApplicationProceedings;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.justice.progression.courts.OffenceOrderIndexes.offenceOrderIndexes;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationProceedingsInitiateIgnored;
import uk.gov.justice.core.courts.CourtApplicationProceedingsInitiated;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.InitiateCourtApplicationProceedings;
import uk.gov.justice.core.courts.LinkType;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.progression.courts.CourtApplicationOffencesOrderIndexReceived;
import uk.gov.justice.progression.courts.CourtApplicationProceedingsInitiationHeld;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A breach application created from Manage Hearing is held until every prosecution case has
 * returned the order indexes of its cloned court order offences; any other application is
 * initiated straight away.
 */
public class ApplicationAggregateHeldProceedingsTest {

    private final UUID applicationId = randomUUID();
    private final UUID hearingId = randomUUID();
    private final UUID firstCaseId = randomUUID();
    private final UUID secondCaseId = randomUUID();
    private final UUID firstCaseOffenceId = randomUUID();
    private final UUID secondCaseOffenceId = randomUUID();

    private ApplicationAggregate aggregate;

    @BeforeEach
    public void setUp() {
        aggregate = new ApplicationAggregate();
    }

    @Test
    public void shouldInitiateStraightAwayWhenNoOrderIndexAssignmentIsExpected() {
        final List<Object> events = initiate(null);

        assertThat(events, hasSize(1));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) events.get(0);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(1));
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(1));
        assertThat(aggregate.getCourtApplication(), notNullValue());
    }

    @Test
    public void shouldInitiateStraightAwayWhenZeroOrderIndexAssignmentsAreExpected() {
        final List<Object> events = initiate(0);

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(CourtApplicationProceedingsInitiated.class));
    }

    @Test
    public void shouldHoldProceedingsUntilOrderIndexesAreReceived() {
        final List<Object> events = initiate(2);

        assertThat(events, hasSize(1));
        final CourtApplicationProceedingsInitiationHeld held = (CourtApplicationProceedingsInitiationHeld) events.get(0);
        assertThat(held.getApplicationId(), is(applicationId));
        assertThat(held.getExpectedOrderIndexAssignments(), is(2));
        assertThat(held.getCourtApplication().getApplicationReference(), is("URN1,URN2"));
        assertThat(held.getCourtHearing().getId(), is(hearingId));
        assertThat(aggregate.getCourtApplication(), nullValue());
    }

    @Test
    public void shouldReleaseHeldProceedingsWithFinalOrderIndexesWhenLastCaseAnswers() {
        initiate(2);

        final List<Object> firstAnswer = receive(firstCaseId, firstCaseOffenceId, 500);
        assertThat(firstAnswer, hasSize(1));
        assertThat(firstAnswer.get(0), instanceOf(CourtApplicationOffencesOrderIndexReceived.class));
        assertThat(aggregate.getCourtApplication(), nullValue());

        final List<Object> lastAnswer = receive(secondCaseId, secondCaseOffenceId, 601);

        assertThat(lastAnswer, hasSize(2));
        final CourtApplicationOffencesOrderIndexReceived received = (CourtApplicationOffencesOrderIndexReceived) lastAnswer.get(0);
        assertThat(received.getApplicationId(), is(applicationId));
        assertThat(received.getHearingId(), is(hearingId));
        assertThat(received.getCaseId(), is(secondCaseId));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) lastAnswer.get(1);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(500));
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(601));
        assertThat(initiated.getCourtApplication().getApplicationReference(), is("URN1,URN2"));
        assertThat(initiated.getCourtHearing().getId(), is(hearingId));
        assertThat(orderIndexes(aggregate.getCourtApplication()).get(secondCaseOffenceId), is(601));
        assertHeldStateCleared();
    }

    @Test
    public void shouldReleaseHeldProceedingsKeepingOrderIndexesOfOffencesNoCaseFound() {
        initiate(2);
        receive(firstCaseId, firstCaseOffenceId, 500);

        final List<Object> lastAnswer = aggregate.updateCourtApplicationOffencesOrderIndex(applicationId, hearingId, secondCaseId, emptyList())
                .collect(toList());

        assertThat(lastAnswer, hasSize(2));
        assertThat(((CourtApplicationOffencesOrderIndexReceived) lastAnswer.get(0)).getOffenceOrderIndexes(), is(empty()));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) lastAnswer.get(1);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(500));
        // the second case did not find its offence: it keeps the order index the application was created with
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(1));
        assertHeldStateCleared();
    }

    @Test
    public void shouldReleaseHeldProceedingsUnchangedWhenNoCaseFoundItsOffences() {
        initiate(1);

        final List<Object> answer = aggregate.updateCourtApplicationOffencesOrderIndex(applicationId, hearingId, firstCaseId, emptyList())
                .collect(toList());

        assertThat(answer, hasSize(2));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) answer.get(1);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(1));
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(1));
        assertThat(aggregate.getCourtApplication(), notNullValue());
    }

    @Test
    public void shouldInitiateWithFinalOrderIndexesWhenAllCasesAnsweredBeforeInitiation() {
        receive(firstCaseId, firstCaseOffenceId, 500);
        receive(secondCaseId, secondCaseOffenceId, 601);

        final List<Object> events = initiate(2);

        assertThat(events, hasSize(1));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) events.get(0);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(500));
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(601));
        assertHeldStateCleared();
    }

    @Test
    public void shouldHoldWhenOnlySomeCasesAnsweredBeforeInitiationAndReleaseOnTheRest() {
        receive(firstCaseId, firstCaseOffenceId, 500);

        assertThat(initiate(2).get(0), instanceOf(CourtApplicationProceedingsInitiationHeld.class));

        final List<Object> lastAnswer = receive(secondCaseId, secondCaseOffenceId, 601);
        assertThat(lastAnswer, hasSize(2));
        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) lastAnswer.get(1);
        assertThat(orderIndexes(initiated.getCourtApplication()).get(firstCaseOffenceId), is(500));
        assertThat(orderIndexes(initiated.getCourtApplication()).get(secondCaseOffenceId), is(601));
    }

    @Test
    public void shouldIgnoreRepeatedAnswerFromTheSameCase() {
        initiate(2);
        receive(firstCaseId, firstCaseOffenceId, 500);

        assertThat(receive(firstCaseId, firstCaseOffenceId, 501), empty());
        assertThat(aggregate.getCourtApplication(), nullValue());
    }

    @Test
    public void shouldIgnoreAnswerAfterProceedingsAreInitiated() {
        initiate(1);
        receive(firstCaseId, firstCaseOffenceId, 500);

        assertThat(receive(secondCaseId, secondCaseOffenceId, 601), empty());
    }

    @Test
    public void shouldIgnoreSecondInitiationWhileProceedingsAreHeld() {
        initiate(2);

        final List<Object> events = initiate(2);

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(CourtApplicationProceedingsInitiateIgnored.class));
    }

    @Test
    public void heldEventShouldCarryExactlyTheFieldsOfProceedingsInitiated() {
        // the held event adds only what the hold needs; every other field must exist on both events,
        // so a schema change to just one of them fails here
        final Set<String> heldOnlyFieldNames = Set.of("applicationId", "expectedOrderIndexAssignments");
        final Set<String> heldFieldNames = instanceFieldNames(CourtApplicationProceedingsInitiationHeld.class);

        assertThat(heldFieldNames.containsAll(heldOnlyFieldNames), is(true));
        heldFieldNames.removeAll(heldOnlyFieldNames);
        assertThat(heldFieldNames, is(instanceFieldNames(CourtApplicationProceedingsInitiated.class)));
    }

    @Test
    public void shouldReleaseHeldProceedingsEqualToTheProceedingsTheyWereHeldFor() {
        final InitiateCourtApplicationProceedings initiate = fullyPopulatedInitiate();
        final CourtApplicationProceedingsInitiated notHeld = (CourtApplicationProceedingsInitiated) new ApplicationAggregate()
                .initiateCourtApplicationProceedings(initiate, true, true, null).collect(toList()).get(0);
        assertEveryFieldIsSet(notHeld);

        final InitiateCourtApplicationProceedings initiateToHold = initiateCourtApplicationProceedings()
                .withValuesFrom(initiate)
                .withExpectedOrderIndexAssignments(1)
                .build();
        final CourtApplicationProceedingsInitiationHeld held = (CourtApplicationProceedingsInitiationHeld) aggregate
                .initiateCourtApplicationProceedings(initiateToHold, true, true, null).collect(toList()).get(0);
        assertEveryFieldIsSet(held);

        // no offence matches, so the order indexes stay as they were and only the hold round trip is left
        final List<Object> answer = aggregate.updateCourtApplicationOffencesOrderIndex(applicationId, hearingId, firstCaseId, emptyList())
                .collect(toList());

        assertThat(answer, hasSize(2));
        assertThat(answer.get(1), is(notHeld));
    }

    @Test
    public void shouldKeepPreparedProceedingsContentThroughHoldAndRelease() {
        final InitiateCourtApplicationProceedings initiate = initiateCourtApplicationProceedings()
                .withCourtApplication(courtApplication())
                .withCourtHearing(courtHearingRequest().withId(hearingId).build())
                .withSummonsApprovalRequired(false)
                .withIsAmended(true)
                .withOldApplicationId(applicationId)
                .withIsWelshTranslationRequired(true)
                .withIssueDate(LocalDate.of(2026, 12, 11))
                .withExpectedOrderIndexAssignments(1)
                .build();
        aggregate.initiateCourtApplicationProceedings(initiate, true, true, null).collect(toList());

        final CourtApplicationProceedingsInitiated initiated = (CourtApplicationProceedingsInitiated) receive(firstCaseId, firstCaseOffenceId, 500).get(1);

        assertThat(initiated.getApplicationReferredToNewHearing(), is(true));
        assertThat(initiated.getIsSJP(), is(true));
        assertThat(initiated.getSummonsApprovalRequired(), is(false));
        assertThat(initiated.getIsAmended(), is(true));
        assertThat(initiated.getOldApplicationId(), is(applicationId));
        assertThat(initiated.getIsWelshTranslationRequired(), is(true));
        assertThat(initiated.getIssueDate(), is(LocalDate.of(2026, 12, 11)));
        assertThat(initiated.getCourtHearing().getId(), is(hearingId));
    }

    private InitiateCourtApplicationProceedings fullyPopulatedInitiate() {
        return initiateCourtApplicationProceedings()
                .withCourtApplication(courtApplication())
                .withCourtHearing(courtHearingRequest().withId(hearingId).build())
                .withBoxHearing(boxHearingRequest().withId(randomUUID()).build())
                .withSummonsApprovalRequired(false)
                .withIsAmended(true)
                .withOldApplicationId(randomUUID())
                .withIsWelshTranslationRequired(true)
                .withIssueDate(LocalDate.of(2026, 12, 11))
                .build();
    }

    private List<Object> initiate(final Integer expectedOrderIndexAssignments) {
        final InitiateCourtApplicationProceedings initiate = initiateCourtApplicationProceedings()
                .withCourtApplication(courtApplication())
                .withCourtHearing(courtHearingRequest().withId(hearingId).build())
                .withExpectedOrderIndexAssignments(expectedOrderIndexAssignments)
                .build();
        return aggregate.initiateCourtApplicationProceedings(initiate, false, false, null).collect(toList());
    }

    private List<Object> receive(final UUID caseId, final UUID offenceId, final int orderIndex) {
        return aggregate.updateCourtApplicationOffencesOrderIndex(applicationId, hearingId, caseId,
                singletonList(offenceOrderIndexes().withOffenceId(offenceId).withOrderIndex(orderIndex).build()))
                .collect(toList());
    }

    private CourtApplication courtApplication() {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withType(courtApplicationType().withId(randomUUID()).withLinkType(LinkType.LINKED).build())
                .withCourtOrder(courtOrder()
                        .withId(randomUUID())
                        .withCourtOrderOffences(asList(
                                courtOrderOffence(firstCaseId, firstCaseOffenceId, "URN1"),
                                courtOrderOffence(secondCaseId, secondCaseOffenceId, "URN2")))
                        .build())
                .build();
    }

    private static CourtOrderOffence courtOrderOffence(final UUID caseId, final UUID offenceId, final String caseUrn) {
        return CourtOrderOffence.courtOrderOffence()
                .withProsecutionCaseId(caseId)
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN(caseUrn).build())
                .withOffence(offence().withId(offenceId).withOrderIndex(1).build())
                .build();
    }

    private void assertHeldStateCleared() {
        assertThat(fieldValue("heldCourtApplicationProceedingsInitiated"), nullValue());
        assertThat(fieldValue("expectedOrderIndexAssignments"), is(0));
        assertThat(((Map<?, ?>) fieldValue("receivedOrderIndexesByCaseId")).isEmpty(), is(true));
    }

    private Object fieldValue(final String name) {
        try {
            final Field field = ApplicationAggregate.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(aggregate);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Set<String> instanceFieldNames(final Class<?> type) {
        return instanceFields(type).stream()
                .map(Field::getName)
                .collect(toSet());
    }

    private static List<Field> instanceFields(final Class<?> type) {
        return Arrays.stream(type.getDeclaredFields())
                .filter(field -> !isStatic(field.getModifiers()) && !field.isSynthetic())
                .collect(toList());
    }

    private static void assertEveryFieldIsSet(final Object event) {
        for (final Field field : instanceFields(event.getClass())) {
            try {
                field.setAccessible(true);
                assertThat(event.getClass().getSimpleName() + "." + field.getName() + " must be populated", field.get(event), notNullValue());
            } catch (final IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static Map<UUID, Integer> orderIndexes(final CourtApplication courtApplication) {
        return courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                .map(CourtOrderOffence::getOffence)
                .collect(toMap(Offence::getId, Offence::getOrderIndex));
    }
}
