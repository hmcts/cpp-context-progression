package uk.gov.moj.cpp.prosecutioncase.event.service;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

import uk.gov.moj.cpp.progression.events.CustodialEstablishment;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.MasterDefendantPrisonEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.MasterDefendantPrisonRepository;

import java.time.ZonedDateTime;
import java.util.UUID;

import javax.inject.Inject;

/**
 * Keeps one current prison per master defendant. The newest event wins, because events from
 * different cases of the same person can arrive out of order.
 */
public class MasterDefendantPrisonService {

    private static final String PRISON = "Prison";

    @Inject
    private MasterDefendantPrisonRepository masterDefendantPrisonRepository;

    /**
     * Records the establishment as the person's prison. No establishment, or one that is not a
     * prison (a hospital, for example), clears the prison.
     */
    public void setPrison(final UUID masterDefendantId, final CustodialEstablishment custodialEstablishment, final ZonedDateTime updatedAt) {
        if (isPrison(custodialEstablishment)) {
            saveIfNotOlder(masterDefendantId, custodialEstablishment.getId(), custodialEstablishment.getName(), updatedAt);
        } else {
            clearPrison(masterDefendantId, updatedAt);
        }
    }

    /**
     * Keeps the row without a prison, so that an older event cannot bring the prison back.
     */
    public void clearPrison(final UUID masterDefendantId, final ZonedDateTime updatedAt) {
        saveIfNotOlder(masterDefendantId, null, null, updatedAt);
    }

    /**
     * Copies the prison to the new master defendant when defendants are matched or unmatched. The
     * old row stays, because other defendants may still have the old master defendant id.
     */
    public void carryOver(final UUID oldMasterDefendantId, final UUID newMasterDefendantId) {
        if (isNull(oldMasterDefendantId) || isNull(newMasterDefendantId) || oldMasterDefendantId.equals(newMasterDefendantId)) {
            return;
        }
        final MasterDefendantPrisonEntity old = masterDefendantPrisonRepository.findBy(oldMasterDefendantId);
        if (nonNull(old)) {
            saveIfNotOlder(newMasterDefendantId, old.getPrisonId(), old.getPrisonName(), old.getLastUpdated());
        }
    }

    private void saveIfNotOlder(final UUID masterDefendantId, final UUID prisonId, final String prisonName, final ZonedDateTime updatedAt) {
        final MasterDefendantPrisonEntity current = masterDefendantPrisonRepository.findBy(masterDefendantId);
        if (isNull(current)) {
            masterDefendantPrisonRepository.save(new MasterDefendantPrisonEntity(masterDefendantId, prisonId, prisonName, updatedAt));
        } else if (!updatedAt.isBefore(current.getLastUpdated())) {
            current.setPrisonId(prisonId);
            current.setPrisonName(prisonName);
            current.setLastUpdated(updatedAt);
            masterDefendantPrisonRepository.save(current);
        }
    }

    private static boolean isPrison(final CustodialEstablishment custodialEstablishment) {
        return nonNull(custodialEstablishment) && PRISON.equalsIgnoreCase(custodialEstablishment.getCustody());
    }
}
