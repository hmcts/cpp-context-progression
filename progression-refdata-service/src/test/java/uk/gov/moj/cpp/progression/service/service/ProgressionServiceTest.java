package uk.gov.moj.cpp.progression.service.service;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.utils.LogCapture;

import java.util.Optional;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class ProgressionServiceTest {

    private static final String APPLICANT_EMAIL = "applicant@test.com";

    @Mock
    private Requester requester;

    @InjectMocks
    private ProgressionService progressionService;

    @Test
    public void shouldGetApplicationWithoutLoggingTheApplicantEmail() {
        final UUID applicationId = randomUUID();
        final JsonObject payload = createObjectBuilder()
                .add("courtApplication", createObjectBuilder()
                        .add("id", applicationId.toString())
                        .add("applicant", createObjectBuilder()
                                .add("personDetails", createObjectBuilder()
                                        .add("contact", createObjectBuilder().add("primaryEmail", APPLICANT_EMAIL)))))
                .build();
        final JsonEnvelope query = envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("progression.command"), createObjectBuilder().build());
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenReturn(Envelope.envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("progression.query.application"), payload));

        final Optional<JsonObject> application;
        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            application = progressionService.getApplication(applicationId, query);
            logged = logCapture.output();
        }

        assertThat(application, is(Optional.of(payload)));
        assertThat(logged, containsString("Got application - " + applicationId));
        assertThat(logged, not(containsString(APPLICANT_EMAIL)));
    }
}
