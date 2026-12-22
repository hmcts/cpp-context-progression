package uk.gov.moj.cpp.progression.processor.summons;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphabetic;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.core.courts.notification.EmailChannel.emailChannel;
import static uk.gov.justice.core.courts.summons.SummonsDocument.summonsDocument;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.notification.EmailChannel;
import uk.gov.justice.core.courts.summons.SummonsDocument;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.core.random.RandomGenerator;
import uk.gov.moj.cpp.progression.helper.HearingNotificationHelper;
import uk.gov.moj.cpp.progression.service.DocumentGeneratorService;
import uk.gov.moj.cpp.progression.service.ProgressionService;
import uk.gov.moj.cpp.progression.service.SystemIdMapperService;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class PublishSummonsDocumentServiceTest {

    @Mock
    private JsonEnvelope jsonEnvelope;

    @Mock
    private DocumentGeneratorService documentGeneratorService;

    @Mock
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Mock
    private ProgressionService progressionService;

    @Mock
    private CourtDocumentObjectService courtDocumentObjectService;

    @Mock
    private Sender sender;

    @Mock
    private SummonsDocument summonsDocumentContent;

    @Mock
    private JsonObject summonsDocumentContentAsJsonObject;

    @Mock
    private CourtDocument courtDocument;

    @Mock
    private SystemIdMapperService systemIdMapperService;

    @Mock
    private HearingNotificationHelper hearingNotificationHelper;

    @InjectMocks
    private PublishSummonsDocumentService publishSummonsDocumentService;

    @BeforeEach
    public void setup() {
        lenient().when(objectToJsonObjectConverter.convert(summonsDocumentContent)).thenReturn(summonsDocumentContentAsJsonObject);
    }

    @Test
    public void generateCaseSummonsCourtDocument() {

        final UUID defendantId =  randomUUID();
        final UUID caseId =  randomUUID();
        final String templateName = randomAlphabetic(10);
        final Boolean sendForRemotePrinting = RandomGenerator.BOOLEAN.next();
        final UUID materialId = randomUUID();
        final EmailChannel emailChannel = emailChannel().build();

        when(courtDocumentObjectService.buildCaseSummonsCourtDocument(caseId, defendantId, materialId, jsonEnvelope)).thenReturn(courtDocument);

        publishSummonsDocumentService.generateCaseSummonsCourtDocument(jsonEnvelope, defendantId, caseId, summonsDocumentContent, templateName, sendForRemotePrinting, emailChannel, materialId);

        verify(documentGeneratorService).generateSummonsDocument(jsonEnvelope, summonsDocumentContentAsJsonObject, templateName, sender, caseId, null, sendForRemotePrinting, emailChannel, materialId);
        verify(progressionService).createCourtDocument(jsonEnvelope, singletonList(courtDocument));
        verify(courtDocumentObjectService).buildCaseSummonsCourtDocument(caseId, defendantId, materialId, jsonEnvelope);
        verify(systemIdMapperService).mapMaterialIdToDocumentId(courtDocument.getCourtDocumentId(), materialId);
    }

    @Test
    public void generateApplicationSummonsCourtDocument() {
        final UUID applicationId =  randomUUID();
        final String templateName = randomAlphabetic(10);
        final String documentName = "Defendant Summons - by Post";
        final Boolean sendForRemotePrinting = RandomGenerator.BOOLEAN.next();
        final UUID materialId = randomUUID();
        final EmailChannel emailChannel = emailChannel().build();

        when(courtDocumentObjectService.buildApplicationCourtDocument(applicationId, materialId, documentName, jsonEnvelope)).thenReturn(courtDocument);

        publishSummonsDocumentService.generateApplicationSummonsCourtDocument(jsonEnvelope, applicationId, summonsDocumentContent, templateName, documentName, sendForRemotePrinting, emailChannel, materialId);

        verify(documentGeneratorService).generateSummonsDocument(jsonEnvelope, summonsDocumentContentAsJsonObject, templateName, sender, null, applicationId, sendForRemotePrinting, emailChannel, materialId);
        verify(progressionService).createCourtDocument(jsonEnvelope, singletonList(courtDocument));
        verify(courtDocumentObjectService).buildApplicationCourtDocument(applicationId, materialId, documentName, jsonEnvelope);
        verify(systemIdMapperService).mapMaterialIdToDocumentId(courtDocument.getCourtDocumentId(), materialId);
    }

    @Test
    public void shouldRenderEachElectronicNotificationsCopyOfTheSummonsWithItsOwnMaterial() {
        final JsonEnvelope summonsEvent = envelopeFrom(metadataWithRandomUUID("progression.event.summons-data-prepared"), createObjectBuilder().build());
        final UUID firstCaseId = randomUUID();
        final UUID secondCaseId = randomUUID();
        final String templateName = "BreachSummons";
        final String documentName = "Defendant Summons - by Email";
        final SummonsDocument summonsDocumentContent = summonsDocument().build();
        final JsonObject summonsDocumentContentAsJsonObject = createObjectBuilder().add("summons", "content").build();
        when(objectToJsonObjectConverter.convert(summonsDocumentContent)).thenReturn(summonsDocumentContentAsJsonObject);

        publishSummonsDocumentService.storeElectronicNotificationCopies(summonsEvent, List.of(firstCaseId, secondCaseId), summonsDocumentContent, templateName, documentName);

        final ArgumentCaptor<UUID> materialIds = ArgumentCaptor.forClass(UUID.class);
        verify(documentGeneratorService, times(2)).generateNonNowDocument(eq(summonsEvent), eq(summonsDocumentContentAsJsonObject), eq(templateName), materialIds.capture(), eq(documentName));
        assertThat(Set.copyOf(materialIds.getAllValues()), hasSize(2));
        verify(hearingNotificationHelper).addCourtDocument(summonsEvent, firstCaseId, materialIds.getAllValues().get(0), documentName);
        verify(hearingNotificationHelper).addCourtDocument(summonsEvent, secondCaseId, materialIds.getAllValues().get(1), documentName);
        verify(documentGeneratorService, never()).generateSummonsDocument(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any());
        verifyNoInteractions(progressionService, systemIdMapperService);
    }

    @Test
    public void shouldNotRenderElectronicNotificationsCopyWhenThereIsNoLinkedCase() {
        final JsonEnvelope summonsEvent = envelopeFrom(metadataWithRandomUUID("progression.event.summons-data-prepared"), createObjectBuilder().build());

        publishSummonsDocumentService.storeElectronicNotificationCopies(summonsEvent, List.of(), summonsDocument().build(), "BreachSummons", "Defendant Summons - by Email");

        verifyNoInteractions(documentGeneratorService, hearingNotificationHelper);
    }
}
