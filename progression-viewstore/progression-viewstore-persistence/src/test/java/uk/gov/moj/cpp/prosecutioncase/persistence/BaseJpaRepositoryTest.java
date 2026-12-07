package uk.gov.moj.cpp.prosecutioncase.persistence;

import uk.gov.moj.cpp.HibernateTestEntityManagerProvider;

import org.junit.jupiter.api.extension.RegisterExtension;

public abstract class BaseJpaRepositoryTest {

    private static final String PERSISTENCE_UNIT = "progression-test-persistence-unit";

    @RegisterExtension
    public static HibernateTestEntityManagerProvider hibernateTestEntityManagerProvider = new HibernateTestEntityManagerProvider(PERSISTENCE_UNIT);

}
