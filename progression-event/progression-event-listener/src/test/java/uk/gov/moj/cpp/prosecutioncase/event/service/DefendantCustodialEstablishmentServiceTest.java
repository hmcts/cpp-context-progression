package uk.gov.moj.cpp.prosecutioncase.event.service;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.moj.cpp.progression.events.CustodialEstablishment.custodialEstablishment;

import uk.gov.moj.cpp.progression.events.CustodialEstablishment;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.DefendantCustodialEstablishmentRepository;

import java.time.ZonedDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DefendantCustodialEstablishmentServiceTest {

    private static final UUID MASTER_DEFENDANT_ID = randomUUID();
    private static final UUID OTHER_MASTER_DEFENDANT_ID = randomUUID();
    private static final UUID OLD_ESTABLISHMENT_ID = randomUUID();
    private static final UUID NEW_ESTABLISHMENT_ID = randomUUID();
    private static final ZonedDateTime EARLIER = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, UTC);
    private static final ZonedDateTime LATER = EARLIER.plusDays(1);

    @Mock
    private DefendantCustodialEstablishmentRepository defendantCustodialEstablishmentRepository;

    @InjectMocks
    private DefendantCustodialEstablishmentService defendantCustodialEstablishmentService;

    @Captor
    private ArgumentCaptor<DefendantCustodialEstablishmentEntity> entityCaptor;

    @Test
    void shouldInsertTheCustodialEstablishmentWhenThereIsNoRow() {
        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("Prison"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);
    }

    @Test
    void shouldReplaceTheCustodialEstablishmentWhenTheEventIsNewer() {
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("PRISON"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);
    }

    @Test
    void shouldReplaceTheCustodialEstablishmentWhenTheEventHasTheSameTime() {
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", LATER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("Prison"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);
    }

    @Test
    void shouldIgnoreAnOlderCustodialEstablishment() {
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", LATER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("Prison"), EARLIER);

        verify(defendantCustodialEstablishmentRepository, never()).save(any());
    }

    @Test
    void shouldNotBringBackAnOlderCustodialEstablishmentAfterItWasCleared() {
        givenRow(MASTER_DEFENDANT_ID, null, null, LATER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("Prison"), EARLIER);

        verify(defendantCustodialEstablishmentRepository, never()).save(any());
    }

    @Test
    void shouldClearTheCustodialEstablishmentWhenThereIsNoEstablishment() {
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, null, LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldClearTheCustodialEstablishmentWhenTheEstablishmentIsAHospital() {
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);

        defendantCustodialEstablishmentService.setCustodialEstablishment(MASTER_DEFENDANT_ID, establishment("Example Hospital"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldKeepAClearedRowWhenThereWasNoRow() {
        defendantCustodialEstablishmentService.clearCustodialEstablishment(MASTER_DEFENDANT_ID, LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldCarryTheCustodialEstablishmentOverToAMasterDefendantWithoutARow() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);

        defendantCustodialEstablishmentService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verifySaved(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);
        verify(defendantCustodialEstablishmentRepository, never()).remove(any());
    }

    @Test
    void shouldCarryTheCustodialEstablishmentOverWhenItIsNewer() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);
        givenRow(MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);

        defendantCustodialEstablishmentService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verifySaved(MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);
    }

    @Test
    void shouldNotCarryTheCustodialEstablishmentOverWhenItIsOlder() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, OLD_ESTABLISHMENT_ID, "HMP Old", EARLIER);
        givenRow(MASTER_DEFENDANT_ID, NEW_ESTABLISHMENT_ID, "HMP New", LATER);

        defendantCustodialEstablishmentService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verify(defendantCustodialEstablishmentRepository, never()).save(any());
    }

    @Test
    void shouldCarryNothingOverWhenThereIsNoOldRow() {
        defendantCustodialEstablishmentService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verify(defendantCustodialEstablishmentRepository, never()).save(any());
    }

    @Test
    void shouldCarryNothingOverWhenTheMasterDefendantDoesNotChange() {
        defendantCustodialEstablishmentService.carryOver(MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);
        defendantCustodialEstablishmentService.carryOver(null, MASTER_DEFENDANT_ID);
        defendantCustodialEstablishmentService.carryOver(MASTER_DEFENDANT_ID, null);

        verifyNoInteractions(defendantCustodialEstablishmentRepository);
    }

    private void givenRow(final UUID masterDefendantId, final UUID custodialEstablishmentId, final String custodialEstablishmentName, final ZonedDateTime lastUpdated) {
        when(defendantCustodialEstablishmentRepository.findBy(masterDefendantId))
                .thenReturn(new DefendantCustodialEstablishmentEntity(masterDefendantId, custodialEstablishmentId, custodialEstablishmentName, lastUpdated));
    }

    private void verifySaved(final UUID masterDefendantId, final UUID custodialEstablishmentId, final String custodialEstablishmentName, final ZonedDateTime lastUpdated) {
        verify(defendantCustodialEstablishmentRepository).save(entityCaptor.capture());
        final DefendantCustodialEstablishmentEntity saved = entityCaptor.getValue();
        assertThat(saved.getMasterDefendantId(), is(masterDefendantId));
        assertThat(saved.getCustodialEstablishmentId(), is(custodialEstablishmentId));
        assertThat(saved.getCustodialEstablishmentName(), is(custodialEstablishmentName));
        assertThat(saved.getLastUpdated(), is(lastUpdated));
    }

    private static CustodialEstablishment establishment(final String custody) {
        return custodialEstablishment().withId(NEW_ESTABLISHMENT_ID).withName("HMP New").withCustody(custody).build();
    }
}
