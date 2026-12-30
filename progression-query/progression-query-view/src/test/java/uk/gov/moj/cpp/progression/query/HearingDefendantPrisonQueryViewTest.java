package uk.gov.moj.cpp.progression.query;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.time.ZoneOffset.UTC;
import static java.util.Collections.emptySet;
import static java.util.List.of;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.MasterDefendantPrisonEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.MasterDefendantPrisonRepository;

import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HearingDefendantPrisonQueryViewTest {

    private static final UUID HEARING_ID = randomUUID();
    private static final ZonedDateTime LAST_UPDATED = ZonedDateTime.of(2026, 12, 29, 10, 15, 30, 0, UTC);

    @Mock
    private MasterDefendantPrisonRepository masterDefendantPrisonRepository;

    @InjectMocks
    private HearingDefendantPrisonQueryView hearingDefendantPrisonQueryView;

    private final JsonEnvelope query = envelopeFrom(
            metadataBuilder().withId(randomUUID()).withName("progression.query.hearing-defendant-prisons"),
            createObjectBuilder().add("hearingId", HEARING_ID.toString()));

    @Test
    void shouldReturnAnEntryForEveryMasterDefendant() {
        final UUID withPrison = randomUUID();
        final UUID cleared = randomUUID();
        final UUID withoutRow = randomUUID();
        final UUID prisonId = randomUUID();
        final Set<UUID> masterDefendantIds = new LinkedHashSet<>(of(withPrison, cleared, withoutRow));
        when(masterDefendantPrisonRepository.findByMasterDefendantIds(masterDefendantIds)).thenReturn(of(
                new MasterDefendantPrisonEntity(cleared, null, null, LAST_UPDATED),
                new MasterDefendantPrisonEntity(withPrison, prisonId, "HMP Example", LAST_UPDATED)));

        final JsonEnvelope result = hearingDefendantPrisonQueryView.getHearingDefendantPrisons(query, masterDefendantIds);

        assertThat(result.payloadAsJsonObject().toString(), isJson(allOf(
                withJsonPath("$.hearingId", is(HEARING_ID.toString())),
                withJsonPath("$.defendantPrisons", hasSize(3)),
                withJsonPath("$.defendantPrisons[0].masterDefendantId", is(withPrison.toString())),
                withJsonPath("$.defendantPrisons[0].prison.id", is(prisonId.toString())),
                withJsonPath("$.defendantPrisons[0].prison.name", is("HMP Example")),
                withJsonPath("$.defendantPrisons[0].lastUpdated", is("2026-12-29T10:15:30.000Z")),
                withJsonPath("$.defendantPrisons[1].masterDefendantId", is(cleared.toString())),
                withoutJsonPath("$.defendantPrisons[1].prison"),
                withJsonPath("$.defendantPrisons[1].lastUpdated", is("2026-12-29T10:15:30.000Z")),
                withJsonPath("$.defendantPrisons[2].masterDefendantId", is(withoutRow.toString())),
                withoutJsonPath("$.defendantPrisons[2].prison"),
                withoutJsonPath("$.defendantPrisons[2].lastUpdated"))));
    }

    @Test
    void shouldReturnAnEmptyListWhenThereAreNoDefendants() {
        final JsonEnvelope result = hearingDefendantPrisonQueryView.getHearingDefendantPrisons(query, emptySet());

        assertThat(result.payloadAsJsonObject().toString(), isJson(allOf(
                withJsonPath("$.hearingId", is(HEARING_ID.toString())),
                withJsonPath("$.defendantPrisons", hasSize(0)))));
        verifyNoInteractions(masterDefendantPrisonRepository);
    }
}
