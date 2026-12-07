package uk.gov.moj.cpp.progression.query.view.service;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpDecisionHearing;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.Optional;
import java.util.UUID;

/**
 * Where CAAG gets the published results of SJP decisions. Implemented today by {@link ResultsQueryService} (the payloads
 * cpp-context-results stores). The planned Results Store service (Option D in the CHD-3300 options paper) can replace it
 * here without changing the CAAG mapping.
 */
public interface SjpDecisionResultsSource {

    /**
     * @param hearingId the id SJP published the results under: a decision id or a session id
     * @return the published hearing, or empty if no results are stored under the id.
     */
    Optional<SjpDecisionHearing> getDecisionHearing(JsonEnvelope envelope, UUID hearingId);
}
