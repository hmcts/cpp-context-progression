package uk.gov.moj.cpp.progression.query.api;

import static uk.gov.justice.services.core.annotation.Component.QUERY_API;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.query.HearingDefendantPrisonQueryView;

import javax.inject.Inject;

@ServiceComponent(QUERY_API)
public class HearingDefendantPrisonQueryApi {

    @Inject
    private Requester requester;

    @Inject
    private HearingMasterDefendantsLoader hearingMasterDefendantsLoader;

    @Inject
    private HearingDefendantPrisonQueryView hearingDefendantPrisonQueryView;

    @Handles("progression.query.hearing-defendant-prisons")
    public JsonEnvelope getHearingDefendantPrisons(final JsonEnvelope query) {
        return hearingDefendantPrisonQueryView.getHearingDefendantPrisons(query, hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query));
    }
}
