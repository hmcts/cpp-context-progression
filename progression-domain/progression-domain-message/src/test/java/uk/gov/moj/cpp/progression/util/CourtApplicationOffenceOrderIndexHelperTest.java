package uk.gov.moj.cpp.progression.util;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.progression.courts.OffenceOrderIndexes.offenceOrderIndexes;
import static uk.gov.moj.cpp.progression.util.CourtApplicationOffenceOrderIndexHelper.hasAnyMatchingCourtOrderOffence;
import static uk.gov.moj.cpp.progression.util.CourtApplicationOffenceOrderIndexHelper.toOrderIndexByOffenceId;
import static uk.gov.moj.cpp.progression.util.CourtApplicationOffenceOrderIndexHelper.updateCourtOrderOffencesOrderIndex;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.progression.courts.OffenceOrderIndexes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

public class CourtApplicationOffenceOrderIndexHelperTest {

    private final UUID firstOffenceId = randomUUID();
    private final UUID secondOffenceId = randomUUID();

    @Test
    public void shouldMapOffenceIdToOrderIndexKeepingTheLastValueOfADuplicateOffence() {
        final Map<UUID, Integer> orderIndexByOffenceId = toOrderIndexByOffenceId(asList(
                offenceOrderIndex(firstOffenceId, 500),
                offenceOrderIndex(secondOffenceId, 501),
                offenceOrderIndex(firstOffenceId, 502)));

        assertThat(orderIndexByOffenceId, aMapWithSize(2));
        assertThat(orderIndexByOffenceId, hasEntry(firstOffenceId, 502));
        assertThat(orderIndexByOffenceId, hasEntry(secondOffenceId, 501));
    }

    @Test
    public void shouldSkipIncompleteOffenceOrderIndexes() {
        final Map<UUID, Integer> orderIndexByOffenceId = toOrderIndexByOffenceId(asList(
                null,
                offenceOrderIndex(null, 500),
                offenceOrderIndex(firstOffenceId, null),
                offenceOrderIndex(secondOffenceId, 501)));

        assertThat(orderIndexByOffenceId, aMapWithSize(1));
        assertThat(orderIndexByOffenceId, hasEntry(secondOffenceId, 501));
    }

    @Test
    public void shouldReturnEmptyMapForNullOffenceOrderIndexes() {
        assertThat(toOrderIndexByOffenceId(null), aMapWithSize(0));
    }

    @Test
    public void shouldUpdateOnlyMatchingCourtOrderOffences() {
        final CourtApplication courtApplication = courtApplication(asList(
                courtOrderOffence(firstOffenceId, 1),
                courtOrderOffence(secondOffenceId, 2)));

        final CourtApplication updated = updateCourtOrderOffencesOrderIndex(courtApplication, orderIndexes(firstOffenceId, 500));

        final List<CourtOrderOffence> courtOrderOffences = updated.getCourtOrder().getCourtOrderOffences();
        assertThat(courtOrderOffences.get(0).getOffence().getOrderIndex(), is(500));
        assertThat(courtOrderOffences.get(1).getOffence().getOrderIndex(), is(2));
        assertThat(courtOrderOffences.get(1), sameInstance(courtApplication.getCourtOrder().getCourtOrderOffences().get(1)));
        assertThat(updated.getId(), is(courtApplication.getId()));
        assertThat(courtApplication.getCourtOrder().getCourtOrderOffences().get(0).getOffence().getOrderIndex(), is(1));
    }

    @Test
    public void shouldReturnSameCourtApplicationWhenNoCourtOrderOffenceMatches() {
        final CourtApplication courtApplication = courtApplication(singletonList(courtOrderOffence(firstOffenceId, 1)));

        assertThat(updateCourtOrderOffencesOrderIndex(courtApplication, orderIndexes(secondOffenceId, 500)), sameInstance(courtApplication));
        assertThat(hasAnyMatchingCourtOrderOffence(courtApplication, orderIndexes(secondOffenceId, 500)), is(false));
    }

    @Test
    public void shouldReturnSameCourtApplicationWhenCourtOrderOrItsOffencesAreMissing() {
        final CourtApplication withoutCourtOrder = CourtApplication.courtApplication().withId(randomUUID()).build();
        final CourtApplication withoutCourtOrderOffences = CourtApplication.courtApplication()
                .withId(randomUUID())
                .withCourtOrder(courtOrder().build())
                .build();
        final CourtApplication withCourtOrderOffenceWithoutOffence = courtApplication(asList(
                null,
                CourtOrderOffence.courtOrderOffence().build()));

        assertThat(updateCourtOrderOffencesOrderIndex(withoutCourtOrder, orderIndexes(firstOffenceId, 500)), sameInstance(withoutCourtOrder));
        assertThat(updateCourtOrderOffencesOrderIndex(withoutCourtOrderOffences, orderIndexes(firstOffenceId, 500)), sameInstance(withoutCourtOrderOffences));
        assertThat(updateCourtOrderOffencesOrderIndex(withCourtOrderOffenceWithoutOffence, orderIndexes(firstOffenceId, 500)), sameInstance(withCourtOrderOffenceWithoutOffence));
    }

    @Test
    public void shouldReturnNullWhenCourtApplicationIsNull() {
        assertThat(updateCourtOrderOffencesOrderIndex(null, orderIndexes(firstOffenceId, 500)), nullValue());
        assertThat(hasAnyMatchingCourtOrderOffence(null, orderIndexes(firstOffenceId, 500)), is(false));
    }

    @Test
    public void shouldKeepNonMatchingNullEntriesWhenUpdatingMatchingCourtOrderOffences() {
        final CourtApplication courtApplication = courtApplication(asList(
                CourtOrderOffence.courtOrderOffence().build(),
                courtOrderOffence(firstOffenceId, 1)));

        final CourtApplication updated = updateCourtOrderOffencesOrderIndex(courtApplication, orderIndexes(firstOffenceId, 500));

        assertThat(updated.getCourtOrder().getCourtOrderOffences().get(0).getOffence(), nullValue());
        assertThat(updated.getCourtOrder().getCourtOrderOffences().get(1).getOffence().getOrderIndex(), is(500));
    }

    private static Map<UUID, Integer> orderIndexes(final UUID offenceId, final int orderIndex) {
        final Map<UUID, Integer> orderIndexByOffenceId = new HashMap<>();
        orderIndexByOffenceId.put(offenceId, orderIndex);
        return orderIndexByOffenceId;
    }

    private static OffenceOrderIndexes offenceOrderIndex(final UUID offenceId, final Integer orderIndex) {
        return offenceOrderIndexes()
                .withOffenceId(offenceId)
                .withOrderIndex(orderIndex)
                .build();
    }

    private static CourtApplication courtApplication(final List<CourtOrderOffence> courtOrderOffences) {
        return CourtApplication.courtApplication()
                .withId(randomUUID())
                .withCourtOrder(courtOrder()
                        .withId(randomUUID())
                        .withCourtOrderOffences(courtOrderOffences)
                        .build())
                .build();
    }

    private static CourtOrderOffence courtOrderOffence(final UUID offenceId, final int orderIndex) {
        return CourtOrderOffence.courtOrderOffence()
                .withProsecutionCaseId(randomUUID())
                .withOffence(offence()
                        .withId(offenceId)
                        .withOrderIndex(orderIndex)
                        .build())
                .build();
    }
}
