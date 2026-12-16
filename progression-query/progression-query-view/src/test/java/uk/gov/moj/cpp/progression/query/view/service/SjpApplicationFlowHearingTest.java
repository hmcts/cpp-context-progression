package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantJudicialResult;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.JudicialResult;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Verdict;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SjpApplicationFlowHearingTest {

    private static final UUID CASE_ID = UUID.randomUUID();
    private static final UUID DEFENDANT_ID = UUID.randomUUID();
    private static final UUID MASTER_DEFENDANT_ID = UUID.randomUUID();
    private static final UUID REOPENED_OFFENCE_ID = UUID.randomUUID();
    private static final UUID OTHER_OFFENCE_ID = UUID.randomUUID();

    private static final List<Defendant> CASE_DEFENDANTS = singletonList(Defendant.defendant()
            .withId(DEFENDANT_ID)
            .withMasterDefendantId(MASTER_DEFENDANT_ID)
            .withOffences(asList(offence(REOPENED_OFFENCE_ID), offence(OTHER_OFFENCE_ID)))
            .withDefendantCaseJudicialResults(singletonList(JudicialResult.judicialResult().withLabel("Court hearing result").build()))
            .build());

    @Test
    void shouldMoveTheCasesApplicationOffencesWithoutPleaOrVerdictOntoItsDefendantsAndDropTheApplication() {
        final List<JudicialResult> offenceResults = singletonList(JudicialResult.judicialResult().withLabel("Fine").build());
        final Offence reDecidedOffence = Offence.offence()
                .withId(REOPENED_OFFENCE_ID)
                .withJudicialResults(offenceResults)
                .withPlea(plea(REOPENED_OFFENCE_ID))
                .withVerdict(verdict(REOPENED_OFFENCE_ID))
                .build();
        final List<DefendantJudicialResult> defendantJudicialResults = singletonList(DefendantJudicialResult.defendantJudicialResult()
                .withMasterDefendantId(MASTER_DEFENDANT_ID).build());
        final Hearing sessionHearing = Hearing.hearing()
                .withId(UUID.randomUUID())
                .withIsSJPHearing(true)
                .withDefendantJudicialResults(defendantJudicialResults)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withJudicialResults(singletonList(JudicialResult.judicialResult().withLabel("Reopening granted").build()))
                        .withCourtApplicationCases(asList(
                                applicationCase(CASE_ID, reDecidedOffence),
                                applicationCase(UUID.randomUUID(), offence(UUID.randomUUID()))))
                        .build()))
                .build();

        final Hearing hearing = SjpApplicationFlowHearing.toCaseHearing(sessionHearing, CASE_ID, CASE_DEFENDANTS);

        assertThat(hearing.getId(), is(sessionHearing.getId()));
        assertThat(hearing.getIsSJPHearing(), is(true));
        assertThat(hearing.getDefendantJudicialResults(), is(defendantJudicialResults));
        assertThat(hearing.getCourtApplications(), is(nullValue()));
        assertThat(hearing.getProsecutionCases().size(), is(1));
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        assertThat(prosecutionCase.getId(), is(CASE_ID));
        assertThat(prosecutionCase.getDefendants().size(), is(1));
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        assertThat(defendant.getId(), is(DEFENDANT_ID));
        assertThat(defendant.getMasterDefendantId(), is(MASTER_DEFENDANT_ID));
        assertThat(defendant.getProsecutionCaseId(), is(CASE_ID));
        assertThat(defendant.getOffences().size(), is(1));
        final Offence offence = defendant.getOffences().get(0);
        assertThat(offence.getId(), is(REOPENED_OFFENCE_ID));
        assertThat(offence.getJudicialResults(), is(offenceResults));
        assertThat(offence.getPlea(), is(nullValue()));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(defendant.getDefendantCaseJudicialResults(), is(nullValue()));
    }

    @Test
    void shouldLeaveNoProsecutionCaseWhenTheApplicationIsForAnotherCase() {
        final Hearing sessionHearing = Hearing.hearing()
                .withId(UUID.randomUUID())
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withCourtApplicationCases(singletonList(applicationCase(UUID.randomUUID(), offence(REOPENED_OFFENCE_ID))))
                        .build()))
                .build();

        final Hearing hearing = SjpApplicationFlowHearing.toCaseHearing(sessionHearing, CASE_ID, CASE_DEFENDANTS);

        assertThat(hearing.getProsecutionCases(), is(nullValue()));
        assertThat(hearing.getCourtApplications(), is(nullValue()));
    }

    @Test
    void shouldKeepACaseDecisionHearingButRemoveThePleaAndVerdictOfEveryOffence() {
        final List<JudicialResult> offenceResults = singletonList(JudicialResult.judicialResult().withLabel("Fine").build());
        final Hearing decisionHearing = Hearing.hearing()
                .withId(UUID.randomUUID())
                .withIsSJPHearing(true)
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(CASE_ID)
                        .withDefendants(singletonList(Defendant.defendant()
                                .withId(DEFENDANT_ID)
                                .withMasterDefendantId(MASTER_DEFENDANT_ID)
                                .withOffences(asList(
                                        Offence.offence()
                                                .withId(REOPENED_OFFENCE_ID)
                                                .withJudicialResults(offenceResults)
                                                .withPlea(plea(REOPENED_OFFENCE_ID))
                                                .withVerdict(verdict(REOPENED_OFFENCE_ID))
                                                .build(),
                                        Offence.offence()
                                                .withId(OTHER_OFFENCE_ID)
                                                .withPlea(plea(OTHER_OFFENCE_ID))
                                                .withVerdict(verdict(OTHER_OFFENCE_ID))
                                                .build()))
                                .build()))
                        .build()))
                .build();

        final Hearing hearing = SjpApplicationFlowHearing.toCaseHearing(decisionHearing, CASE_ID, CASE_DEFENDANTS);

        assertThat(hearing.getId(), is(decisionHearing.getId()));
        assertThat(hearing.getIsSJPHearing(), is(true));
        assertThat(hearing.getProsecutionCases().size(), is(1));
        assertThat(hearing.getProsecutionCases().get(0).getId(), is(CASE_ID));
        final Defendant defendant = hearing.getProsecutionCases().get(0).getDefendants().get(0);
        assertThat(defendant.getId(), is(DEFENDANT_ID));
        assertThat(defendant.getMasterDefendantId(), is(MASTER_DEFENDANT_ID));
        assertThat(defendant.getOffences().size(), is(2));
        assertThat(defendant.getOffences().get(0).getId(), is(REOPENED_OFFENCE_ID));
        assertThat(defendant.getOffences().get(0).getJudicialResults(), is(offenceResults));
        assertThat(defendant.getOffences().get(1).getId(), is(OTHER_OFFENCE_ID));
        defendant.getOffences().forEach(offence -> {
            assertThat(offence.getPlea(), is(nullValue()));
            assertThat(offence.getVerdict(), is(nullValue()));
        });
    }

    @Test
    void shouldKeepACaseDecisionHearingWhoseCaseHasNoDefendants() {
        final Hearing decisionHearing = Hearing.hearing()
                .withId(UUID.randomUUID())
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().withId(CASE_ID).build()))
                .build();

        final Hearing hearing = SjpApplicationFlowHearing.toCaseHearing(decisionHearing, CASE_ID, CASE_DEFENDANTS);

        assertThat(hearing.getProsecutionCases(), is(decisionHearing.getProsecutionCases()));
    }

    private static CourtApplicationCase applicationCase(final UUID caseId, final Offence offence) {
        return CourtApplicationCase.courtApplicationCase()
                .withProsecutionCaseId(caseId)
                .withOffences(singletonList(offence))
                .build();
    }

    private static Plea plea(final UUID offenceId) {
        return Plea.plea().withOffenceId(offenceId).withPleaValue("GUILTY").withPleaDate(LocalDate.now()).build();
    }

    private static Verdict verdict(final UUID offenceId) {
        return Verdict.verdict().withOffenceId(offenceId).withVerdictDate(LocalDate.now()).build();
    }

    private static Offence offence(final UUID id) {
        return Offence.offence().withId(id).build();
    }
}
