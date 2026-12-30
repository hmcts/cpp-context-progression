package uk.gov.moj.cpp.progression.service;

import static com.jayway.jsonassert.JsonAssert.with;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.progression.material.client.MaterialUrlGenerator;
import uk.gov.moj.cpp.progression.utils.LogCapture;

import java.util.Optional;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class NotificationNotifyServiceTest {

    @Mock
    private Sender sender;

    @Mock
    private MaterialUrlGenerator materialUrlGenerator;

    @InjectMocks
    private NotificationNotifyService notificationNotifyService;

    @Test
    public void shouldSendLetterNotification() {
        final String letterUrl = "http://the.letter.url";
        final String clientId = randomUUID().toString();
        final UUID notificationId = randomUUID();
        final UUID materialId = randomUUID();
        final UUID caseId = randomUUID();

        final JsonEnvelope event = envelopeFrom(
                metadataWithRandomUUID("progression.event.print-requested")
                        .withClientCorrelationId(clientId),
                createObjectBuilder()
                        .add("materialId", materialId.toString())
                        .add("notificationId", notificationId.toString())
                        .add("caseId", caseId.toString())
                        .build());

        when(materialUrlGenerator.pdfFileStreamUrlFor(materialId)).thenReturn(letterUrl);

        notificationNotifyService.sendLetterNotification(event, notificationId, materialId, true);

        final ArgumentCaptor<Envelope> captor = ArgumentCaptor.forClass(Envelope.class);
        verify(sender).sendAsAdmin(captor.capture());

        final Envelope<?> printCommandEnvelope = captor.getValue();

        final Metadata metadata = printCommandEnvelope.metadata();

        assertThat(metadata.name(), is("notificationnotify.send-letter-notification"));

        final Optional<String> clientCorrelationId = metadata.clientCorrelationId();

        if (clientCorrelationId.isPresent()) {
            assertThat(clientCorrelationId.get(), is(clientId));
        } else {
            fail();
        }

        final JsonObject payload = (JsonObject) printCommandEnvelope.payload();

        with(payload.toString())
                .assertThat("notificationId", is(notificationId.toString()))
                .assertThat("letterUrl", is(letterUrl))
                .assertThat("postage", is("first"));
    }

    @Test
    public void shouldSendEmailNotificationWithoutLoggingEmailOrPersonalisation() {
        final UUID notificationId = randomUUID();
        final UUID templateId = randomUUID();
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("progression.event.email-requested"), createObjectBuilder().build());
        final JsonObject emailNotification = createObjectBuilder()
                .add("notificationId", notificationId.toString())
                .add("templateId", templateId.toString())
                .add("sendToAddress", "recipient@test.com")
                .add("personalisation", createObjectBuilder().add("defendantName", "Fred Smith"))
                .build();

        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            notificationNotifyService.sendEmailNotification(event, emailNotification);
            logged = logCapture.output();
        }

        final Envelope<?> command = verifyEmailCommandSent();
        assertThat(command.payload(), is(emailNotification));
        assertThat(logged, containsString(notificationId.toString()));
        assertThat(logged, containsString(templateId.toString()));
        assertThat(logged, not(containsString("recipient@test.com")));
        assertThat(logged, not(containsString("Fred Smith")));
    }

    @Test
    public void shouldSendEmailNotificationForUrnWithoutLoggingEmailOrUrn() {
        final UUID notificationId = randomUUID();
        final String templateId = randomUUID().toString();
        final Metadata metadata = metadataWithRandomUUID("progression.event.notification-sent-for-defendant-document").build();

        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            notificationNotifyService.sendEmailNotification(metadata, "TVL12345", "recipient@test.com", notificationId, templateId, Optional.empty());
            logged = logCapture.output();
        }

        with(verifyEmailCommandSent().payload().toString())
                .assertThat("notificationId", is(notificationId.toString()))
                .assertThat("sendToAddress", is("recipient@test.com"))
                .assertThat("personalisation.URN", is("TVL12345"));
        assertThat(logged, containsString(notificationId.toString()));
        assertThat(logged, containsString(templateId));
        assertThat(logged, not(containsString("recipient@test.com")));
        assertThat(logged, not(containsString("TVL12345")));
    }

    private Envelope<?> verifyEmailCommandSent() {
        final ArgumentCaptor<Envelope> captor = ArgumentCaptor.forClass(Envelope.class);
        verify(sender).sendAsAdmin(captor.capture());
        assertThat(captor.getValue().metadata().name(), is("notificationnotify.send-email-notification"));
        return captor.getValue();
    }
}
