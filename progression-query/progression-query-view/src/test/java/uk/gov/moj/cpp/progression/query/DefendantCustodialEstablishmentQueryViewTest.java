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
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.DefendantCustodialEstablishmentRepository;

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
class DefendantCustodialEstablishmentQueryViewTest {

    private static final UUID HEARING_ID = randomUUID();
    private static final ZonedDateTime LAST_UPDATED = ZonedDateTime.of(2026, 12, 29, 10, 15, 30, 0, UTC);

    @Mock
    private DefendantCustodialEstablishmentRepository defendantCustodialEstablishmentRepository;

    @InjectMocks
    private DefendantCustodialEstablishmentQueryView defendantCustodialEstablishmentQueryView;

    private final JsonEnvelope query = envelopeFrom(
            metadataBuilder().withId(randomUUID()).withName("progression.query.hearing-defendant-custodial-establishments"),
            createObjectBuilder().add("hearingId", HEARING_ID.toString()));

    @Test
    void shouldReturnAnEntryForEveryMasterDefendant() {
        final UUID withEstablishment = randomUUID();
        final UUID cleared = randomUUID();
        final UUID withoutRow = randomUUID();
        final UUID custodialEstablishmentId = randomUUID();
        final Set<UUID> masterDefendantIds = new LinkedHashSet<>(of(withEstablishment, cleared, withoutRow));
        when(defendantCustodialEstablishmentRepository.findByMasterDefendantIds(masterDefendantIds)).thenReturn(of(
                new DefendantCustodialEstablishmentEntity(cleared, null, null, LAST_UPDATED),
                new DefendantCustodialEstablishmentEntity(withEstablishment, custodialEstablishmentId, "HMP Example", LAST_UPDATED)));

        final JsonEnvelope result = defendantCustodialEstablishmentQueryView.getHearingDefendantCustodialEstablishments(query, masterDefendantIds);

        assertThat(result.payloadAsJsonObject().toString(), isJson(allOf(
                withJsonPath("$.hearingId", is(HEARING_ID.toString())),
                withJsonPath("$.defendantCustodialEstablishments", hasSize(3)),
                withJsonPath("$.defendantCustodialEstablishments[0].masterDefendantId", is(withEstablishment.toString())),
                withJsonPath("$.defendantCustodialEstablishments[0].custodialEstablishment.id", is(custodialEstablishmentId.toString())),
                withJsonPath("$.defendantCustodialEstablishments[0].custodialEstablishment.name", is("HMP Example")),
                withJsonPath("$.defendantCustodialEstablishments[0].lastUpdated", is("2026-12-29T10:15:30.000Z")),
                withJsonPath("$.defendantCustodialEstablishments[1].masterDefendantId", is(cleared.toString())),
                withoutJsonPath("$.defendantCustodialEstablishments[1].custodialEstablishment"),
                withJsonPath("$.defendantCustodialEstablishments[1].lastUpdated", is("2026-12-29T10:15:30.000Z")),
                withJsonPath("$.defendantCustodialEstablishments[2].masterDefendantId", is(withoutRow.toString())),
                withoutJsonPath("$.defendantCustodialEstablishments[2].custodialEstablishment"),
                withoutJsonPath("$.defendantCustodialEstablishments[2].lastUpdated"))));
    }

    @Test
    void shouldReturnAnEmptyListWhenThereAreNoDefendants() {
        final JsonEnvelope result = defendantCustodialEstablishmentQueryView.getHearingDefendantCustodialEstablishments(query, emptySet());

        assertThat(result.payloadAsJsonObject().toString(), isJson(allOf(
                withJsonPath("$.hearingId", is(HEARING_ID.toString())),
                withJsonPath("$.defendantCustodialEstablishments", hasSize(0)))));
        verifyNoInteractions(defendantCustodialEstablishmentRepository);
    }
}
