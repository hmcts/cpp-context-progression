package uk.gov.moj.cpp.progression.processor;

import static java.util.UUID.randomUUID;
import static org.apache.commons.lang3.StringUtils.EMPTY;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.core.courts.HearingListingStatus.HEARING_RESULTED;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.moj.cpp.progression.processor.summons.SummonsPayloadUtil.getDefendantDisplayName;
import static org.apache.commons.collections.CollectionUtils.isEmpty;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;

import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.ListDefendantRequest;
import uk.gov.justice.core.courts.ListHearingRequest;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.events.GroupCreatedFromMovedCases;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.CaseDefendantHearingEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.HearingEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.ProsecutionCaseEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.CaseDefendantHearingRepository;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.ProsecutionCaseRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.json.Json;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves the moved cases' current hearing and mirrors its session info into a new, independent
 * hearing for the newly-created group, then marks it SENT_FOR_LISTING immediately — the same
 * private command {@link CourtProceedingsInitiatedProcessor} already drives for brand-new bulk case
 * creation, which both updates progression's own view of the hearing and (via
 * ProsecutionCaseDefendantListingStatusChangedProcessor) notifies the listing context. This is an
 * event processor, not the command handler, because resolving the current hearing requires reading
 * the viewstore (CaseDefendantHearingRepository) — a read a command handler must not perform.
 *
 * <p>Also publishes a trimmed confirmation of {@code GroupCreatedFromMovedCases} publicly, as
 * {@code public.progression.group-created-from-moved-cases} ({@code groupId}, {@code leadCaseId},
 * {@code leadDefendantName}, {@code caseIds} — no full {@code leadCase} object) — the confirmation
 * a caller (e.g. a case-management UI) waits for before treating the move as successfully
 * finished. This is sent first, before hearing resolution: whether a current hearing exists to
 * mirror is independent of whether the move itself succeeded, so the confirmation must not depend
 * on it (CAD-2009).</p>
 */
@ServiceComponent(EVENT_PROCESSOR)
public class GroupCreatedFromMovedCasesProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(GroupCreatedFromMovedCasesProcessor.class);

    private static final String PROGRESSION_UPDATE_DEFENDANT_LISTING_STATUS_COMMAND = "progression.command.update-defendant-listing-status";
    private static final String PROGRESSION_COMMAND_REMOVE_HEARING_FOR_PROSECUTION_CASE = "progression.command.remove-hearing-for-prosecution-case";
    private static final String PUBLIC_GROUP_CREATED_FROM_MOVED_CASES = "public.progression.group-created-from-moved-cases";
    private static final String PUBLIC_CASE_REMOVED_FROM_HEARING = "public.progression.case-removed-from-hearing";
    private static final String HEARING_LISTING_STATUS = "hearingListingStatus";
    private static final String HEARING = "hearing";
    private static final String HEARING_ID = "hearingId";
    private static final String CASE_ID = "caseId";
    private static final String PROSECUTION_CASE_ID = "prosecutionCaseId";
    private static final String LIST_HEARING_REQUESTS = "listHearingRequests";
    private static final String SENT_FOR_LISTING = "SENT_FOR_LISTING";
    private static final String GROUP_ID = "groupId";
    private static final String LEAD_CASE_ID = "leadCaseId";
    private static final String LEAD_DEFENDANT_NAME = "leadDefendantName";
    private static final String CASE_IDS = "caseIds";

    @Inject
    private JsonObjectToObjectConverter jsonObjectConverter;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @Inject
    private StringToJsonObjectConverter stringToJsonObjectConverter;

    @Inject
    private CaseDefendantHearingRepository caseDefendantHearingRepository;

    @Inject
    private ProsecutionCaseRepository prosecutionCaseRepository;

    @Inject
    private Sender sender;

    @Inject
    private Enveloper enveloper;

    @Handles("progression.event.group-created-from-moved-cases")
    public void processEvent(final JsonEnvelope event) {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("received event progression.event.group-created-from-moved-cases {} ", event.toObfuscatedDebugString());
        }

        final GroupCreatedFromMovedCases groupCreatedFromMovedCases = jsonObjectConverter.convert(event.payloadAsJsonObject(), GroupCreatedFromMovedCases.class);
        final UUID leadCaseId = groupCreatedFromMovedCases.getLeadCase().getId();

        sender.send(enveloper.withMetadataFrom(event, PUBLIC_GROUP_CREATED_FROM_MOVED_CASES).apply(buildConfirmationPayload(groupCreatedFromMovedCases, leadCaseId)));

        final Optional<HearingEntity> currentHearing = resolveCurrentHearing(leadCaseId);
        if (currentHearing.isEmpty()) {
            LOGGER.info("No current hearing found for lead case {} of newly-created group {} — nothing to mirror.", leadCaseId, groupCreatedFromMovedCases.getGroupId());
            return;
        }

        final Hearing oldHearing = jsonObjectConverter.convert(stringToJsonObjectConverter.convert(currentHearing.get().getPayload()), Hearing.class);

        detachMovedCasesFromOldHearing(event, oldHearing.getId(), groupCreatedFromMovedCases.getCaseIds());

        final List<ProsecutionCase> movedProsecutionCases = groupCreatedFromMovedCases.getCaseIds().stream()
                .map(this::loadProsecutionCase)
                .collect(Collectors.toList());

        final Hearing newHearing = Hearing.hearing()
                .withValuesFrom(oldHearing)
                .withId(randomUUID())
                .withProsecutionCases(movedProsecutionCases)
                .build();

        final ListHearingRequest listHearingRequest = buildListHearingRequest(oldHearing, movedProsecutionCases);

        final JsonObject hearingListingStatusCommand = createObjectBuilder()
                .add(HEARING_LISTING_STATUS, SENT_FOR_LISTING)
                .add(HEARING, objectToJsonObjectConverter.convert(newHearing))
                .add(LIST_HEARING_REQUESTS, toJsonArray(List.of(listHearingRequest)))
                .build();

        sender.send(enveloper.withMetadataFrom(event, PROGRESSION_UPDATE_DEFENDANT_LISTING_STATUS_COMMAND).apply(hearingListingStatusCommand));
    }

    /**
     * Without a populated {@code listHearingRequests},
     * {@code ProsecutionCaseDefendantListingStatusChangedProcessor}'s own
     * {@code !CollectionUtils.isEmpty(listHearingRequests)} guard never fires, so the listing
     * context is never told this hearing exists — it would only ever live inside progression's own
     * store. This mirrors the session info of the hearing being split (court centre, hearing type,
     * the first {@code HearingDay}'s sitting time/duration) onto a single request covering every
     * moved defendant, the same shape {@code CourtProceedingsInitiatedProcessor} sends for brand-new
     * bulk case creation.
     */
    private ListHearingRequest buildListHearingRequest(final Hearing oldHearing, final List<ProsecutionCase> movedProsecutionCases) {
        final List<ListDefendantRequest> listDefendantRequests = movedProsecutionCases.stream()
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream()
                        .map(defendant -> ListDefendantRequest.listDefendantRequest()
                                .withProsecutionCaseId(prosecutionCase.getId())
                                .withDefendantId(defendant.getId())
                                .withDefendantOffences(defendant.getOffences().stream().map(Offence::getId).collect(Collectors.toList()))
                                .build()))
                .collect(Collectors.toList());

        final ListHearingRequest.Builder builder = ListHearingRequest.listHearingRequest()
                .withCourtCentre(oldHearing.getCourtCentre())
                .withHearingType(oldHearing.getType())
                .withJurisdictionType(oldHearing.getJurisdictionType())
                .withEstimatedDuration(oldHearing.getEstimatedDuration())
                .withPriority(oldHearing.getPriority())
                .withReportingRestrictionReason(oldHearing.getReportingRestrictionReason())
                .withSpecialRequirements(oldHearing.getSpecialRequirements())
                .withListDefendantRequests(listDefendantRequests);

        if (isNotEmpty(oldHearing.getHearingDays())) {
            final HearingDay firstHearingDay = oldHearing.getHearingDays().get(0);
            builder.withListedStartDateTime(firstHearingDay.getSittingDay())
                    .withEarliestStartDateTime(firstHearingDay.getSittingDay())
                    .withEstimateMinutes(firstHearingDay.getListedDurationMinutes());
        }

        return builder.build();
    }

    /**
     * Without this, each moved case's old {@code case_defendant_hearing} viewstore row survives
     * alongside the new hearing's row, so a case ends up pointing at both hearings at once. Sent per
     * case rather than relying on the lead case alone, since every moved case — not just the lead —
     * has its own row against {@code oldHearing}.
     *
     * <p>Also publishes {@code public.progression.case-removed-from-hearing} per moved case —
     * additive to, not a replacement for, the private command above: the command still drives
     * progression's own viewstore cleanup unchanged, while the public event is the external
     * notification that a case has left its donor hearing.</p>
     */
    private void detachMovedCasesFromOldHearing(final JsonEnvelope event, final UUID oldHearingId, final List<UUID> movedCaseIds) {
        movedCaseIds.forEach(caseId -> {
            final JsonObject removeHearingForProsecutionCaseCommand = createObjectBuilder()
                    .add(HEARING_ID, oldHearingId.toString())
                    .add(PROSECUTION_CASE_ID, caseId.toString())
                    .build();
            sender.send(enveloper.withMetadataFrom(event, PROGRESSION_COMMAND_REMOVE_HEARING_FOR_PROSECUTION_CASE).apply(removeHearingForProsecutionCaseCommand));

            final JsonObject caseRemovedFromHearingEvent = createObjectBuilder()
                    .add(HEARING_ID, oldHearingId.toString())
                    .add(CASE_ID, caseId.toString())
                    .build();
            sender.send(enveloper.withMetadataFrom(event, PUBLIC_CASE_REMOVED_FROM_HEARING).apply(caseRemovedFromHearingEvent));
        });
    }

    private <T> javax.json.JsonArray toJsonArray(final List<T> items) {
        final JsonArrayBuilder arrayBuilder = Json.createArrayBuilder();
        items.forEach(item -> arrayBuilder.add(objectToJsonObjectConverter.convert(item)));
        return arrayBuilder.build();
    }

    /**
     * Trimmed confirmation payload (CAD-2009) — {@code groupId}, {@code leadCaseId},
     * {@code leadDefendantName}, {@code caseIds}. Deliberately does NOT carry the full
     * {@code leadCase} ({@code ProsecutionCase}) the private event embeds: a case-management UI
     * confirmation page only needs enough to identify the move, not the whole case.
     */
    private JsonObject buildConfirmationPayload(final GroupCreatedFromMovedCases groupCreatedFromMovedCases, final UUID leadCaseId) {
        return createObjectBuilder()
                .add(GROUP_ID, groupCreatedFromMovedCases.getGroupId().toString())
                .add(LEAD_CASE_ID, leadCaseId.toString())
                .add(LEAD_DEFENDANT_NAME, resolveLeadDefendantName(groupCreatedFromMovedCases.getLeadCase()))
                .add(CASE_IDS, uuidsToJsonArray(groupCreatedFromMovedCases.getCaseIds()))
                .build();
    }

    private String resolveLeadDefendantName(final ProsecutionCase leadCase) {
        final List<Defendant> defendants = leadCase.getDefendants();
        if (isEmpty(defendants)) {
            LOGGER.warn("Lead case '{}' has no defendants - unable to resolve lead defendant name for group move confirmation", leadCase.getId());
            return EMPTY;
        }
        return getDefendantDisplayName(defendants.get(0));
    }

    private javax.json.JsonArray uuidsToJsonArray(final List<UUID> ids) {
        final JsonArrayBuilder arrayBuilder = Json.createArrayBuilder();
        ids.forEach(id -> arrayBuilder.add(id.toString()));
        return arrayBuilder.build();
    }

    /**
     * Every case in a group hearing — not just the master — has a {@code case_defendant_hearing} row
     * (confirmed via {@code ProsecutionCaseDefendantListingStatusChangedListener}), so resolving from
     * the new lead case is sufficient; every moved case should currently resolve to the same hearing
     * pre-split. SENT_FOR_LISTING is a valid "current" status here, not excluded alongside
     * HEARING_RESULTED — the hearing being mirrored may itself still be pending listing confirmation.
     */
    private Optional<HearingEntity> resolveCurrentHearing(final UUID leadCaseId) {
        final List<CaseDefendantHearingEntity> caseDefendantHearingEntities = caseDefendantHearingRepository.findByCaseId(leadCaseId);
        return caseDefendantHearingEntities.stream()
                .map(CaseDefendantHearingEntity::getHearing)
                .filter(hearingEntity -> HEARING_RESULTED != hearingEntity.getListingStatus())
                .findFirst();
    }

    private ProsecutionCase loadProsecutionCase(final UUID caseId) {
        final ProsecutionCaseEntity prosecutionCaseEntity = prosecutionCaseRepository.findByCaseId(caseId);
        return jsonObjectConverter.convert(stringToJsonObjectConverter.convert(prosecutionCaseEntity.getPayload()), ProsecutionCase.class);
    }
}
