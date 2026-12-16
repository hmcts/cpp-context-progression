package uk.gov.moj.cpp.progression.query.view.service;

import java.time.ZonedDateTime;
import java.util.UUID;

/**
 * An SJP case decision (from {@code sjp.query.case}), with the session it was made in. Decisions on an application are
 * not included.
 *
 * <p>SJP publishes a case decision's results under the decision {@code id}. A case decision made in the session that
 * granted a reopening or statutory declaration is published under the {@code sessionId} instead, so CAAG looks up both.
 *
 * @param sessionId null if SJP did not send the decision's session
 */
public record SjpCaseDecision(UUID id, UUID sessionId, ZonedDateTime savedAt) {
}
