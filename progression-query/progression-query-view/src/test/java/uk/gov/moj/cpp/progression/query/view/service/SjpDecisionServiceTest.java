package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUIDAndName;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCase;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCaseDecision;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisionHearing;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisions;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpOffence;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpPleaAndVerdict;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.InitiationCode;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SjpDecisionServiceTest {

    private static final UUID CASE_ID = UUID.randomUUID();
    private static final UUID DEFENDANT_ID = UUID.randomUUID();
    private static final UUID OFFENCE_ID = UUID.randomUUID();
    private static final JsonEnvelope QUERY = envelopeFrom(metadataWithRandomUUIDAndName(), createObjectBuilder().build());
    private static final ZonedDateTime DAY_1 = ZonedDateTime.parse("2026-01-01T10:00:00Z");
    private static final ZonedDateTime DAY_2 = ZonedDateTime.parse("2026-02-01T10:00:00Z");
    private static final ZonedDateTime DAY_3 = ZonedDateTime.parse("2026-02-01T10:05:00Z");
    private static final UUID STAT_DEC_TYPE_ID = UUID.randomUUID();
    private static final Set<UUID> IN_SCOPE_TYPE_IDS = Set.of(STAT_DEC_TYPE_ID);
    private static final List<CourtApplication> IN_SCOPE_APPLICATIONS = singletonList(application(STAT_DEC_TYPE_ID));
    private static final ProsecutionCase SJP_CASE = prosecutionCase(InitiationCode.J);

    @Mock
    private SjpQueryService sjpQueryService;

    @Mock
    private SjpDecisionResultsSource sjpDecisionResultsSource;

    @Mock
    private SjpPleaAndVerdictMapper sjpPleaAndVerdictMapper;

    @InjectMocks
    private SjpDecisionService sjpDecisionService;

    @Test
    void shouldFetchResultsForEveryDecisionIdAndSessionIdInTheOrderSjpDecisionsAreGiven() {
        final SjpCaseDecision first = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1);
        final SjpCaseDecision second = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_2);
        final SjpDecisionHearing firstHearing = caseDecisionHearing(first.id(), DAY_1);
        final SjpDecisionHearing secondHearing = caseDecisionHearing(second.id(), DAY_2);
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(asList(second, first)));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenReturn(Optional.empty());
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, first.id())).thenReturn(Optional.of(firstHearing));
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, second.id())).thenReturn(Optional.of(secondHearing));

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(asList(secondHearing, firstHearing)));

        final InOrder inOrder = inOrder(sjpDecisionResultsSource);
        inOrder.verify(sjpDecisionResultsSource).getDecisionHearing(QUERY, second.id());
        inOrder.verify(sjpDecisionResultsSource).getDecisionHearing(QUERY, second.sessionId());
        inOrder.verify(sjpDecisionResultsSource).getDecisionHearing(QUERY, first.id());
        inOrder.verify(sjpDecisionResultsSource).getDecisionHearing(QUERY, first.sessionId());
    }

    @Test
    void shouldShowTheReDecisionPublishedUnderTheSessionThatGrantedTheApplication() {
        final UUID secondSessionId = UUID.randomUUID();
        final SjpCaseDecision first = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1);
        final SjpCaseDecision reDecision = new SjpCaseDecision(UUID.randomUUID(), secondSessionId, DAY_3);
        final SjpDecisionHearing firstHearing = caseDecisionHearing(first.id(), DAY_1);
        final Offence reDecidedOffence = Offence.offence().withId(OFFENCE_ID).withOffenceCode("RE-DECIDED").build();
        final SjpDecisionHearing sessionHearing = new SjpDecisionHearing(Hearing.hearing()
                .withId(secondSessionId)
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(CASE_ID)
                                .withOffences(singletonList(reDecidedOffence))
                                .build()))
                        .build()))
                .build(), DAY_3);
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(asList(reDecision, first)));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenReturn(Optional.empty());
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, first.id())).thenReturn(Optional.of(firstHearing));
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, secondSessionId)).thenReturn(Optional.of(sessionHearing));

        final List<SjpDecisionHearing> hearings = getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS);

        assertThat(hearings.size(), is(2));
        assertThat(hearings.get(0).hearing().getId(), is(secondSessionId));
        assertThat(hearings.get(0).sharedTime(), is(DAY_3));
        assertThat(hearings.get(0).hearing().getCourtApplications(), is(nullValue()));
        assertThat(hearings.get(0).hearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences(), is(singletonList(reDecidedOffence)));
        assertThat(hearings.get(1), is(firstHearing));
    }

    @Test
    void shouldLeaveOutHearingsWithoutResultsForTheCase() {
        final SjpCaseDecision decision = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1);
        final SjpDecisionHearing anotherCasesSession = new SjpDecisionHearing(Hearing.hearing()
                .withId(decision.sessionId())
                .withCourtApplications(singletonList(CourtApplication.courtApplication()
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(UUID.randomUUID())
                                .withOffences(singletonList(Offence.offence().withId(UUID.randomUUID()).build()))
                                .build()))
                        .build()))
                .build(), DAY_1);
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(singletonList(decision)));
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, decision.id())).thenReturn(Optional.empty());
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, decision.sessionId())).thenReturn(Optional.of(anotherCasesSession));

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(emptyList()));
    }

    @Test
    void shouldAskResultsOnceForASessionSharedByDecisions() {
        final UUID sessionId = UUID.randomUUID();
        final SjpCaseDecision adjournment = new SjpCaseDecision(UUID.randomUUID(), sessionId, DAY_1);
        final SjpCaseDecision finalDecision = new SjpCaseDecision(UUID.randomUUID(), sessionId, DAY_2);
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(asList(finalDecision, adjournment)));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenReturn(Optional.empty());

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(emptyList()));

        verify(sjpDecisionResultsSource).getDecisionHearing(QUERY, sessionId);
    }

    @Test
    void shouldNotCallSjpOrResultsWhenCaseIsOutOfScope() {
        assertThat(getDecisionHearings(prosecutionCase(InitiationCode.C), IN_SCOPE_APPLICATIONS), is(emptyList()));
        assertThat(getDecisionHearings(SJP_CASE, singletonList(application(UUID.randomUUID()))), is(emptyList()));

        verifyNoInteractions(sjpQueryService, sjpDecisionResultsSource);
    }

    @Test
    void shouldNotCallResultsWhenSjpHasNoDecision() {
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(emptyList()));

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(emptyList()));
        verifyNoInteractions(sjpDecisionResultsSource);
    }

    @Test
    void shouldReturnNoDecisionsWhenSjpFails() {
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenThrow(new IllegalStateException("SJP unavailable"));

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(emptyList()));
    }

    @Test
    void shouldReturnNoDecisionsWhenResultsFails() {
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(singletonList(new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1))));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenThrow(new IllegalStateException("Results unavailable"));

        assertThat(getDecisionHearings(SJP_CASE, IN_SCOPE_APPLICATIONS), is(emptyList()));
    }

    @Test
    void shouldReturnTheOffencesCurrentPleasAndVerdictsInSjpWithTheDecisions() {
        final SjpCaseDecision decision = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1);
        final SjpDecisionHearing decisionHearing = caseDecisionHearing(decision.id(), DAY_1);
        final List<SjpOffence> offences = singletonList(new SjpOffence(OFFENCE_ID, null, null, null, null));
        final Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts = Map.of(OFFENCE_ID, new SjpPleaAndVerdict(null, null));
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(new SjpCase(singletonList(decision), offences));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenReturn(Optional.empty());
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, decision.id())).thenReturn(Optional.of(decisionHearing));
        when(sjpPleaAndVerdictMapper.getPleasAndVerdicts(offences)).thenReturn(pleasAndVerdicts);

        assertThat(getDecisions(SJP_CASE, IN_SCOPE_APPLICATIONS), is(new SjpDecisions(singletonList(decisionHearing), pleasAndVerdicts)));
    }

    @Test
    void shouldNotReturnPleasAndVerdictsWhenThereIsNoDecisionToShow() {
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(new SjpCase(emptyList(),
                singletonList(new SjpOffence(OFFENCE_ID, "GUILTY", DAY_1, null, null))));

        assertThat(getDecisions(SJP_CASE, IN_SCOPE_APPLICATIONS), is(SjpDecisions.none()));
        verifyNoInteractions(sjpPleaAndVerdictMapper);
    }

    @Test
    void shouldReturnNoDecisionsWhenReferenceDataFails() {
        final SjpCaseDecision decision = new SjpCaseDecision(UUID.randomUUID(), UUID.randomUUID(), DAY_1);
        when(sjpQueryService.getCase(QUERY, CASE_ID)).thenReturn(sjpCase(singletonList(decision)));
        when(sjpDecisionResultsSource.getDecisionHearing(any(), any())).thenReturn(Optional.empty());
        when(sjpDecisionResultsSource.getDecisionHearing(QUERY, decision.id())).thenReturn(Optional.of(caseDecisionHearing(decision.id(), DAY_1)));
        when(sjpPleaAndVerdictMapper.getPleasAndVerdicts(any())).thenThrow(new IllegalStateException("Reference data unavailable"));

        assertThat(getDecisions(SJP_CASE, IN_SCOPE_APPLICATIONS), is(SjpDecisions.none()));
    }

    private List<SjpDecisionHearing> getDecisionHearings(final ProsecutionCase prosecutionCase, final List<CourtApplication> applications) {
        return getDecisions(prosecutionCase, applications).hearings();
    }

    private SjpDecisions getDecisions(final ProsecutionCase prosecutionCase, final List<CourtApplication> applications) {
        return sjpDecisionService.getDecisions(QUERY, CASE_ID, prosecutionCase, applications, IN_SCOPE_TYPE_IDS);
    }

    private static SjpCase sjpCase(final List<SjpCaseDecision> decisions) {
        return new SjpCase(decisions, emptyList());
    }

    private static SjpDecisionHearing caseDecisionHearing(final UUID decisionId, final ZonedDateTime sharedTime) {
        return new SjpDecisionHearing(Hearing.hearing()
                .withId(decisionId)
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().withId(CASE_ID).build()))
                .build(), sharedTime);
    }

    private static ProsecutionCase prosecutionCase(final InitiationCode initiationCode) {
        return ProsecutionCase.prosecutionCase()
                .withId(CASE_ID)
                .withInitiationCode(initiationCode)
                .withDefendants(singletonList(Defendant.defendant()
                        .withId(DEFENDANT_ID)
                        .withOffences(singletonList(Offence.offence().withId(OFFENCE_ID).build()))
                        .build()))
                .build();
    }

    private static CourtApplication application(final UUID typeId) {
        return CourtApplication.courtApplication()
                .withId(UUID.randomUUID())
                .withType(CourtApplicationType.courtApplicationType().withId(typeId).build())
                .build();
    }
}
