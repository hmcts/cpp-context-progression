package uk.gov.moj.cpp.progression.query.api;

import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.query.DefendantCustodialEstablishmentQueryView;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DefendantCustodialEstablishmentQueryApiTest {

    @Mock
    private Requester requester;

    @Mock
    private HearingMasterDefendantsLoader hearingMasterDefendantsLoader;

    @Mock
    private DefendantCustodialEstablishmentQueryView defendantCustodialEstablishmentQueryView;

    @Mock
    private JsonEnvelope query;

    @Mock
    private JsonEnvelope expected;

    @InjectMocks
    private DefendantCustodialEstablishmentQueryApi defendantCustodialEstablishmentQueryApi;

    @Test
    void shouldReturnTheCustodialEstablishmentsOfTheDefendantsOnTheHearing() {
        final Set<UUID> masterDefendantIds = Set.of(randomUUID());
        when(hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query)).thenReturn(masterDefendantIds);
        when(defendantCustodialEstablishmentQueryView.getHearingDefendantCustodialEstablishments(query, masterDefendantIds)).thenReturn(expected);

        assertThat(defendantCustodialEstablishmentQueryApi.getHearingDefendantCustodialEstablishments(query), is(expected));
    }
}
