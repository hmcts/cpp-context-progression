package uk.gov.moj.cpp.prosecutioncase.persistence.repository;

import uk.gov.moj.cpp.prosecutioncase.persistence.entity.DefendantCustodialEstablishmentEntity;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.apache.deltaspike.data.api.EntityRepository;
import org.apache.deltaspike.data.api.Query;
import org.apache.deltaspike.data.api.QueryParam;
import org.apache.deltaspike.data.api.Repository;

@Repository
public interface DefendantCustodialEstablishmentRepository extends EntityRepository<DefendantCustodialEstablishmentEntity, UUID> {

    @Query("from DefendantCustodialEstablishmentEntity entity where entity.masterDefendantId in (:masterDefendantIds)")
    List<DefendantCustodialEstablishmentEntity> findByMasterDefendantIds(@QueryParam("masterDefendantIds") Collection<UUID> masterDefendantIds);
}
