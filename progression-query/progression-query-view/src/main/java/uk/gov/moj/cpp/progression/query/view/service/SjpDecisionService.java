package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCase;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCaseDecision;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisionHearing;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisions;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gets the SJP decisions to show on Case at a Glance for a case created from SJP (CHD-3300 / CHD-3311): the published
 * results of all the case's SJP decisions, except decisions on an application (for example a set-aside).
 *
 * <p>SJP publishes a case decision under its decision id, or under the session id when the decision was made in the
 * session that granted a reopening or statutory declaration. Results is asked for every decision id and session id of
 * the case, and the hearings it has stored are returned.
 *
 * <p>The pleas and verdicts published with the decisions go out of date: SJP clears every offence's plea and conviction
 * when it grants a reopening or statutory declaration, and the decision made in that session is published without them.
 * So the offences' current pleas and verdicts are read from SJP too, to show what the SJP case page shows.
 *
 * <p>Never fails the CAAG page: if SJP, Results or reference data is unavailable, it logs and returns no decisions.
 */
public class SjpDecisionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(SjpDecisionService.class);

    @Inject
    private SjpQueryService sjpQueryService;

    @Inject
    private SjpDecisionResultsSource sjpDecisionResultsSource;

    @Inject
    private SjpPleaAndVerdictMapper sjpPleaAndVerdictMapper;

    /**
     * @param prosecutionCase           the case, for its initiation code and defendants
     * @param inScopeApplicationTypeIds the application types that bring the decisions onto CAAG (see {@link SjpDecisionScope})
     * @return the published results of the case's SJP decisions, newest decision first, so that CAAG shows the most
     * recent results first like the results of court hearings, with the offences' current pleas and verdicts in SJP;
     * none if the case is out of scope, SJP has no decision, Results has no stored results for the case, or SJP,
     * Results or reference data fails.
     */
    public SjpDecisions getDecisions(final JsonEnvelope envelope, final UUID caseId,
                                     final ProsecutionCase prosecutionCase,
                                     final List<CourtApplication> linkedApplications,
                                     final Set<UUID> inScopeApplicationTypeIds) {
        if (!SjpDecisionScope.isInScope(prosecutionCase.getInitiationCode(), linkedApplications, inScopeApplicationTypeIds)) {
            return SjpDecisions.none();
        }
        try {
            final SjpCase sjpCase = sjpQueryService.getCase(envelope, caseId);
            final List<SjpDecisionHearing> hearings = getDecisionHearings(envelope, caseId, prosecutionCase, sjpCase.decisions());
            if (hearings.isEmpty()) {
                return SjpDecisions.none();
            }
            return new SjpDecisions(hearings, sjpPleaAndVerdictMapper.getPleasAndVerdicts(sjpCase.offences()));
        } catch (final RuntimeException e) {
            LOGGER.warn("Unable to get the SJP decisions for case {}; CAAG is returned without them", caseId, e);
            return SjpDecisions.none();
        }
    }

    private List<SjpDecisionHearing> getDecisionHearings(final JsonEnvelope envelope, final UUID caseId,
                                                         final ProsecutionCase prosecutionCase,
                                                         final List<SjpCaseDecision> decisions) {
        final Set<UUID> hearingIds = getHearingIds(decisions);
        if (hearingIds.isEmpty()) {
            LOGGER.info("No SJP decision to show on CAAG for case {}", caseId);
            return emptyList();
        }
        return hearingIds.stream()
                .map(hearingId -> sjpDecisionResultsSource.getDecisionHearing(envelope, hearingId))
                .flatMap(Optional::stream)
                .map(decisionHearing -> new SjpDecisionHearing(
                        SjpApplicationFlowHearing.toCaseHearing(decisionHearing.hearing(), caseId, prosecutionCase.getDefendants()),
                        decisionHearing.sharedTime()))
                .filter(decisionHearing -> isForCase(decisionHearing.hearing(), caseId))
                .toList();
    }

    /**
     * The ids SJP may have published the case's decisions under, newest decision first: each decision's id and session id.
     */
    private static Set<UUID> getHearingIds(final List<SjpCaseDecision> decisions) {
        final Set<UUID> hearingIds = new LinkedHashSet<>();
        decisions.forEach(decision -> {
            hearingIds.add(decision.id());
            if (Objects.nonNull(decision.sessionId())) {
                hearingIds.add(decision.sessionId());
            }
        });
        return hearingIds;
    }

    /**
     * A session hearing can hold another case's results, or only an application's results (for example a refused
     * application), so only hearings with this case's results are kept.
     */
    private static boolean isForCase(final Hearing hearing, final UUID caseId) {
        return isNotEmpty(hearing.getProsecutionCases())
                && hearing.getProsecutionCases().stream().anyMatch(prosecutionCase -> caseId.equals(prosecutionCase.getId()));
    }
}
