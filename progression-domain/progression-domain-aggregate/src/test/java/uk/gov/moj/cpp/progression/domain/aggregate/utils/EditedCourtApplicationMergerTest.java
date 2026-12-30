package uk.gov.moj.cpp.progression.domain.aggregate.utils;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static uk.gov.justice.core.courts.ApplicationStatus.DRAFT;
import static uk.gov.justice.core.courts.ApplicationStatus.FINALISED;
import static uk.gov.justice.core.courts.AssociatedDefenceOrganisation.associatedDefenceOrganisation;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase;
import static uk.gov.justice.core.courts.CourtApplicationParty.courtApplicationParty;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence;
import static uk.gov.justice.core.courts.JudicialResult.judicialResult;
import static uk.gov.justice.core.courts.JudicialResultCategory.FINAL;
import static uk.gov.justice.core.courts.MasterDefendant.masterDefendant;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.core.courts.PersonDefendant.personDefendant;
import static uk.gov.justice.core.courts.ProsecutingAuthority.prosecutingAuthority;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.moj.cpp.progression.domain.aggregate.utils.EditedCourtApplicationMerger.retainResultedState;

import uk.gov.justice.core.courts.AssociatedDefenceOrganisation;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.JudicialResult;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutingAuthority;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class EditedCourtApplicationMergerTest {

    private static final UUID APPLICATION_ID = randomUUID();
    private static final UUID CASE_ID = randomUUID();
    private static final UUID OFFENCE_ID = randomUUID();
    private static final UUID SUBJECT_ID = randomUUID();
    private static final UUID APPLICANT_ID = randomUUID();
    private static final JudicialResult APPLICATION_RESULT = result("Granted");
    private static final JudicialResult OFFENCE_RESULT = result("Absolute discharge");
    private static final LocalDate CONVICTION_DATE = LocalDate.of(2026, 11, 30);

    @Test
    void shouldKeepResultsAndResultedAttributesWhenEditCarriesNone() {
        final CourtApplication merged = retainResultedState(resultedApplication(), editedApplication("Edited wording", OFFENCE_ID));

        assertThat(merged.getApplicationStatus(), is(FINALISED));
        assertThat(merged.getJudicialResults(), contains(APPLICATION_RESULT));
        assertThat(merged.getApplicationResultCodeForLaa(), is("G"));
        assertThat(merged.getProceedingsConcluded(), is(true));

        final Offence offence = merged.getCourtApplicationCases().get(0).getOffences().get(0);
        assertThat(offence.getJudicialResults(), contains(OFFENCE_RESULT));
        assertThat(offence.getConvictionDate(), is(CONVICTION_DATE));
        assertThat(offence.getWording(), is("Original wording"));

        assertThat(merged.getSubject().getMasterDefendant().getPersonDefendant().getBailConditions(), is("Curfew"));
        assertThat(merged.getSubject().getMasterDefendant().getPersonDefendant().getArrestSummonsNumber(), is("EDITED-ASN"));
    }

    @Test
    void shouldKeepExistingResultsOverThoseCarriedByTheEdit() {
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withJudicialResults(singletonList(result("Refused")))
                .build();

        final CourtApplication merged = retainResultedState(resultedApplication(), edited);

        assertThat(merged.getJudicialResults(), contains(APPLICATION_RESULT));
    }

    @Test
    void shouldKeepFieldsTheEditDoesNotOwn() {
        final UUID parentApplicationId = randomUUID();
        final LocalDate decisionSoughtBy = LocalDate.of(2026, 12, 15);
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withParentApplicationId(parentApplicationId)
                .withIsGroupCaseApplication(true)
                .withRemovalReason("Removal reason")
                .withApplicationDecisionSoughtByDate(decisionSoughtBy)
                .build();

        final CourtApplication merged = retainResultedState(existing, editedApplication("Edited wording", OFFENCE_ID));

        assertThat(merged.getParentApplicationId(), is(parentApplicationId));
        assertThat(merged.getIsGroupCaseApplication(), is(true));
        assertThat(merged.getRemovalReason(), is("Removal reason"));
        assertThat(merged.getApplicationDecisionSoughtByDate(), is(decisionSoughtBy));
    }

    @Test
    void shouldTakeFieldsTheEditOwnsAsSentIncludingClearedOnes() {
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withApplicationParticulars("Original particulars")
                .withOutOfTimeReasons("Original reasons")
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withApplicationParticulars("Edited particulars")
                .build();

        final CourtApplication merged = retainResultedState(existing, edited);

        assertThat(merged.getApplicationParticulars(), is("Edited particulars"));
        assertThat(merged.getOutOfTimeReasons(), is(nullValue()));
    }

    @Test
    void shouldKeepExistingBailConditionsOverTheInitiatedValueTheEditCarries() {
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withSubject(subject("EDITED-ASN", "Bail conditions at initiation"))
                .build();

        final CourtApplication merged = retainResultedState(resultedApplication(), edited);

        assertThat(merged.getSubject().getMasterDefendant().getPersonDefendant().getBailConditions(), is("Curfew"));
    }

    @Test
    void shouldKeepTheExistingOffencesWhateverTheEditCarries() {
        final CourtApplication merged = retainResultedState(resultedApplication(), editedApplication("Edited wording", randomUUID()));

        final List<Offence> offences = merged.getCourtApplicationCases().get(0).getOffences();
        assertThat(offences.size(), is(1));
        assertThat(offences.get(0).getId(), is(OFFENCE_ID));
        assertThat(offences.get(0).getWording(), is("Original wording"));
        assertThat(offences.get(0).getJudicialResults(), contains(OFFENCE_RESULT));
    }

    @Test
    void shouldKeepCourtOrderOffenceResults() {
        final UUID courtOrderId = randomUUID();
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withCourtOrder(courtOrder().withId(courtOrderId).withCourtOrderOffences(singletonList(courtOrderOffence()
                        .withProsecutionCaseId(CASE_ID)
                        .withOffence(offence().withId(OFFENCE_ID).withJudicialResults(singletonList(OFFENCE_RESULT)).build())
                        .build())).build())
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withCourtOrder(courtOrder().withId(courtOrderId).withCourtOrderOffences(singletonList(courtOrderOffence()
                        .withProsecutionCaseId(CASE_ID)
                        .withOffence(offence().withId(OFFENCE_ID).build())
                        .build())).build())
                .build();

        final CourtApplication merged = retainResultedState(existing, edited);

        assertThat(merged.getCourtOrder().getCourtOrderOffences().get(0).getOffence().getJudicialResults(), contains(OFFENCE_RESULT));
    }

    @Test
    void shouldKeepTheStoredCaseDetailsOverTheInitiatedOnesTheEditCarries() {
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withCourtApplicationCases(singletonList(courtApplicationCase()
                        .withValuesFrom(resultedApplication().getCourtApplicationCases().get(0))
                        .withCaseStatus("INACTIVE")
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN("URN").withProsecutionAuthorityOUCode("OU-CODE").build())
                        .build()))
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withCourtApplicationCases(singletonList(courtApplicationCase()
                        .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID).getCourtApplicationCases().get(0))
                        .withCaseStatus("ACTIVE")
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN("URN").build())
                        .build()))
                .build();

        final CourtApplicationCase merged = retainResultedState(existing, edited).getCourtApplicationCases().get(0);

        assertThat(merged.getCaseStatus(), is("INACTIVE"));
        assertThat(merged.getProsecutionCaseIdentifier().getProsecutionAuthorityOUCode(), is("OU-CODE"));
    }

    @Test
    void shouldKeepTheStoredProsecutorDetailsForTheSameProsecutor() {
        final UUID prosecutorId = randomUUID();
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withApplicant(applicant(prosecutingAuthority().withProsecutionAuthorityId(prosecutorId).withProsecutionAuthorityOUCode("OU-CODE").build()))
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withApplicant(applicant(prosecutingAuthority().withProsecutionAuthorityId(prosecutorId).build()))
                .build();

        assertThat(retainResultedState(existing, edited).getApplicant().getProsecutingAuthority().getProsecutionAuthorityOUCode(), is("OU-CODE"));
    }

    @Test
    void shouldTakeTheEditedProsecutorWhenADifferentProsecutorIsChosen() {
        final ProsecutingAuthority newProsecutor = prosecutingAuthority().withProsecutionAuthorityId(randomUUID()).build();
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withApplicant(applicant(prosecutingAuthority().withProsecutionAuthorityId(randomUUID()).withProsecutionAuthorityOUCode("OU-CODE").build()))
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withApplicant(applicant(newProsecutor))
                .build();

        assertThat(retainResultedState(existing, edited).getApplicant().getProsecutingAuthority(), is(sameInstance(newProsecutor)));
    }

    @Test
    void shouldKeepPartyStateTheEditDoesNotOwn() {
        final AssociatedDefenceOrganisation defenceOrganisation = associatedDefenceOrganisation().withApplicationReference("LAA-REF").build();
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withSubject(courtApplicationParty()
                        .withValuesFrom(subject("ORIGINAL-ASN", "Curfew"))
                        .withAssociatedDefenceOrganisation(defenceOrganisation)
                        .build())
                .build();

        final CourtApplication merged = retainResultedState(existing, editedApplication("Edited wording", OFFENCE_ID));

        assertThat(merged.getSubject().getAssociatedDefenceOrganisation(), is(defenceOrganisation));
        assertThat(merged.getSubject().getMasterDefendant().getPersonDefendant().getArrestSummonsNumber(), is("EDITED-ASN"));
    }

    @Test
    void shouldTakeTheEditedUpdatedOnWhenThePartyAddressChanged() {
        final LocalDate updatedOn = LocalDate.of(2026, 12, 29);
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withSubject(courtApplicationParty()
                        .withValuesFrom(subject("EDITED-ASN", null))
                        .withUpdatedOn(updatedOn)
                        .build())
                .build();

        final CourtApplication merged = retainResultedState(resultedApplication(), edited);

        assertThat(merged.getSubject().getUpdatedOn(), is(updatedOn));
    }

    @Test
    void shouldTakeTheEditedSubjectAsSentWhenTheSubjectChanged() {
        final CourtApplicationParty newSubject = courtApplicationParty()
                .withId(randomUUID())
                .withMasterDefendant(masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withPersonDefendant(personDefendant().withArrestSummonsNumber("NEW-ASN").build())
                        .build())
                .build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withSubject(newSubject)
                .build();

        assertThat(retainResultedState(resultedApplication(), edited).getSubject(), is(sameInstance(newSubject)));
    }

    @Test
    void shouldTakeTheEditedCourtOrderAsSentWhenADifferentOrderIsChosen() {
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withCourtOrder(courtOrder().withId(randomUUID()).build())
                .build();
        final CourtOrder newOrder = courtOrder().withId(randomUUID()).build();
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withCourtOrder(newOrder)
                .build();

        assertThat(retainResultedState(existing, edited).getCourtOrder(), is(sameInstance(newOrder)));
    }

    @Test
    void shouldRemoveTheCourtOrderTheEditRemoved() {
        final CourtApplication existing = courtApplication()
                .withValuesFrom(resultedApplication())
                .withCourtOrder(courtOrder().withId(randomUUID()).build())
                .build();

        assertThat(retainResultedState(existing, editedApplication("Edited wording", OFFENCE_ID)).getCourtOrder(), is(nullValue()));
    }

    @Test
    void shouldReturnTheEditedApplicationWhenThereIsNoExistingApplication() {
        final CourtApplication edited = editedApplication("Edited wording", OFFENCE_ID);

        assertThat(retainResultedState(null, edited), is(sameInstance(edited)));
    }

    @Test
    void shouldDropCasesTheEditRemoved() {
        final CourtApplication edited = courtApplication()
                .withValuesFrom(editedApplication("Edited wording", OFFENCE_ID))
                .withCourtApplicationCases(List.of())
                .build();

        assertThat(retainResultedState(resultedApplication(), edited).getCourtApplicationCases(), is(empty()));
    }

    private static CourtApplication resultedApplication() {
        return courtApplication()
                .withId(APPLICATION_ID)
                .withApplicationStatus(FINALISED)
                .withJudicialResults(singletonList(APPLICATION_RESULT))
                .withApplicationResultCodeForLaa("G")
                .withProceedingsConcluded(true)
                .withCourtApplicationCases(singletonList(courtApplicationCase()
                        .withProsecutionCaseId(CASE_ID)
                        .withOffences(singletonList(offence()
                                .withId(OFFENCE_ID)
                                .withWording("Original wording")
                                .withConvictionDate(CONVICTION_DATE)
                                .withJudicialResults(singletonList(OFFENCE_RESULT))
                                .build()))
                        .build()))
                .withSubject(subject("ORIGINAL-ASN", "Curfew"))
                .build();
    }

    private static CourtApplication editedApplication(final String offenceWording, final UUID offenceId) {
        return courtApplication()
                .withId(APPLICATION_ID)
                .withApplicationStatus(DRAFT)
                .withCourtApplicationCases(singletonList(courtApplicationCase()
                        .withProsecutionCaseId(CASE_ID)
                        .withOffences(singletonList(offence()
                                .withId(offenceId)
                                .withWording(offenceWording)
                                .build()))
                        .build()))
                .withSubject(subject("EDITED-ASN", null))
                .build();
    }

    private static CourtApplicationParty subject(final String arrestSummonsNumber, final String bailConditions) {
        return courtApplicationParty()
                .withId(SUBJECT_ID)
                .withMasterDefendant(masterDefendant()
                        .withMasterDefendantId(SUBJECT_ID)
                        .withPersonDefendant(personDefendant()
                                .withArrestSummonsNumber(arrestSummonsNumber)
                                .withBailConditions(bailConditions)
                                .build())
                        .build())
                .build();
    }

    private static CourtApplicationParty applicant(final ProsecutingAuthority prosecutingAuthority) {
        return courtApplicationParty()
                .withId(APPLICANT_ID)
                .withProsecutingAuthority(prosecutingAuthority)
                .build();
    }

    private static JudicialResult result(final String label) {
        return judicialResult()
                .withJudicialResultId(randomUUID())
                .withLabel(label)
                .withCategory(FINAL)
                .build();
    }
}
