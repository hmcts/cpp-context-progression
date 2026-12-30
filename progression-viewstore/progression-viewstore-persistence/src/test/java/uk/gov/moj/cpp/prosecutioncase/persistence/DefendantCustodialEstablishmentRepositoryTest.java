package uk.gov.moj.cpp.prosecutioncase.persistence;

import static java.time.ZoneOffset.UTC;
import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;

import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.DefendantCustodialEstablishmentRepository;

import java.time.ZonedDateTime;
import java.util.UUID;

import javax.inject.Inject;

import org.apache.deltaspike.testcontrol.api.junit.CdiTestRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(CdiTestRunner.class)
public class DefendantCustodialEstablishmentRepositoryTest {

    private static final ZonedDateTime LAST_UPDATED = ZonedDateTime.of(2026, 12, 29, 10, 15, 30, 0, UTC);

    @Inject
    private DefendantCustodialEstablishmentRepository defendantCustodialEstablishmentRepository;

    @Test
    public void shouldFindOnlyTheGivenMasterDefendants() {
        final DefendantCustodialEstablishmentEntity withEstablishment = save(randomUUID(), "HMP Example");
        final DefendantCustodialEstablishmentEntity cleared = save(null, null);
        save(randomUUID(), "HMP Other");

        assertThat(defendantCustodialEstablishmentRepository.findByMasterDefendantIds(asList(withEstablishment.getMasterDefendantId(), cleared.getMasterDefendantId(), randomUUID())),
                containsInAnyOrder(withEstablishment, cleared));
    }

    @Test
    public void shouldKeepOneRowPerMasterDefendant() {
        final DefendantCustodialEstablishmentEntity entity = save(randomUUID(), "HMP Example");

        defendantCustodialEstablishmentRepository.save(new DefendantCustodialEstablishmentEntity(entity.getMasterDefendantId(), null, null, LAST_UPDATED.plusDays(1)));

        final DefendantCustodialEstablishmentEntity actual = defendantCustodialEstablishmentRepository.findBy(entity.getMasterDefendantId());
        assertThat(actual.getCustodialEstablishmentId(), is(nullValue()));
        assertThat(actual.getCustodialEstablishmentName(), is(nullValue()));
        assertThat(actual.getLastUpdated().toInstant(), is(LAST_UPDATED.plusDays(1).toInstant()));
    }

    private DefendantCustodialEstablishmentEntity save(final UUID custodialEstablishmentId, final String custodialEstablishmentName) {
        return defendantCustodialEstablishmentRepository.save(new DefendantCustodialEstablishmentEntity(randomUUID(), custodialEstablishmentId, custodialEstablishmentName, LAST_UPDATED));
    }
}
