package uk.gov.moj.cpp.progression.query.api;

import static uk.gov.justice.services.core.annotation.Component.QUERY_API;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.query.DefendantCustodialEstablishmentQueryView;

import javax.inject.Inject;

@ServiceComponent(QUERY_API)
public class DefendantCustodialEstablishmentQueryApi {

    @Inject
    private Requester requester;

    @Inject
    private HearingMasterDefendantsLoader hearingMasterDefendantsLoader;

    @Inject
    private DefendantCustodialEstablishmentQueryView defendantCustodialEstablishmentQueryView;

    @Handles("progression.query.hearing-defendant-custodial-establishments")
    public JsonEnvelope getHearingDefendantCustodialEstablishments(final JsonEnvelope query) {
        return defendantCustodialEstablishmentQueryView.getHearingDefendantCustodialEstablishments(query, hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query));
    }
}
