package uk.gov.moj.cpp.progression.query.api;

import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.UUID;

import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HearingMasterDefendantsLoaderTest {

    private static final String HEARING_ID = randomUUID().toString();
    private static final String USER_ID = randomUUID().toString();

    @Mock
    private Requester requester;

    @InjectMocks
    private HearingMasterDefendantsLoader hearingMasterDefendantsLoader;

    @Captor
    private ArgumentCaptor<JsonEnvelope> requestCaptor;

    private final JsonEnvelope query = envelopeFrom(
            metadataBuilder().withId(randomUUID()).withName("progression.query.hearing-defendant-custodial-establishments").withUserId(USER_ID),
            createObjectBuilder().add("hearingId", HEARING_ID));

    @Test
    void shouldCollectCaseAndApplicationDefendantsWithoutDuplicates() {
        final UUID first = randomUUID();
        final UUID second = randomUUID();
        final UUID subject = randomUUID();
        final UUID applicant = randomUUID();
        final UUID respondent = randomUUID();
        givenHearingResponse(createObjectBuilder().add("hearing", createObjectBuilder()
                .add("prosecutionCases", createArrayBuilder()
                        .add(createObjectBuilder().add("defendants", createArrayBuilder().add(defendant(first)).add(defendant(second))))
                        .add(createObjectBuilder().add("defendants", createArrayBuilder().add(defendant(first)))))
                .add("courtApplications", createArrayBuilder()
                        .add(createObjectBuilder()
                                .add("subject", party(subject))
                                .add("applicant", party(applicant))
                                .add("respondents", createArrayBuilder()
                                        .add(party(respondent))
                                        .add(party(second))
                                        .add(createObjectBuilder().add("prosecutingAuthority", createObjectBuilder())))))));

        assertThat(hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query), contains(first, second, subject, applicant, respondent));
    }

    @Test
    void shouldAskTheHearingContextAsTheUserOfTheQuery() {
        givenHearingResponse(createObjectBuilder());

        hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query);

        verify(requester).request(requestCaptor.capture());
        final JsonEnvelope request = requestCaptor.getValue();
        assertThat(request.metadata().name(), is("hearing.get.hearing"));
        assertThat(request.metadata().userId().orElseThrow(), is(USER_ID));
        assertThat(request.payloadAsJsonObject().getString("hearingId"), is(HEARING_ID));
    }

    @Test
    void shouldReturnNothingWhenTheHearingIsNotKnown() {
        givenHearingResponse(createObjectBuilder());

        assertThat(hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query), is(empty()));
    }

    @Test
    void shouldReturnNothingWhenTheHearingHasNoCasesOrApplications() {
        givenHearingResponse(createObjectBuilder().add("hearing", createObjectBuilder().add("id", HEARING_ID)));

        assertThat(hearingMasterDefendantsLoader.getMasterDefendantIds(requester, query), is(empty()));
    }

    private void givenHearingResponse(final JsonObjectBuilder payload) {
        when(requester.request(any(JsonEnvelope.class))).thenReturn(envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("hearing.get.hearing"), payload));
    }

    private static JsonObject defendant(final UUID masterDefendantId) {
        return createObjectBuilder().add("id", randomUUID().toString()).add("masterDefendantId", masterDefendantId.toString()).build();
    }

    private static JsonObject party(final UUID masterDefendantId) {
        return createObjectBuilder().add("masterDefendant", createObjectBuilder().add("masterDefendantId", masterDefendantId.toString())).build();
    }
}
