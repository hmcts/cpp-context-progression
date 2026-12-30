package uk.gov.moj.cpp.progression.processor.summons;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Objects.isNull;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;

import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.notification.EmailChannel;
import uk.gov.justice.core.courts.summons.SummonsDocument;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.helper.HearingNotificationHelper;
import uk.gov.moj.cpp.progression.service.DocumentGeneratorService;
import uk.gov.moj.cpp.progression.service.ProgressionService;
import uk.gov.moj.cpp.progression.service.SystemIdMapperService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PublishSummonsDocumentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PublishSummonsDocumentService.class);

    @Inject
    private DocumentGeneratorService documentGeneratorService;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Inject
    private ProgressionService progressionService;

    @Inject
    private CourtDocumentObjectService courtDocumentObjectService;

    @Inject
    private SystemIdMapperService systemIdMapperService;

    @Inject
    private HearingNotificationHelper hearingNotificationHelper;

    @ServiceComponent(EVENT_PROCESSOR)
    @Inject
    private Sender sender;

    public void generateCaseSummonsCourtDocument(final JsonEnvelope jsonEnvelope,
                                                 final UUID defendantId,
                                                 final UUID caseId,
                                                 final SummonsDocument summonsDocumentContent,
                                                 final String templateName,
                                                 final boolean sendForRemotePrinting,
                                                 final EmailChannel emailChannel,
                                                 final UUID materialId) {
        LOGGER.info("Generating '{}' summons for defendant '{}' for case '{}' and sendForRemotePrinting status is '{}'", templateName, defendantId, caseId, sendForRemotePrinting);
        logEmailNotificationStatusForCaseSummons(emailChannel, defendantId);
        generateSummonsDocument(jsonEnvelope, caseId, null, summonsDocumentContent, templateName, sendForRemotePrinting, emailChannel, materialId, emptyList());

        final CourtDocument courtDocument = courtDocumentObjectService.buildCaseSummonsCourtDocument(caseId, defendantId, materialId, jsonEnvelope);
        progressionService.createCourtDocument(jsonEnvelope, singletonList(courtDocument));

        mapMaterialIdToDocumentId(courtDocument.getCourtDocumentId(), materialId);
    }

    /**
     * Generates the application summons and stores it in the application material. When
     * {@code electronicNotificationCaseIds} is not empty, the same document is also stored in the
     * Electronic Notifications of each of those cases, each copy under its own material id (the view
     * store maps one material to one court document). The summons is rendered once and all materials
     * are uploaded in one transaction; the copies send no email or letter.
     */
    public void generateApplicationSummonsCourtDocument(final JsonEnvelope jsonEnvelope,
                                                        final UUID applicationId,
                                                        final SummonsDocument summonsDocumentContent,
                                                        final String templateName,
                                                        final String documentName,
                                                        final boolean sendForRemotePrinting,
                                                        final EmailChannel emailChannel,
                                                        final UUID materialId,
                                                        final List<UUID> electronicNotificationCaseIds) {
        LOGGER.info("Generating '{}' summons for subject for application '{}' and sendForRemotePrinting status is '{}'", templateName, applicationId, sendForRemotePrinting);
        logEmailNotificationStatusForApplicationSummons(emailChannel, applicationId);
        final Map<UUID, UUID> copyMaterialIdsByCase = new LinkedHashMap<>();
        electronicNotificationCaseIds.forEach(caseId -> copyMaterialIdsByCase.put(caseId, randomUUID()));

        generateSummonsDocument(jsonEnvelope, null, applicationId, summonsDocumentContent, templateName, sendForRemotePrinting, emailChannel, materialId,
                new ArrayList<>(copyMaterialIdsByCase.values()));

        final CourtDocument courtDocument = courtDocumentObjectService.buildApplicationCourtDocument(applicationId, materialId, documentName, jsonEnvelope);
        progressionService.createCourtDocument(jsonEnvelope, singletonList(courtDocument));

        mapMaterialIdToDocumentId(courtDocument.getCourtDocumentId(), materialId);

        copyMaterialIdsByCase.forEach((caseId, copyMaterialId) -> {
            LOGGER.info("Storing Electronic Notifications copy of summons as material '{}' on case '{}'", copyMaterialId, caseId);
            hearingNotificationHelper.addCourtDocument(jsonEnvelope, caseId, copyMaterialId, documentName);
        });
    }

    private void generateSummonsDocument(final JsonEnvelope jsonEnvelope,
                                         final UUID caseId,
                                         final UUID applicationId,
                                         final SummonsDocument summonsDocumentContent,
                                         final String templateName,
                                         final boolean sendForRemotePrinting,
                                         final EmailChannel emailChannel,
                                         final UUID materialId,
                                         final List<UUID> copyMaterialIds) {
        documentGeneratorService.generateDocumentWithCopies(jsonEnvelope,
                objectToJsonObjectConverter.convert(summonsDocumentContent),
                templateName,
                sender,
                caseId,
                applicationId,
                sendForRemotePrinting,
                emailChannel,
                materialId,
                copyMaterialIds);
    }

    private void logEmailNotificationStatusForCaseSummons(final EmailChannel emailChannel, final UUID defendantId) {
        if (isNull(emailChannel)) {
            LOGGER.info("Not generating email notification for defendant '{}'", defendantId);
            return;
        }
        if (isNull(emailChannel.getMaterialUrl())) {
            LOGGER.info("Generating email notification for defendant '{}' without attachment", defendantId);
            return;
        }
        LOGGER.info("Generating email notification for defendant '{}' with attachment", defendantId);
    }

    private void logEmailNotificationStatusForApplicationSummons(final EmailChannel emailChannel, final UUID applicationId) {
        if (isNull(emailChannel)) {
            LOGGER.info("Not generating email notification for application '{}'", applicationId);
            return;
        }
        if (isNull(emailChannel.getMaterialUrl())) {
            LOGGER.info("Generating email notification for application '{}' without attachment", applicationId);
            return;
        }
        LOGGER.info("Generating email notification for application '{}' with attachment", applicationId);
    }

    private void mapMaterialIdToDocumentId(final UUID documentId, final UUID materialId) {
        systemIdMapperService.mapMaterialIdToDocumentId(documentId, materialId);
    }
}
