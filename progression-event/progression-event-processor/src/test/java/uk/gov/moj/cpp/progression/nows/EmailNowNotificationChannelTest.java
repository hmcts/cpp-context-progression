package uk.gov.moj.cpp.progression.nows;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.utils.LogCapture;

import java.util.Map;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class EmailNowNotificationChannelTest {

    @Mock
    private JsonEnvelope event;

    @Mock
    private Sender sender;

    @Mock
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Mock
    private Enveloper enveloper;

    @Captor
    private ArgumentCaptor<JsonEnvelope> requestEnvelopes;

    @Captor
    private ArgumentCaptor<Object> requestPayloads;

    @InjectMocks
    private EmailNowNotificationChannel emailNowNotificationChannel;

    @Test
    public void testEmailNotify() {

        final JsonObject jsonObject = Mockito.mock(JsonObject.class);

        final JsonEnvelope jsonEnvelope = Mockito.mock(JsonEnvelope.class);

        when(objectToJsonObjectConverter.convert(requestPayloads.capture())).thenReturn(jsonObject);

        when(enveloper.withMetadataFrom(event, "notificationnotify.send-email-notification")).thenReturn(e -> jsonEnvelope);

        final UUID notificationId = randomUUID();
        final UUID templateId = randomUUID();
        final Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTemplateId(templateId);
        notification.setSendToAddress("recipient@test.com");
        notification.setReplyToAddress("replyto@test.com");
        notification.setPersonalisation(Map.of("defendantName", "Fred Smith"));

        final String logged;
        try (final LogCapture logCapture = LogCapture.start()) {
            emailNowNotificationChannel.notify(sender, event, notification);
            logged = logCapture.output();
        }

        verify(sender, times(1)).sendAsAdmin(requestEnvelopes.capture());
        assertThat(requestPayloads.getValue(), is(notification));
        assertThat(logged, containsString(notificationId.toString()));
        assertThat(logged, containsString(templateId.toString()));
        assertThat(logged, not(containsString("recipient@test.com")));
        assertThat(logged, not(containsString("replyto@test.com")));
        assertThat(logged, not(containsString("Fred Smith")));
    }
}