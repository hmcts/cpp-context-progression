package uk.gov.moj.cpp.prosecutioncase.persistence;

import static java.time.ZoneOffset.UTC;
import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;

import uk.gov.moj.cpp.prosecutioncase.persistence.entity.MasterDefendantPrisonEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.MasterDefendantPrisonRepository;

import java.time.ZonedDateTime;
import java.util.UUID;

import javax.inject.Inject;

import org.apache.deltaspike.testcontrol.api.junit.CdiTestRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(CdiTestRunner.class)
public class MasterDefendantPrisonRepositoryTest {

    private static final ZonedDateTime LAST_UPDATED = ZonedDateTime.of(2026, 12, 29, 10, 15, 30, 0, UTC);

    @Inject
    private MasterDefendantPrisonRepository masterDefendantPrisonRepository;

    @Test
    public void shouldFindOnlyTheGivenMasterDefendants() {
        final MasterDefendantPrisonEntity withPrison = save(randomUUID(), "HMP Example");
        final MasterDefendantPrisonEntity cleared = save(null, null);
        save(randomUUID(), "HMP Other");

        assertThat(masterDefendantPrisonRepository.findByMasterDefendantIds(asList(withPrison.getMasterDefendantId(), cleared.getMasterDefendantId(), randomUUID())),
                containsInAnyOrder(withPrison, cleared));
    }

    @Test
    public void shouldKeepOneRowPerMasterDefendant() {
        final MasterDefendantPrisonEntity entity = save(randomUUID(), "HMP Example");

        masterDefendantPrisonRepository.save(new MasterDefendantPrisonEntity(entity.getMasterDefendantId(), null, null, LAST_UPDATED.plusDays(1)));

        final MasterDefendantPrisonEntity actual = masterDefendantPrisonRepository.findBy(entity.getMasterDefendantId());
        assertThat(actual.getPrisonId(), is(nullValue()));
        assertThat(actual.getPrisonName(), is(nullValue()));
        assertThat(actual.getLastUpdated().toInstant(), is(LAST_UPDATED.plusDays(1).toInstant()));
    }

    private MasterDefendantPrisonEntity save(final UUID prisonId, final String prisonName) {
        return masterDefendantPrisonRepository.save(new MasterDefendantPrisonEntity(randomUUID(), prisonId, prisonName, LAST_UPDATED));
    }
}
