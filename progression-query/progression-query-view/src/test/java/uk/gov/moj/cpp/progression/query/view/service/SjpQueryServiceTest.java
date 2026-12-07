package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUIDAndName;
import static uk.gov.moj.cpp.progression.query.view.service.SjpQueryService.SJP_QUERY_CASE;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCase;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpCaseDecision;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpOffence;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SjpQueryServiceTest {

    private static final UUID CASE_ID = UUID.randomUUID();
    private static final JsonEnvelope QUERY = envelopeFrom(metadataWithRandomUUIDAndName(), createObjectBuilder().build());
    private static final String DAY_1 = "2026-01-01T10:00:00.000Z";
    private static final String DAY_2 = "2026-02-01T10:00:00.000Z";
    private static final String DAY_3 = "2026-03-01T10:00:00.000Z";

    @Mock
    private Requester requester;

    @InjectMocks
    private SjpQueryService sjpQueryService;

    @Captor
    private ArgumentCaptor<JsonEnvelope> request;

    @Test
    void shouldRequestCaseAsAdminAndReturnTheDecisionsWithTheirSessionsLeavingOutApplicationDecisions() {
        final UUID decisionId = UUID.randomUUID();
        final UUID setAsideId = UUID.randomUUID();
        final UUID reDecisionId = UUID.randomUUID();
        final UUID firstSessionId = UUID.randomUUID();
        final UUID secondSessionId = UUID.randomUUID();
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("caseDecisions", createArrayBuilder()
                        .add(decision(decisionId, firstSessionId, DAY_1))
                        .add(decision(setAsideId, secondSessionId, DAY_2)
                                .add("applicationDecision", createObjectBuilder().add("granted", true)))
                        .add(decision(reDecisionId, secondSessionId, DAY_3)
                                .addNull("applicationDecision")))
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(asList(
                new SjpCaseDecision(reDecisionId, secondSessionId, ZonedDateTime.parse(DAY_3)),
                new SjpCaseDecision(decisionId, firstSessionId, ZonedDateTime.parse(DAY_1)))));
        assertThat(request.getValue().metadata().name(), is(SJP_QUERY_CASE));
        assertThat(request.getValue().payloadAsJsonObject().getString("caseId"), is(CASE_ID.toString()));
    }

    @Test
    void shouldReturnDecisionsNewestFirstWhateverOrderSjpReturnsThemIn() {
        final UUID adjournment = UUID.randomUUID();
        final UUID finalDecision = UUID.randomUUID();
        final UUID earlierAdjournment = UUID.randomUUID();
        final UUID sessionId = UUID.randomUUID();
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("caseDecisions", createArrayBuilder()
                        .add(decision(adjournment, sessionId, DAY_2))
                        .add(decision(finalDecision, sessionId, DAY_3))
                        .add(decision(earlierAdjournment, sessionId, DAY_1)))
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions().stream().map(SjpCaseDecision::id).toList(),
                is(asList(finalDecision, adjournment, earlierAdjournment)));
    }

    @Test
    void shouldLeaveSessionIdEmptyWhenSjpSendsNoSession() {
        final UUID decisionId = UUID.randomUUID();
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("caseDecisions", createArrayBuilder()
                        .add(createObjectBuilder().add("id", decisionId.toString()).add("savedAt", DAY_1))
                        .add(createObjectBuilder().add("id", decisionId.toString()).add("savedAt", DAY_2)
                                .add("session", createObjectBuilder().add("courtHouseCode", "B01LY00"))))
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(asList(
                new SjpCaseDecision(decisionId, null, ZonedDateTime.parse(DAY_2)),
                new SjpCaseDecision(decisionId, null, ZonedDateTime.parse(DAY_1)))));
    }

    @Test
    void shouldReturnNoDecisionsWhenTheCaseHasOnlyApplicationDecisions() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("caseDecisions", createArrayBuilder()
                        .add(decision(UUID.randomUUID(), UUID.randomUUID(), DAY_1)
                                .add("applicationDecision", createObjectBuilder().add("granted", true))))
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(emptyList()));
    }

    @Test
    void shouldReturnNoDecisionsWhenSjpHasNoCase() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(envelopeFrom(metadataWithRandomUUIDAndName(), JsonValue.NULL));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(emptyList()));
    }

    @Test
    void shouldReturnNoDecisionsWhenCaseHasNone() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder().add("id", CASE_ID.toString()).build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(emptyList()));
    }

    @Test
    void shouldReturnNoDecisionsWhenCaseDecisionsIsEmpty() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("caseDecisions", createArrayBuilder())
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).decisions(), is(emptyList()));
    }

    @Test
    void shouldReturnTheOffencesCurrentPleasAndConvictions() {
        final UUID pleadedAndConvicted = UUID.randomUUID();
        final UUID noPleaOrConviction = UUID.randomUUID();
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder()
                .add("id", CASE_ID.toString())
                .add("defendant", createObjectBuilder()
                        .add("offences", createArrayBuilder()
                                .add(createObjectBuilder()
                                        .add("id", pleadedAndConvicted.toString())
                                        .add("plea", "GUILTY")
                                        .add("pleaDate", DAY_1)
                                        .add("conviction", "PROVED_SJP")
                                        .add("convictionDate", "2026-02-01"))
                                .add(createObjectBuilder()
                                        .add("id", noPleaOrConviction.toString())
                                        .addNull("plea")
                                        .addNull("conviction"))))
                .build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID), is(new SjpCase(emptyList(), asList(
                new SjpOffence(pleadedAndConvicted, "GUILTY", ZonedDateTime.parse(DAY_1), "PROVED_SJP", LocalDate.of(2026, 2, 1)),
                new SjpOffence(noPleaOrConviction, null, null, null, null)))));
    }

    @Test
    void shouldReturnNoOffencesWhenSjpSendsNoDefendant() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(response(createObjectBuilder().add("id", CASE_ID.toString()).build()));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID).offences(), is(emptyList()));
    }

    @Test
    void shouldReturnAnEmptyCaseWhenSjpHasNoCase() {
        when(requester.requestAsAdmin(request.capture())).thenReturn(envelopeFrom(metadataWithRandomUUIDAndName(), JsonValue.NULL));

        assertThat(sjpQueryService.getCase(QUERY, CASE_ID), is(SjpCase.empty()));
    }

    private static JsonObjectBuilder decision(final UUID id, final UUID sessionId, final String savedAt) {
        return createObjectBuilder()
                .add("id", id.toString())
                .add("session", createObjectBuilder().add("sessionId", sessionId.toString()))
                .add("savedAt", savedAt);
    }

    private static JsonEnvelope response(final JsonObject payload) {
        return envelopeFrom(metadataWithRandomUUIDAndName(), payload);
    }
}
