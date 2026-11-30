package uk.gov.moj.cpp.prosecutioncase.persistence.repository;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.moj.cpp.prosecutioncase.persistence.entity.CourtApplicationCaseEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.CourtApplicationCaseKey;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.CourtApplicationEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.ProsecutionCaseEntity;

import java.util.List;
import java.util.UUID;

import javax.inject.Inject;
import org.apache.deltaspike.testcontrol.api.junit.CdiTestRunner;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
@RunWith(CdiTestRunner.class)
public class CourtApplicationCaseRepositoryTest {

    @Inject
    private CourtApplicationCaseRepository courtApplicationCaseRepository;

    @Inject
    private ProsecutionCaseRepository prosecutionCaseRepository;

    @Inject
    CourtApplicationRepository courtApplicationRepository;

    private CourtApplicationCaseKey courtApplicationCaseKey;
    private CourtApplicationCaseEntity courtApplicationCaseEntity;
    private CourtApplicationEntity courtApplicationEntity;
    private ProsecutionCaseEntity prosecutionCaseEntity;

    private static UUID APPLICATION_ID;
    private static UUID CASE_ID;

    @Before
    public void setUp() {

        APPLICATION_ID = randomUUID();
        CASE_ID = randomUUID();

        prosecutionCaseEntity = new ProsecutionCaseEntity();
        prosecutionCaseEntity.setCaseId(CASE_ID);
        prosecutionCaseEntity.setPayload(createObjectBuilder()
                .add("defendants", createArrayBuilder().add(createObjectBuilder()
                                .add("id", randomUUID().toString()).build())
                        .build()).add("caseStatus", "INACTIVE")
                .build().toString());
        prosecutionCaseRepository.save(prosecutionCaseEntity);


        courtApplicationEntity = new CourtApplicationEntity();
        courtApplicationEntity.setPayload(createObjectBuilder().build().toString());
        courtApplicationEntity.setApplicationId(APPLICATION_ID);

        courtApplicationCaseKey = new CourtApplicationCaseKey(randomUUID(), APPLICATION_ID, CASE_ID);
        courtApplicationCaseEntity = new CourtApplicationCaseEntity();
        courtApplicationCaseEntity.setId(courtApplicationCaseKey);
        courtApplicationCaseEntity.setCourtApplication(courtApplicationEntity);
        courtApplicationCaseEntity.setCaseReference("caseReference");
        courtApplicationCaseRepository.save(courtApplicationCaseEntity);

    }

    @Test
    public void shouldFindCourtApplicationCaseEntityByApplicationId() {
        final String actual = courtApplicationCaseRepository.findCaseStatusByApplicationId(APPLICATION_ID, CASE_ID);
        assertThat(actual, is(notNullValue()));
    }

    @Test
    public void shouldDeleteByApplicationId() {
        courtApplicationCaseRepository.removeByApplicationId(APPLICATION_ID);

        final List<CourtApplicationCaseEntity> actual = courtApplicationCaseRepository.findByApplicationId(APPLICATION_ID);
        assertThat(actual.size(), is(0));
    }

    @Test
    public void shouldFindCourtApplicationCaseEntityByApplicationIdAndCaseId() {
        CourtApplicationCaseEntity byApplicationIdAndCaseId = courtApplicationCaseRepository.findByApplicationIdAndCaseId(APPLICATION_ID, CASE_ID);
        assertThat(byApplicationIdAndCaseId.getCourtApplication(), is(notNullValue()));
        assertThat(byApplicationIdAndCaseId.getCourtApplication().getApplicationId(), is(APPLICATION_ID));
    }

    @Test
    public void shouldFindCaseReferencesInIgnoringCaseAndReturningDistinctUpperCasedValues() {
        // two applications linked to the same reference, stored in lower case
        saveApplicationLinkedToCaseReference("par-401");
        saveApplicationLinkedToCaseReference("par-401");
        saveApplicationLinkedToCaseReference("PAR-402");

        final List<String> actual = courtApplicationCaseRepository.findCaseReferencesIn(asList("PAR-401", "PAR-999"));

        assertThat(actual, contains("PAR-401"));
    }

    @Test
    public void shouldFindCaseReferencesInReturningEmptyWhenNoReferenceMatches() {
        saveApplicationLinkedToCaseReference("PAR-501");

        final List<String> actual = courtApplicationCaseRepository.findCaseReferencesIn(singletonList("PAR-999"));

        assertThat(actual, is(empty()));
    }

    private void saveApplicationLinkedToCaseReference(final String caseReference) {
        final UUID applicationId = randomUUID();
        final CourtApplicationEntity application = new CourtApplicationEntity();
        application.setPayload(createObjectBuilder().build().toString());
        application.setApplicationId(applicationId);

        final CourtApplicationCaseEntity applicationCase = new CourtApplicationCaseEntity();
        applicationCase.setId(new CourtApplicationCaseKey(randomUUID(), applicationId, randomUUID()));
        applicationCase.setCourtApplication(application);
        applicationCase.setCaseReference(caseReference);
        courtApplicationCaseRepository.save(applicationCase);
    }
}
