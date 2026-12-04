package uk.gov.moj.cpp.progression.query.view;

import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;

import uk.gov.moj.cpp.progression.query.view.service.SjpPleaAndVerdict;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The SJP decisions among a case's CAAG hearings (CHD-3311), and the offences' current pleas and verdicts in SJP.
 *
 * @param hearingIds       the ids of the hearings that hold SJP decisions' results
 * @param pleasAndVerdicts each offence's current plea and verdict in SJP, by offence id
 */
public record SjpCaagDecisions(Set<UUID> hearingIds, Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts) {

    public static SjpCaagDecisions none() {
        return new SjpCaagDecisions(emptySet(), emptyMap());
    }
}
