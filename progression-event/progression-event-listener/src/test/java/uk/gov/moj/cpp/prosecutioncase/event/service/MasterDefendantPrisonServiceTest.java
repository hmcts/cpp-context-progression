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
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.MasterDefendantPrisonEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.MasterDefendantPrisonRepository;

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
class MasterDefendantPrisonServiceTest {

    private static final UUID MASTER_DEFENDANT_ID = randomUUID();
    private static final UUID OTHER_MASTER_DEFENDANT_ID = randomUUID();
    private static final UUID OLD_PRISON_ID = randomUUID();
    private static final UUID NEW_PRISON_ID = randomUUID();
    private static final ZonedDateTime EARLIER = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, UTC);
    private static final ZonedDateTime LATER = EARLIER.plusDays(1);

    @Mock
    private MasterDefendantPrisonRepository masterDefendantPrisonRepository;

    @InjectMocks
    private MasterDefendantPrisonService masterDefendantPrisonService;

    @Captor
    private ArgumentCaptor<MasterDefendantPrisonEntity> entityCaptor;

    @Test
    void shouldInsertThePrisonWhenThereIsNoRow() {
        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("Prison"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);
    }

    @Test
    void shouldReplaceThePrisonWhenTheEventIsNewer() {
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("PRISON"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);
    }

    @Test
    void shouldReplaceThePrisonWhenTheEventHasTheSameTime() {
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", LATER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("Prison"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);
    }

    @Test
    void shouldIgnoreAnOlderPrison() {
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", LATER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("Prison"), EARLIER);

        verify(masterDefendantPrisonRepository, never()).save(any());
    }

    @Test
    void shouldNotBringBackAnOlderPrisonAfterItWasCleared() {
        givenRow(MASTER_DEFENDANT_ID, null, null, LATER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("Prison"), EARLIER);

        verify(masterDefendantPrisonRepository, never()).save(any());
    }

    @Test
    void shouldClearThePrisonWhenThereIsNoEstablishment() {
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, null, LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldClearThePrisonWhenTheEstablishmentIsAHospital() {
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);

        masterDefendantPrisonService.setPrison(MASTER_DEFENDANT_ID, establishment("Example Hospital"), LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldKeepAClearedRowWhenThereWasNoRow() {
        masterDefendantPrisonService.clearPrison(MASTER_DEFENDANT_ID, LATER);

        verifySaved(MASTER_DEFENDANT_ID, null, null, LATER);
    }

    @Test
    void shouldCarryThePrisonOverToAMasterDefendantWithoutARow() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);

        masterDefendantPrisonService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verifySaved(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);
        verify(masterDefendantPrisonRepository, never()).remove(any());
    }

    @Test
    void shouldCarryThePrisonOverWhenItIsNewer() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);
        givenRow(MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);

        masterDefendantPrisonService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verifySaved(MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);
    }

    @Test
    void shouldNotCarryThePrisonOverWhenItIsOlder() {
        givenRow(OTHER_MASTER_DEFENDANT_ID, OLD_PRISON_ID, "HMP Old", EARLIER);
        givenRow(MASTER_DEFENDANT_ID, NEW_PRISON_ID, "HMP New", LATER);

        masterDefendantPrisonService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verify(masterDefendantPrisonRepository, never()).save(any());
    }

    @Test
    void shouldCarryNothingOverWhenThereIsNoOldRow() {
        masterDefendantPrisonService.carryOver(OTHER_MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);

        verify(masterDefendantPrisonRepository, never()).save(any());
    }

    @Test
    void shouldCarryNothingOverWhenTheMasterDefendantDoesNotChange() {
        masterDefendantPrisonService.carryOver(MASTER_DEFENDANT_ID, MASTER_DEFENDANT_ID);
        masterDefendantPrisonService.carryOver(null, MASTER_DEFENDANT_ID);
        masterDefendantPrisonService.carryOver(MASTER_DEFENDANT_ID, null);

        verifyNoInteractions(masterDefendantPrisonRepository);
    }

    private void givenRow(final UUID masterDefendantId, final UUID prisonId, final String prisonName, final ZonedDateTime lastUpdated) {
        when(masterDefendantPrisonRepository.findBy(masterDefendantId))
                .thenReturn(new MasterDefendantPrisonEntity(masterDefendantId, prisonId, prisonName, lastUpdated));
    }

    private void verifySaved(final UUID masterDefendantId, final UUID prisonId, final String prisonName, final ZonedDateTime lastUpdated) {
        verify(masterDefendantPrisonRepository).save(entityCaptor.capture());
        final MasterDefendantPrisonEntity saved = entityCaptor.getValue();
        assertThat(saved.getMasterDefendantId(), is(masterDefendantId));
        assertThat(saved.getPrisonId(), is(prisonId));
        assertThat(saved.getPrisonName(), is(prisonName));
        assertThat(saved.getLastUpdated(), is(lastUpdated));
    }

    private static CustodialEstablishment establishment(final String custody) {
        return custodialEstablishment().withId(NEW_PRISON_ID).withName("HMP New").withCustody(custody).build();
    }
}
