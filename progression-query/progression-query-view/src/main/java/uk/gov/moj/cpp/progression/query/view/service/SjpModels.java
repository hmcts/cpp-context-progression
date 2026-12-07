package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The values Case at a Glance uses to show SJP decisions (CHD-3311): what is read from SJP and results, and what is
 * passed on to the CAAG response.
 */
public final class SjpModels {

    private SjpModels() {
    }

    /**
     * What CAAG needs from an SJP case ({@code sjp.query.case}): its decisions and its offences' current pleas and
     * convictions.
     */
    public record SjpCase(List<SjpCaseDecision> decisions, List<SjpOffence> offences) {

        public static SjpCase empty() {
            return new SjpCase(emptyList(), emptyList());
        }
    }

    /**
     * An SJP case decision (from {@code sjp.query.case}), with the session it was made in. Decisions on an application
     * are not included.
     *
     * <p>SJP publishes a case decision's results under the decision {@code id}. A case decision made in the session that
     * granted a reopening or statutory declaration is published under the {@code sessionId} instead, so CAAG looks up
     * both.
     *
     * @param sessionId null if SJP did not send the decision's session
     */
    public record SjpCaseDecision(UUID id, UUID sessionId, ZonedDateTime savedAt) {
    }

    /**
     * An offence's current plea and conviction in SJP ({@code sjp.query.case}), as the SJP case page shows them.
     *
     * <p>SJP clears both when it grants a reopening or statutory declaration, and sets them again when a plea is entered
     * or a decision convicts. So, unlike the plea and verdict published with an earlier SJP decision, they are always up
     * to date.
     *
     * @param plea       SJP's plea type, for example {@code GUILTY}; {@code null} if the offence has no plea
     * @param conviction SJP's verdict type, for example {@code PROVED_SJP}; {@code null} if the offence has no conviction
     */
    public record SjpOffence(UUID id, String plea, ZonedDateTime pleaDate, String conviction, LocalDate convictionDate) {
    }

    /**
     * One SJP decision as SJP published it ({@code public.events.hearing.hearing-resulted}): the core-domain hearing,
     * with that decision's results only, and the time it was shared.
     */
    public record SjpDecisionHearing(Hearing hearing, ZonedDateTime sharedTime) {
    }

    /**
     * An offence's current plea and verdict in SJP, in the core-domain form CAAG shows.
     *
     * @param plea    {@code null} if SJP has no plea for the offence
     * @param verdict {@code null} if SJP has no conviction for the offence
     */
    public record SjpPleaAndVerdict(Plea plea, Verdict verdict) {
    }

    /**
     * The SJP decisions CAAG shows for a case.
     *
     * @param hearings         the published results of the case's SJP decisions, newest decision first
     * @param pleasAndVerdicts each offence's current plea and verdict in SJP, by offence id. CAAG shows these rather than
     *                         the pleas and verdicts published with the decisions, which go out of date when SJP grants a
     *                         reopening or statutory declaration.
     */
    public record SjpDecisions(List<SjpDecisionHearing> hearings, Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts) {

        public static SjpDecisions none() {
            return new SjpDecisions(emptyList(), emptyMap());
        }
    }

    /**
     * The SJP decisions among a case's CAAG hearings, and the offences' current pleas and verdicts in SJP.
     *
     * @param hearingIds       the ids of the hearings that hold SJP decisions' results
     * @param pleasAndVerdicts each offence's current plea and verdict in SJP, by offence id
     */
    public record SjpCaagDecisions(Set<UUID> hearingIds, Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts) {

        public static SjpCaagDecisions none() {
            return new SjpCaagDecisions(emptySet(), emptyMap());
        }
    }
}
