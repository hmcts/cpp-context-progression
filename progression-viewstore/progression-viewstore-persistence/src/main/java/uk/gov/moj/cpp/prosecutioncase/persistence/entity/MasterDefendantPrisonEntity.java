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
 * The current prison of a person, across all of their matched cases. A row without a prison means
 * the prison was cleared.
 */
@Entity
@Table(name = "master_defendant_prison")
public class MasterDefendantPrisonEntity implements Serializable {

    private static final long serialVersionUID = 4308160347816206482L;

    @Id
    @Column(name = "master_defendant_id", unique = true, nullable = false)
    private UUID masterDefendantId;

    @Column(name = "prison_id")
    private UUID prisonId;

    @Column(name = "prison_name")
    private String prisonName;

    @Column(name = "last_updated", nullable = false)
    private ZonedDateTime lastUpdated;

    public MasterDefendantPrisonEntity() {
        // for JPA
    }

    public MasterDefendantPrisonEntity(final UUID masterDefendantId, final UUID prisonId, final String prisonName, final ZonedDateTime lastUpdated) {
        this.masterDefendantId = masterDefendantId;
        this.prisonId = prisonId;
        this.prisonName = prisonName;
        this.lastUpdated = lastUpdated;
    }

    public UUID getMasterDefendantId() {
        return masterDefendantId;
    }

    public void setMasterDefendantId(final UUID masterDefendantId) {
        this.masterDefendantId = masterDefendantId;
    }

    public UUID getPrisonId() {
        return prisonId;
    }

    public void setPrisonId(final UUID prisonId) {
        this.prisonId = prisonId;
    }

    public String getPrisonName() {
        return prisonName;
    }

    public void setPrisonName(final String prisonName) {
        this.prisonName = prisonName;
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
        return Objects.equals(masterDefendantId, ((MasterDefendantPrisonEntity) o).masterDefendantId);
    }

    @Override
    public int hashCode() {
        return hash(masterDefendantId);
    }
}
