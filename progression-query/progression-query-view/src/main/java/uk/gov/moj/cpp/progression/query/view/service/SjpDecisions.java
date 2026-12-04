package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The SJP decisions CAAG shows for a case (CHD-3311).
 *
 * @param hearings          the published results of the case's SJP decisions, newest decision first
 * @param pleasAndVerdicts  each offence's current plea and verdict in SJP, by offence id. CAAG shows these rather than
 *                          the pleas and verdicts published with the decisions, which go out of date when SJP grants a
 *                          reopening or statutory declaration.
 */
public record SjpDecisions(List<SjpDecisionHearing> hearings, Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts) {

    public static SjpDecisions none() {
        return new SjpDecisions(emptyList(), emptyMap());
    }
}
