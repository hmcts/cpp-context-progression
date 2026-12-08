package uk.gov.moj.cpp.progression.query.view.service;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisionHearing;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.List;
import java.util.UUID;

/**
 * Where CAAG gets the published results of SJP decisions. Implemented today by {@link ResultsQueryService} (the payloads
 * cpp-context-results stores). The planned Results Store service (Option D in the CHD-3300 options paper) can replace it
 * here without changing the CAAG mapping.
 */
public interface SjpDecisionResultsSource {

    /**
     * @param hearingIds the ids SJP published the results under: decision ids and session ids
     * @return the published hearings, in the order of the ids, each once. Ids with no stored results are left out.
     */
    List<SjpDecisionHearing> getDecisionHearings(JsonEnvelope envelope, List<UUID> hearingIds);
}
