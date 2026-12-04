package uk.gov.moj.cpp.progression.query.view.service;

import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;

/**
 * An offence's current plea and verdict in SJP, in the core-domain form CAAG shows (CHD-3311).
 *
 * @param plea    {@code null} if SJP has no plea for the offence
 * @param verdict {@code null} if SJP has no conviction for the offence
 */
public record SjpPleaAndVerdict(Plea plea, Verdict verdict) {
}
