package uk.gov.moj.cpp.prosecutioncase.event.service;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

import uk.gov.moj.cpp.progression.events.CustodialEstablishment;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.DefendantCustodialEstablishmentRepository;

import java.time.ZonedDateTime;
import java.util.UUID;

import javax.inject.Inject;

/**
 * Keeps the current custodial establishment of each master defendant. The newest event wins, because events from
 * different cases of the same person can arrive out of order.
 */
public class DefendantCustodialEstablishmentService {

    private static final String PRISON = "Prison";

    @Inject
    private DefendantCustodialEstablishmentRepository defendantCustodialEstablishmentRepository;

    /**
     * Records the person's custodial establishment. Only prisons are kept: no establishment, or one
     * that is not a prison (a hospital, for example), clears it.
     */
    public void setCustodialEstablishment(final UUID masterDefendantId, final CustodialEstablishment custodialEstablishment, final ZonedDateTime updatedAt) {
        if (isPrison(custodialEstablishment)) {
            saveIfNotOlder(masterDefendantId, custodialEstablishment.getId(), custodialEstablishment.getName(), updatedAt);
        } else {
            clearCustodialEstablishment(masterDefendantId, updatedAt);
        }
    }

    /**
     * Keeps the row without an establishment, so that an older event cannot bring it back.
     */
    public void clearCustodialEstablishment(final UUID masterDefendantId, final ZonedDateTime updatedAt) {
        saveIfNotOlder(masterDefendantId, null, null, updatedAt);
    }

    /**
     * Copies the establishment to the new master defendant when defendants are matched or unmatched. The
     * old row stays, because other defendants may still have the old master defendant id.
     */
    public void carryOver(final UUID oldMasterDefendantId, final UUID newMasterDefendantId) {
        if (isNull(oldMasterDefendantId) || isNull(newMasterDefendantId) || oldMasterDefendantId.equals(newMasterDefendantId)) {
            return;
        }
        final DefendantCustodialEstablishmentEntity old = defendantCustodialEstablishmentRepository.findBy(oldMasterDefendantId);
        if (nonNull(old)) {
            saveIfNotOlder(newMasterDefendantId, old.getCustodialEstablishmentId(), old.getCustodialEstablishmentName(), old.getLastUpdated());
        }
    }

    private void saveIfNotOlder(final UUID masterDefendantId, final UUID custodialEstablishmentId, final String custodialEstablishmentName, final ZonedDateTime updatedAt) {
        final DefendantCustodialEstablishmentEntity current = defendantCustodialEstablishmentRepository.findBy(masterDefendantId);
        if (isNull(current)) {
            defendantCustodialEstablishmentRepository.save(new DefendantCustodialEstablishmentEntity(masterDefendantId, custodialEstablishmentId, custodialEstablishmentName, updatedAt));
        } else if (!updatedAt.isBefore(current.getLastUpdated())) {
            current.setCustodialEstablishmentId(custodialEstablishmentId);
            current.setCustodialEstablishmentName(custodialEstablishmentName);
            current.setLastUpdated(updatedAt);
            defendantCustodialEstablishmentRepository.save(current);
        }
    }

    private static boolean isPrison(final CustodialEstablishment custodialEstablishment) {
        return nonNull(custodialEstablishment) && PRISON.equalsIgnoreCase(custodialEstablishment.getCustody());
    }
}
