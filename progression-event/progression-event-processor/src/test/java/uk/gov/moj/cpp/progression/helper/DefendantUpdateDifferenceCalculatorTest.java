package uk.gov.moj.cpp.progression.helper;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.nameUUIDFromBytes;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.core.courts.CustodialEstablishment.custodialEstablishment;
import static uk.gov.justice.core.courts.DefendantUpdate.defendantUpdate;
import static uk.gov.justice.core.courts.Person.person;
import static uk.gov.justice.core.courts.PersonDefendant.personDefendant;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.AssociatedPerson;
import uk.gov.justice.core.courts.CustodialEstablishment;
import uk.gov.justice.core.courts.DefendantUpdate;
import uk.gov.justice.core.courts.Gender;
import uk.gov.justice.core.courts.Person;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.Test;

class DefendantUpdateDifferenceCalculatorTest {

    @Test
    public void shouldUpdateDefendantWithParentGuardian() {
        final UUID originalDefendantId = UUID.randomUUID();
        final UUID originalProsecutionCaseId = UUID.randomUUID();
        final AssociatedPerson associatedPerson1 = AssociatedPerson
                .associatedPerson()
                .withRole("PARENT")
                .withPerson(Person.person()
                        .withFirstName("Parent1_FN")
                        .withLastName("Parent1_LN")
                        .withGender(Gender.MALE)
                        .withAddress(Address.address().build())
                        .build())
                .build();
        final AssociatedPerson associatedPerson2 = AssociatedPerson
                .associatedPerson()
                .withPerson(Person.person()
                        .withFirstName("Parent2_FN")
                        .withLastName("Parent2_LN")
                        .withGender(Gender.MALE)
                        .withAddress(Address.address().build())
                        .build())
                .withRole("PARENT")
                .build();
        final String firstName = RandomStringUtils.random(3);
        final AssociatedPerson associatedPerson3 = AssociatedPerson
                .associatedPerson()
                .withPerson(Person.person()
                        .withFirstName(firstName)
                        .withLastName(firstName)
                        .withGender(Gender.MALE)
                        .build())
                .withRole("ParentGuardian")

                .build();
        final DefendantUpdate originalDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson1))
                .build();
        final DefendantUpdate originalDefendantNextVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson2))
                .build();
        final DefendantUpdate matchedDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson3))
                .build();
        DefendantUpdateDifferenceCalculator defendantUpdateDifferenceCalculator = new DefendantUpdateDifferenceCalculator(originalDefendantPreviousVersion, originalDefendantNextVersion, matchedDefendantPreviousVersion);

        final List<AssociatedPerson> associatedPersons = defendantUpdateDifferenceCalculator.calculateAssociatedPersons();
        //Keeps 2 entries, one from matched defendant and other is next version
        assertThat(associatedPersons.size(), is(2));
        assertThat(associatedPersons.get(0).getPerson().getFirstName(), is(firstName));
    }

    @Test
    public void shouldUpdateDefendantWhenMatchedDefendantHasNoAssociatedPerson() {
        final UUID originalDefendantId = UUID.randomUUID();
        final UUID originalProsecutionCaseId = UUID.randomUUID();
        final UUID matchedDefendantId = UUID.randomUUID();
        final UUID matchedProsecutionCaseId = UUID.randomUUID();
        final AssociatedPerson associatedPerson1 = AssociatedPerson
                .associatedPerson()
                .withRole("PARENT")
                .withPerson(Person.person()
                        .withFirstName("Parent1_FN")
                        .withLastName("Parent1_LN")
                        .withGender(Gender.MALE)
                        .withAddress(Address.address().build())
                        .build())
                .build();
        final AssociatedPerson associatedPerson2 = AssociatedPerson
                .associatedPerson()
                .withPerson(Person.person()
                        .withFirstName("Parent2_FN")
                        .withLastName("Parent2_LN")
                        .withGender(Gender.FEMALE)
                        .withAddress(Address.address().build())
                        .build())
                .withRole("PARENT")
                .build();
        final DefendantUpdate originalDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson1))
                .build();
        final DefendantUpdate originalDefendantNextVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson2))
                .build();
        final DefendantUpdate matchedDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(matchedDefendantId)
                .withProsecutionCaseId(matchedProsecutionCaseId)
                .build();
        DefendantUpdateDifferenceCalculator defendantUpdateDifferenceCalculator = new DefendantUpdateDifferenceCalculator(originalDefendantPreviousVersion, originalDefendantNextVersion, matchedDefendantPreviousVersion);

        final List<AssociatedPerson> associatedPersons = defendantUpdateDifferenceCalculator.calculateAssociatedPersons();
        //Keeps 1 entries, only from next version
        assertThat(associatedPersons.size(), is(1));
    }

    @Test
    public void shouldUpdateDefendantWhenDefendantNextVersionHasNoAssociatedPerson() {
        final UUID originalDefendantId = UUID.randomUUID();
        final UUID originalProsecutionCaseId = UUID.randomUUID();
        final UUID matchedDefendantId = UUID.randomUUID();
        final UUID matchedProsecutionCaseId = UUID.randomUUID();
        final AssociatedPerson associatedPerson1 = AssociatedPerson
                .associatedPerson()
                .withRole("PARENT")
                .withPerson(Person.person()
                        .withFirstName("Parent1_FN")
                        .withLastName("Parent1_LN")
                        .withGender(Gender.MALE)
                        .withAddress(Address.address().build())
                        .build())
                .build();
        final DefendantUpdate originalDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .withAssociatedPersons(List.of(associatedPerson1))
                .build();
        final DefendantUpdate originalDefendantNextVersion = DefendantUpdate.defendantUpdate()
                .withId(originalDefendantId)
                .withProsecutionCaseId(originalProsecutionCaseId)
                .build();
        final DefendantUpdate matchedDefendantPreviousVersion = DefendantUpdate.defendantUpdate()
                .withId(matchedDefendantId)
                .withProsecutionCaseId(matchedProsecutionCaseId)
                .build();
        DefendantUpdateDifferenceCalculator defendantUpdateDifferenceCalculator = new DefendantUpdateDifferenceCalculator(originalDefendantPreviousVersion, originalDefendantNextVersion, matchedDefendantPreviousVersion);

        final List<AssociatedPerson> associatedPersons = defendantUpdateDifferenceCalculator.calculateAssociatedPersons();
        //Keeps 1 entries, only from next version
        assertThat(associatedPersons.size(), is(0));
    }

    @Test
    public void shouldCarryCustodialEstablishmentLastUpdatedToMatchedDefendantWhenThePrisonChanges() {
        final ZonedDateTime previousLastUpdated = ZonedDateTime.of(2026, 1, 15, 10, 30, 0, 0, UTC);
        final ZonedDateTime nextLastUpdated = ZonedDateTime.of(2026, 3, 1, 9, 0, 0, 0, UTC);
        final ZonedDateTime matchedLastUpdated = ZonedDateTime.of(2025, 11, 20, 16, 45, 0, 0, UTC);
        final CustodialEstablishment prisonB = prison("Prison B", nextLastUpdated);

        final DefendantUpdate matchedDefendantUpdate = new DefendantUpdateDifferenceCalculator(
                defendantUpdateWith(prison("Prison A", previousLastUpdated)),
                defendantUpdateWith(prisonB),
                defendantUpdateWith(prison("Prison A", matchedLastUpdated))
        ).calculateDefendantUpdate();

        final CustodialEstablishment custodialEstablishment = matchedDefendantUpdate.getPersonDefendant().getCustodialEstablishment();
        assertThat(custodialEstablishment.getId(), is(prisonB.getId()));
        assertThat(custodialEstablishment.getName(), is("Prison B"));
        assertThat(custodialEstablishment.getLastUpdated(), is(nextLastUpdated));
    }

    @Test
    public void shouldKeepMatchedDefendantCustodialEstablishmentLastUpdatedWhenThePrisonIsUnchanged() {
        final ZonedDateTime originalLastUpdated = ZonedDateTime.of(2026, 1, 15, 10, 30, 0, 0, UTC);
        final ZonedDateTime matchedLastUpdated = ZonedDateTime.of(2025, 11, 20, 16, 45, 0, 0, UTC);
        final CustodialEstablishment prisonA = prison("Prison A", originalLastUpdated);
        final CustodialEstablishment matchedPrison = prison("Prison C", matchedLastUpdated);

        final DefendantUpdate matchedDefendantUpdate = new DefendantUpdateDifferenceCalculator(
                defendantUpdateWith(prisonA),
                defendantUpdateWith(prisonA),
                defendantUpdateWith(matchedPrison)
        ).calculateDefendantUpdate();

        final CustodialEstablishment custodialEstablishment = matchedDefendantUpdate.getPersonDefendant().getCustodialEstablishment();
        assertThat(custodialEstablishment.getId(), is(matchedPrison.getId()));
        assertThat(custodialEstablishment.getLastUpdated(), is(matchedLastUpdated));
    }

    private static DefendantUpdate defendantUpdateWith(final CustodialEstablishment custodialEstablishment) {
        return defendantUpdate()
                .withId(randomUUID())
                .withProsecutionCaseId(randomUUID())
                .withPersonDefendant(personDefendant()
                        .withPersonDetails(person().build())
                        .withCustodialEstablishment(custodialEstablishment)
                        .build())
                .build();
    }

    private static CustodialEstablishment prison(final String name, final ZonedDateTime lastUpdated) {
        return custodialEstablishment()
                .withId(nameUUIDFromBytes(name.getBytes()))
                .withName(name)
                .withCustody("Prison")
                .withLastUpdated(lastUpdated)
                .build();
    }
}