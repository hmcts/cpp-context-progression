package uk.gov.moj.cpp.progression.processor.summons;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Objects.nonNull;
import static java.util.Optional.empty;
import static java.util.Optional.ofNullable;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.joining;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.core.enveloper.Enveloper.envelop;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.ApplicantRole;
import uk.gov.justice.core.courts.BreachSummonsOutcomeNotificationRecorded;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtDocument;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.SummonsOutcome;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.helper.HearingNotificationHelper;
import uk.gov.moj.cpp.progression.service.DocumentGeneratorService;
import uk.gov.moj.cpp.progression.service.ProgressionService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;

/**
 * Requests and stores the record of a breach summons outcome email (SA/SR) sent to a Probation or
 * Prosecutor applicant. The record is stored in the application material and in the Electronic
 * Notifications of each linked case.
 * <p>
 * This class sends nothing: the email goes out elsewhere. It only renders and files the PDF record
 * (template {@code NXE_ApplicationOutcomeNotification}).
 */
public class BreachSummonsOutcomeNotificationDocumentService {

    private static final String RECORD_COMMAND = "progression.command.record-breach-summons-outcome-notification";
    private static final String TEMPLATE_NAME = "NXE_ApplicationOutcomeNotification";
    private static final String DEFENDANT = "Defendant";

    @Inject
    private DocumentGeneratorService documentGeneratorService;

    @Inject
    private ProgressionService progressionService;

    @Inject
    private CourtDocumentObjectService courtDocumentObjectService;

    @Inject
    private HearingNotificationHelper hearingNotificationHelper;

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @ServiceComponent(EVENT_PROCESSOR)
    @Inject
    private Sender sender;

    @Inject
    private Logger logger;

    public void requestRecord(final JsonEnvelope sourceEvent, final CourtApplication courtApplication, final SummonsOutcome summonsOutcome,
                                           final String emailAddress, final List<String> reasons) {
        final Optional<ApplicantRole> applicantRole = resolveApplicantRole(courtApplication);
        if (isBlank(emailAddress) || applicantRole.isEmpty()) {
            logger.info("No outcome notification for application '{}': applicant email present {}, applicant role resolved {}",
                    courtApplication.getId(), isNotBlank(emailAddress), applicantRole.isPresent());
            return;
        }
        final JsonObjectBuilder command = createObjectBuilder()
                .add("applicationId", courtApplication.getId().toString())
                .add("summonsOutcome", summonsOutcome.name())
                .add("applicantRole", applicantRole.get().name())
                .add("emailAddress", emailAddress)
                .add("sourceEventId", sourceEvent.metadata().id().toString());
        if (isNotEmpty(reasons)) {
            command.add("reasons", toJsonArray(reasons));
        }
        sender.send(envelop(command.build()).withName(RECORD_COMMAND).withMetadataFrom(sourceEvent));
    }

    public void generateAndStoreRecord(final JsonEnvelope recordedEvent) {
        final BreachSummonsOutcomeNotificationRecorded recorded = jsonObjectToObjectConverter.convert(recordedEvent.payloadAsJsonObject(), BreachSummonsOutcomeNotificationRecorded.class);
        String stage = "render";
        try {
            final CourtApplication courtApplication = getCourtApplication(recordedEvent, recorded.getApplicationId());
            final String title = title(recorded);
            final JsonObject payload = payload(recorded, courtApplication, recordedEvent);
            final UUID applicationMaterialId = generateRecordInNewMaterial(recordedEvent, payload, title);
            final Map<UUID, UUID> caseMaterialIds = new LinkedHashMap<>();
            linkedCases(courtApplication).keySet().forEach(caseId -> caseMaterialIds.put(caseId, generateRecordInNewMaterial(recordedEvent, payload, title)));
            stage = "store";
            storeInApplicationAndCases(recordedEvent, courtApplication.getId(), applicationMaterialId, caseMaterialIds, title);
        } catch (final RuntimeException e) {
            logger.error("Outcome notification not stored for application '{}', source event '{}', stage '{}': {}",
                    recorded.getApplicationId(), recorded.getSourceEventId(), stage, e.getClass().getSimpleName());
        }
    }

    /**
     * Renders one copy of the record under a new material id. Each copy (application material and
     * each linked case's Electronic Notifications) needs its own material, because the view store maps
     * one material to one court document.
     */
    private UUID generateRecordInNewMaterial(final JsonEnvelope recordedEvent, final JsonObject payload, final String title) {
        final UUID materialId = randomUUID();
        documentGeneratorService.generateNonNowDocument(recordedEvent, payload, TEMPLATE_NAME, materialId, title);
        return materialId;
    }

    private void storeInApplicationAndCases(final JsonEnvelope recordedEvent, final UUID applicationId, final UUID applicationMaterialId,
                                           final Map<UUID, UUID> caseMaterialIds, final String title) {
        final CourtDocument applicationDocument = courtDocumentObjectService.buildApplicationCourtDocument(
                applicationId, applicationMaterialId, title, recordedEvent);
        progressionService.createCourtDocument(recordedEvent, singletonList(applicationDocument));
        caseMaterialIds.forEach((caseId, materialId) ->
                hearingNotificationHelper.addCourtDocument(recordedEvent, caseId, materialId, title));
    }

    private Optional<ApplicantRole> resolveApplicantRole(final CourtApplication courtApplication) {
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        if (applicant == null) {
            return empty();
        }
        if (nonNull(applicant.getOrganisation()) && Boolean.TRUE.equals(applicant.getOrganisation().getIsProbationBreach())) {
            return Optional.of(ApplicantRole.PROBATION);
        }
        if (isOriginalCaseProsecutor(applicant, courtApplication)) {
            return Optional.of(ApplicantRole.PROSECUTOR);
        }
        return empty();
    }

    private boolean isOriginalCaseProsecutor(final CourtApplicationParty applicant, final CourtApplication courtApplication) {
        final UUID authorityId = nonNull(applicant.getProsecutingAuthority()) ? applicant.getProsecutingAuthority().getProsecutionAuthorityId() : null;
        return nonNull(authorityId) && linkedCases(courtApplication).values().stream()
                .anyMatch(identifier -> nonNull(identifier) && authorityId.equals(identifier.getProsecutionAuthorityId()));
    }

    private JsonObject payload(final BreachSummonsOutcomeNotificationRecorded recorded, final CourtApplication courtApplication, final JsonEnvelope recordedEvent) {
        final JsonObjectBuilder payload = createObjectBuilder()
                .add("addressee", addressee(courtApplication.getApplicant(), recorded.getEmailAddress()))
                .add("orderDate", recorded.getOrderDate().toString())
                .add("applicationOutcome", recorded.getSummonsOutcome() == SummonsOutcome.APPROVED ? "Summons approved" : "Summons rejected")
                .add("applicantType", applicantRoleLabel(recorded.getApplicantRole()))
                .add("respondents", respondents(courtApplication));
        addIfNotBlank(payload, "applicationType", nonNull(courtApplication.getType()) ? courtApplication.getType().getType() : null);
        caseUrn(courtApplication).ifPresent(urn -> payload.add("caseUrn", urn));
        if (Boolean.TRUE.equals(recorded.getIsAmended())) {
            payload.add("amendmentDate", eventDate(recordedEvent).toString());
        }
        reasonsText(recorded.getReasons()).ifPresent(text -> payload.add("reasons", text));
        return payload.build();
    }

    private JsonObject addressee(final CourtApplicationParty applicant, final String emailAddress) {
        final JsonObjectBuilder addressee = createObjectBuilder().add("emailAddress", emailAddress);
        applicantName(applicant).ifPresent(name -> addressee.add("name", name));
        applicantAddress(applicant).ifPresent(address -> {
            addIfNotBlank(addressee, "address1", address.getAddress1());
            addIfNotBlank(addressee, "address2", address.getAddress2());
            addIfNotBlank(addressee, "address3", address.getAddress3());
            addIfNotBlank(addressee, "address4", address.getAddress4());
            addIfNotBlank(addressee, "address5", address.getAddress5());
            addIfNotBlank(addressee, "postcode", address.getPostcode());
        });
        return addressee.build();
    }

    private Optional<String> applicantName(final CourtApplicationParty applicant) {
        if (nonNull(applicant.getOrganisation())) {
            return ofNullable(applicant.getOrganisation().getName());
        }
        if (nonNull(applicant.getProsecutingAuthority())) {
            return ofNullable(applicant.getProsecutingAuthority().getName());
        }
        return empty();
    }

    private Optional<Address> applicantAddress(final CourtApplicationParty applicant) {
        if (nonNull(applicant.getOrganisation())) {
            return ofNullable(applicant.getOrganisation().getAddress());
        }
        if (nonNull(applicant.getProsecutingAuthority())) {
            return ofNullable(applicant.getProsecutingAuthority().getAddress());
        }
        return empty();
    }

    private JsonArrayBuilder respondents(final CourtApplication courtApplication) {
        final int count = isNotEmpty(courtApplication.getRespondents()) ? courtApplication.getRespondents().size() : 1;
        final JsonArrayBuilder respondents = createArrayBuilder();
        for (int number = 1; number <= count; number++) {
            respondents.add(createObjectBuilder().add("type", count == 1 ? DEFENDANT : DEFENDANT + " " + number));
        }
        return respondents;
    }

    /**
     * The first linked case's URN (or prosecution authority reference); when no linked case has
     * either, the application reference, as on the breach summons.
     */
    private Optional<String> caseUrn(final CourtApplication courtApplication) {
        final Optional<String> caseReference = linkedCases(courtApplication).values().stream()
                .filter(Objects::nonNull)
                .map(this::caseReference)
                .filter(StringUtils::isNotBlank)
                .findFirst();
        return caseReference.isPresent() ? caseReference : ofNullable(courtApplication.getApplicationReference()).filter(StringUtils::isNotBlank);
    }

    private String caseReference(final ProsecutionCaseIdentifier identifier) {
        return isNotBlank(identifier.getCaseURN()) ? identifier.getCaseURN() : identifier.getProsecutionAuthorityReference();
    }

    private LocalDate eventDate(final JsonEnvelope recordedEvent) {
        return recordedEvent.metadata().createdAt()
                .orElseGet(ZonedDateTime::now)
                .withZoneSameInstant(ZoneId.systemDefault())
                .toLocalDate();
    }

    private String title(final BreachSummonsOutcomeNotificationRecorded recorded) {
        return String.format("%s - Summons %s - by Email", applicantRoleLabel(recorded.getApplicantRole()), recorded.getSummonsOutcome().name());
    }

    private static String applicantRoleLabel(final ApplicantRole applicantRole) {
        return applicantRole == ApplicantRole.PROBATION ? "Probation" : "Prosecutor";
    }

    private CourtApplication getCourtApplication(final JsonEnvelope envelope, final UUID applicationId) {
        final JsonObject application = progressionService.getCourtApplicationById(envelope, applicationId.toString())
                .orElseThrow(() -> new IllegalStateException("Application not found"));
        return jsonObjectToObjectConverter.convert(application.getJsonObject("courtApplication"), CourtApplication.class);
    }

    /**
     * Cases the application relates to, keyed by prosecution case id: the application's linked cases
     * first, then the cases of the breached court order's offences (a breach application is usually
     * linked only through its court order). Each case appears once.
     */
    private static Map<UUID, ProsecutionCaseIdentifier> linkedCases(final CourtApplication courtApplication) {
        final Map<UUID, ProsecutionCaseIdentifier> cases = new LinkedHashMap<>();
        ofNullable(courtApplication.getCourtApplicationCases()).orElse(emptyList()).stream()
                .filter(linkedCase -> nonNull(linkedCase.getProsecutionCaseId()))
                .forEach(linkedCase -> cases.putIfAbsent(linkedCase.getProsecutionCaseId(), linkedCase.getProsecutionCaseIdentifier()));
        ofNullable(courtApplication.getCourtOrder()).map(CourtOrder::getCourtOrderOffences).orElse(emptyList()).stream()
                .filter(offence -> nonNull(offence.getProsecutionCaseId()))
                .forEach(offence -> cases.putIfAbsent(offence.getProsecutionCaseId(), offence.getProsecutionCaseIdentifier()));
        return cases;
    }

    /**
     * The template prints reasons as one text field, so the recorded reasons are joined one per line.
     */
    private static Optional<String> reasonsText(final List<String> reasons) {
        return ofNullable(reasons).map(values -> values.stream()
                        .filter(StringUtils::isNotBlank)
                        .map(String::trim)
                        .collect(joining("\n")))
                .filter(StringUtils::isNotBlank);
    }

    private static JsonArrayBuilder toJsonArray(final List<String> values) {
        final JsonArrayBuilder array = createArrayBuilder();
        values.forEach(array::add);
        return array;
    }

    private static void addIfNotBlank(final JsonObjectBuilder builder, final String name, final String value) {
        if (isNotBlank(value)) {
            builder.add(name, value);
        }
    }
}
