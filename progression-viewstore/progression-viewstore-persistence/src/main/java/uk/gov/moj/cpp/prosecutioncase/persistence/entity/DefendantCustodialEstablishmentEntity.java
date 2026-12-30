package uk.gov.moj.cpp.prosecutioncase.persistence.entity;

import static java.util.Objects.hash;

import java.io.Serializable;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

/**
 * The current custodial establishment of a person, across all of their matched cases. A row without
 * one means that it was cleared.
 */
@Entity
@Table(name = "defendant_custodial_establishment")
public class DefendantCustodialEstablishmentEntity implements Serializable {

    private static final long serialVersionUID = 4308160347816206482L;

    @Id
    @Column(name = "master_defendant_id", unique = true, nullable = false)
    private UUID masterDefendantId;

    @Column(name = "custodial_establishment_id")
    private UUID custodialEstablishmentId;

    @Column(name = "custodial_establishment_name")
    private String custodialEstablishmentName;

    @Column(name = "last_updated", nullable = false)
    private ZonedDateTime lastUpdated;

    public DefendantCustodialEstablishmentEntity() {
        // for JPA
    }

    public DefendantCustodialEstablishmentEntity(final UUID masterDefendantId, final UUID custodialEstablishmentId, final String custodialEstablishmentName, final ZonedDateTime lastUpdated) {
        this.masterDefendantId = masterDefendantId;
        this.custodialEstablishmentId = custodialEstablishmentId;
        this.custodialEstablishmentName = custodialEstablishmentName;
        this.lastUpdated = lastUpdated;
    }

    public UUID getMasterDefendantId() {
        return masterDefendantId;
    }

    public void setMasterDefendantId(final UUID masterDefendantId) {
        this.masterDefendantId = masterDefendantId;
    }

    public UUID getCustodialEstablishmentId() {
        return custodialEstablishmentId;
    }

    public void setCustodialEstablishmentId(final UUID custodialEstablishmentId) {
        this.custodialEstablishmentId = custodialEstablishmentId;
    }

    public String getCustodialEstablishmentName() {
        return custodialEstablishmentName;
    }

    public void setCustodialEstablishmentName(final String custodialEstablishmentName) {
        this.custodialEstablishmentName = custodialEstablishmentName;
    }

    public ZonedDateTime getLastUpdated() {
        return lastUpdated;
    }

    public void setLastUpdated(final ZonedDateTime lastUpdated) {
        this.lastUpdated = lastUpdated;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return Objects.equals(masterDefendantId, ((DefendantCustodialEstablishmentEntity) o).masterDefendantId);
    }

    @Override
    public int hashCode() {
        return hash(masterDefendantId);
    }
}
