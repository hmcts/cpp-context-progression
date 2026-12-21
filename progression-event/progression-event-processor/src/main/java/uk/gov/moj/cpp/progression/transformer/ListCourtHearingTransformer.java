package uk.gov.moj.cpp.progression.transformer;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static org.apache.deltaspike.core.util.CollectionUtils.isEmpty;
import static uk.gov.justice.core.courts.JurisdictionType.MAGISTRATES;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.ApplicationReferredToCourt;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationPartyListingNeeds;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtHearingRequest;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantListingNeeds;
import uk.gov.justice.core.courts.HearingListingNeeds;
import uk.gov.justice.core.courts.HearingType;
import uk.gov.justice.core.courts.InitiationCode;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.LegalEntityDefendant;
import uk.gov.justice.core.courts.ListCourtHearing;
import uk.gov.justice.core.courts.ListDefendantRequest;
import uk.gov.justice.core.courts.ListHearingRequest;
import uk.gov.justice.core.courts.NextHearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Prosecutor;
import uk.gov.justice.core.courts.ReferralReason;
import uk.gov.justice.core.courts.ReferredListHearingRequest;
import uk.gov.justice.core.courts.RotaSlot;
import uk.gov.justice.core.courts.SjpReferral;
import uk.gov.justice.core.courts.SummonsType;
import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.exception.DataValidationException;
import uk.gov.moj.cpp.progression.exception.MissingRequiredFieldException;
import uk.gov.moj.cpp.progression.exception.ReferenceDataNotFoundException;
import uk.gov.moj.cpp.progression.model.HearingListing;
import uk.gov.moj.cpp.progression.service.AvailableHearingSlot;
import uk.gov.moj.cpp.progression.service.ListingService;
import uk.gov.moj.cpp.progression.service.ProgressionService;
import uk.gov.moj.cpp.progression.service.RefDataService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonObject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SuppressWarnings({"squid:S1188", "squid:S2259"})
public class ListCourtHearingTransformer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ListCourtHearingTransformer.class.getCanonicalName());

    @Inject
    @ServiceComponent(EVENT_PROCESSOR)
    private Sender sender;

    @Inject
    @ServiceComponent(EVENT_PROCESSOR)
    private Requester requester;

    @Inject
    private RefDataService referenceDataService;

    @Inject
    private ProgressionService progressionService;

    @Inject
    private ListingService listingService;

    @Inject
    private UtcClock utcClock;

    private static final String POSTCODE_IS_MISSING = "Postcode is missing for";
    private static final String ENFORCEMENT_BUSINESS_TYPE = "ENF";
    private static final String ENFORCEMENT_AUTO_BUSINESS_TYPE = "ENF_AUTO";
    private static final String PANEL_ADULT = "ADULT";
    private static final String PANEL_YOUTH = "YOUTH";
    // OUCode of the Enforcement prosecuting authority - the same value submitted as
    // "prosecutingAuthority" on the original stagingcivil.other-case request, echoed back by PCF
    // Reference Data onto ProsecutionCaseIdentifier.prosecutionAuthorityOUCode. Confirmed from a
    // live case ("GAPGD00") - not yet signed off by whoever owns that reference data, so this
    // value may need to change.
    private static final String ENFORCEMENT_PROSECUTION_AUTHORITY_OU_CODE = "GAPGD00";

    /**
     * Transform a CourtReferral to ListCourtHearing
     *
     * @return ListCourtHearing
     */
    public ListCourtHearing transform(final JsonEnvelope jsonEnvelope,
                                      final List<ProsecutionCase> prosecutionCases,
                                      final SjpReferral sjpReferral,
                                      final List<ReferredListHearingRequest> referredListHearingRequests,
                                      final UUID hearingId) {
        LOGGER.info("Preparing send case for listing ");
        final List<HearingListingNeeds> hearingsList = new ArrayList<>();
        referredListHearingRequests
                .forEach(referredListHearingRequest -> {

                    final List<ProsecutionCase> listOfProsecutionCase = filterProsecutionCases(prosecutionCases, referredListHearingRequest.getListDefendantRequests());

                    final JsonObject jsonObject = referenceDataService
                            .getHearingType(jsonEnvelope, referredListHearingRequest.getHearingType().getId(), requester)
                            .orElseThrow(() -> new ReferenceDataNotFoundException("Hearing Type", referredListHearingRequest.getHearingType().getId().toString()));
                    final HearingType hearingType = HearingType.hearingType()
                            .withId(referredListHearingRequest.getHearingType().getId())
                            .withDescription(jsonObject.getString("hearingDescription"))
                            .build();
                    final HearingListingNeeds hearings = HearingListingNeeds.hearingListingNeeds()
                            .withEarliestStartDateTime(calculateEarliestHearingDate(getNoticeDate(sjpReferral), getReferralDate(sjpReferral)).atStartOfDay(ZoneId.systemDefault()))
                            .withEstimatedMinutes(getRequiredField(referredListHearingRequest.getEstimateMinutes(), "EstimatedMinutes minutes"))
                            .withEstimatedDuration(referredListHearingRequest.getEstimatedDuration())
                            .withId(hearingId)
                            .withJurisdictionType(referredListHearingRequest.getJurisdictionType())
                            .withProsecutionCases(listOfProsecutionCase)
                            .withProsecutorDatesToAvoid(referredListHearingRequest.getProsecutorDatesToAvoid())
                            .withType(hearingType)
                            .withListingDirections(referredListHearingRequest.getListingDirections())
                            .withReportingRestrictionReason(referredListHearingRequest.getReportingRestrictionReason())
                            .withDefendantListingNeeds(getListDefendantRequests(jsonEnvelope, referredListHearingRequest.getListDefendantRequests()))
                            .withCourtCentre(calculateCourtCentre(sjpReferral, referenceDataService, jsonEnvelope, listOfProsecutionCase, prosecutionCases, requester))
                            .build();
                    hearingsList.add(hearings);
                });

        return ListCourtHearing.listCourtHearing().withHearings(hearingsList).build();
    }

    public ListCourtHearing transformSjpReferralNextHearing(final JsonEnvelope jsonEnvelope,
                                      final List<ProsecutionCase> prosecutionCases,
                                      final UUID hearingId, final NextHearing nextHearing, final List<ReferredListHearingRequest> referredListHearingRequests) {

        LOGGER.debug("Transforming SJP reference with nextHearing  to ListCourtHearing");

        List<RotaSlot> hmiSlots = nonNull(nextHearing.getHmiSlots()) ? nextHearing.getHmiSlots() : new ArrayList<>();
        if (isEmpty(hmiSlots) && nonNull(nextHearing.getCourtScheduleId())) {
            hmiSlots.add(RotaSlot.rotaSlot()
                    .withStartTime(nextHearing.getListedStartDateTime())
                    .withCourtScheduleId(nextHearing.getCourtScheduleId())
                    .withCourtCentreId(nextHearing.getCourtCentre().getId().toString())
                    .withRoomId(nextHearing.getCourtCentre().getRoomId().toString())
                    .withDuration(nextHearing.getEstimatedMinutes())
                    .build());
        }
        final HearingListingNeeds.Builder hearingsbuilder = HearingListingNeeds.hearingListingNeeds()
                .withId(hearingId)
                .withProsecutionCases(prosecutionCases)
                .withCourtCentre(progressionService.transformCourtCentre(nextHearing.getCourtCentre(), jsonEnvelope))
                .withListedStartDateTime(nextHearing.getListedStartDateTime())
                .withEstimatedMinutes(nextHearing.getEstimatedMinutes())
                .withType(nextHearing.getType())
                .withJurisdictionType(MAGISTRATES)
                .withDefendantListingNeeds(getListDefendantRequests(jsonEnvelope, referredListHearingRequests.stream().flatMap(r -> r.getListDefendantRequests().stream()).toList()));
        if (isNotEmpty(hmiSlots)) {
            hearingsbuilder.withBookedSlots(hmiSlots);
        }

        return ListCourtHearing.listCourtHearing().withHearings(List.of(hearingsbuilder.build())).build();
    }

    @SuppressWarnings({"pmd:NullAssignment"})
    public ListCourtHearing transform(final JsonEnvelope jsonEnvelope, final List<ProsecutionCase> prosecutionCases,
                                      final List<ListHearingRequest> listHearingRequests, final UUID hearingId, final Boolean isGroupProceedings) {
        LOGGER.info("Transforming SPI cases to ListCourtHearing ");

        final List<HearingListingNeeds> hearingsList = buildHearingListingNeeds(
                jsonEnvelope, prosecutionCases, listHearingRequests, hearingId, isGroupProceedings);

        return ListCourtHearing.listCourtHearing().withHearings(hearingsList).build();
    }

    public ListCourtHearing transform(final JsonEnvelope jsonEnvelope, final List<ProsecutionCase> prosecutionCases,
                                      final List<HearingListing> hearingListingList, final Boolean isGroupProceedings) {

        LOGGER.info("Transforming SPI cases to ListCourtHearing - {} ", hearingListingList);

        final List<HearingListingNeeds> hearingsList = hearingListingList.stream()
                .map(hearingListing -> buildHearingListingNeeds(
                        jsonEnvelope,
                        prosecutionCases,
                        List.of(hearingListing.listHearingRequestList().stream().findFirst().orElseThrow()),
                        hearingListing.hearingId(),
                        isGroupProceedings))
                .flatMap(Collection::stream)
                .toList();

        LOGGER.info("hearingListingList - {} ", hearingListingList);

        return ListCourtHearing.listCourtHearing().withHearings(hearingsList).build();
    }

    public ListCourtHearing transform(final JsonEnvelope jsonEnvelope, final List<ProsecutionCase> prosecutionCases,
                                      CourtHearingRequest courtHearingRequest, final UUID hearingId) {
        LOGGER.info("Transforming courtHearingRequest cases to ListCourtHearing");
        final List<HearingListingNeeds> hearingsList = new ArrayList<>();

        final List<ProsecutionCase> listOfProsecutionCase = filterProsecutionCases(prosecutionCases, courtHearingRequest.getListDefendantRequests());
        final ZonedDateTime expectedListingStartDateTime = calculateExpectedStartDate(courtHearingRequest);
        final List<ListDefendantRequest> listDefendantRequests = updateListDefendantRequestsForYouth(expectedListingStartDateTime, listOfProsecutionCase, courtHearingRequest.getListDefendantRequests());
        final HearingListingNeeds hearing = HearingListingNeeds.hearingListingNeeds()
                .withEarliestStartDateTime(courtHearingRequest.getEarliestStartDateTime())
                .withListedStartDateTime(courtHearingRequest.getListedStartDateTime())
                .withEstimatedMinutes(courtHearingRequest.getEstimatedMinutes())
                .withBookedSlots(courtHearingRequest.getBookedSlots())
                .withId(hearingId)
                .withJurisdictionType(courtHearingRequest.getJurisdictionType())
                .withProsecutionCases(listOfProsecutionCase)
                .withType(courtHearingRequest.getHearingType())
                .withListingDirections(courtHearingRequest.getListingDirections())
                .withCourtCentre(courtHearingRequest.getCourtCentre())
                .withDefendantListingNeeds(getListDefendantRequests(jsonEnvelope, listDefendantRequests))
                .withPriority(courtHearingRequest.getPriority())
                .withBookingType(courtHearingRequest.getBookingType())
                .withSpecialRequirements(courtHearingRequest.getSpecialRequirements())
                .withWeekCommencingDate(courtHearingRequest.getWeekCommencingDate())
                .withNonDefaultDays(courtHearingRequest.getNonDefaultDays())
                .build();
        hearingsList.add(hearing);

        return ListCourtHearing.listCourtHearing().withHearings(hearingsList).build();
    }

    public ListCourtHearing transform(final ApplicationReferredToCourt applicationReferredToCourt) {

        LOGGER.info("Preparing application for list court hearing");

        final List<HearingListingNeeds> hearingsList = new ArrayList<>();
        final HearingListingNeeds hearingRequest = applicationReferredToCourt.getHearingRequest();

        final HearingListingNeeds.Builder hearingsBuilder = HearingListingNeeds.hearingListingNeeds()
                .withId(hearingRequest.getId())
                .withCourtCentre(hearingRequest.getCourtCentre())
                .withJudiciary(hearingRequest.getJudiciary())
                .withProsecutionCases(hearingRequest.getProsecutionCases())
                .withType(hearingRequest.getType())
                .withJurisdictionType(hearingRequest.getJurisdictionType())
                .withEarliestStartDateTime(hearingRequest.getEarliestStartDateTime())
                .withEstimatedMinutes(hearingRequest.getEstimatedMinutes())
                .withEstimatedDuration(hearingRequest.getEstimatedDuration())
                .withReportingRestrictionReason(hearingRequest.getReportingRestrictionReason())
                .withListingDirections(hearingRequest.getListingDirections())
                .withDefendantListingNeeds(hearingRequest.getDefendantListingNeeds())
                .withBookingType(hearingRequest.getBookingType())
                .withPriority(hearingRequest.getPriority())
                .withSpecialRequirements(hearingRequest.getSpecialRequirements())
                .withBookedSlots(hearingRequest.getBookedSlots());

        final List<CourtApplicationPartyListingNeeds> courtApplicationPartyListingNeedsList = hearingRequest.getCourtApplicationPartyListingNeeds();

        if (isNotEmpty(courtApplicationPartyListingNeedsList)) {
            hearingsBuilder.withCourtApplicationPartyListingNeeds(courtApplicationPartyListingNeedsList);
        }

        final List<CourtApplication> courtApplications = hearingRequest.getCourtApplications();

        if (isNotEmpty(courtApplications)) {
            hearingsBuilder.withCourtApplications(hearingRequest.getCourtApplications());
        }

        hearingsList.add(hearingsBuilder.build());

        return ListCourtHearing.listCourtHearing().withHearings(hearingsList).build();
    }

    protected ZonedDateTime calculateExpectedStartDate(final CourtHearingRequest courtHearingRequest) {
        ZonedDateTime expectedListingStartDateTime = nonNull(courtHearingRequest.getListedStartDateTime()) ? courtHearingRequest.getListedStartDateTime() : courtHearingRequest.getEarliestStartDateTime();
        if (expectedListingStartDateTime == null && courtHearingRequest.getWeekCommencingDate() != null) {
            expectedListingStartDateTime = courtHearingRequest.getWeekCommencingDate().getStartDate().atStartOfDay(ZoneOffset.UTC);
        }
        return expectedListingStartDateTime;
    }

    protected ZonedDateTime calculateExpectedStartDate(final ListHearingRequest listHearingRequest) {
        ZonedDateTime expectedListingStartDateTime = nonNull(listHearingRequest.getListedStartDateTime()) ? listHearingRequest.getListedStartDateTime() : listHearingRequest.getEarliestStartDateTime();
        if (expectedListingStartDateTime == null && listHearingRequest.getWeekCommencingDate() != null) {
            expectedListingStartDateTime = listHearingRequest.getWeekCommencingDate().getStartDate().atStartOfDay(ZoneOffset.UTC);
        }
        return expectedListingStartDateTime;
    }

    private List<HearingListingNeeds> buildHearingListingNeeds(final JsonEnvelope jsonEnvelope, final List<ProsecutionCase> prosecutionCases, final List<ListHearingRequest> listHearingRequests, final UUID hearingId, final Boolean isGroupProceedings) {
        return listHearingRequests.stream()
                .map(listHearingRequest -> buildHearingListingNeeds(
                        jsonEnvelope, prosecutionCases, hearingId, isGroupProceedings, listHearingRequest))
                .toList();
    }

    private HearingListingNeeds buildHearingListingNeeds(final JsonEnvelope jsonEnvelope, final List<ProsecutionCase> prosecutionCases, final UUID hearingId, final Boolean isGroupProceedings, final ListHearingRequest listHearingRequest) {
        final List<ProsecutionCase> listOfProsecutionCase = filterProsecutionCasesFromSpi(prosecutionCases, listHearingRequest.getListDefendantRequests());
        final ZonedDateTime expectedListingStartDateTime = calculateExpectedStartDate(listHearingRequest);
        final List<ListDefendantRequest> listDefendantRequests = updateListDefendantRequestsForYouth(expectedListingStartDateTime, listOfProsecutionCase, listHearingRequest.getListDefendantRequests());

        final Optional<AvailableHearingSlot> availableSlot = isEnforcementCase(listOfProsecutionCase)
                ? resolveEnforcementSlot(jsonEnvelope, listHearingRequest, listOfProsecutionCase, expectedListingStartDateTime)
                : Optional.empty();

        // Enforcement OTHER-type cases (single-date "ENF" or date-range "ENF_AUTO") must not fall
        // back to PCF's generic OUCODE-resolved room when no Enforcement slot is confirmed - that
        // room has no relation to whether an Enforcement session actually exists there, and would
        // otherwise let Listing's business-type-blind legacy auto-allocate pipeline book it into an
        // unrelated (e.g. NCFL) session instead of Unallocated.
        final boolean isUnconfirmedEnforcementCase = availableSlot.isEmpty()
                && isEnforcementCase(listOfProsecutionCase)
                && (nonNull(listHearingRequest.getListedEndDateTime()) || nonNull(listHearingRequest.getListedStartDateTime()));

        final CourtCentre courtCentre = availableSlot
                .map(slot -> CourtCentre.courtCentre()
                        .withValuesFrom(listHearingRequest.getCourtCentre())
                        .withRoomId(UUID.fromString(slot.courtRoomId()))
                        .build())
                .orElseGet(() -> isUnconfirmedEnforcementCase && nonNull(listHearingRequest.getCourtCentre())
                        ? CourtCentre.courtCentre().withValuesFrom(listHearingRequest.getCourtCentre()).withRoomId(null).build()
                        : listHearingRequest.getCourtCentre());
        final ZonedDateTime listedStartDateTime = availableSlot
                .map(AvailableHearingSlot::hearingStartTime)
                .orElseGet(listHearingRequest::getListedStartDateTime);

        // A confirmed Enforcement slot must be listed into the exact court_schedule row the
        // read-only search validated (via courtScheduleId), not merely handed to Listing as a
        // courtRoomId+time pair. Listing's own allocation-candidate path re-derives a room+time
        // match by re-searching Courtscheduler's atomic search-and-book endpoint, which hardcodes
        // its own business-type allow-list (defaults to "NCFL" for non-police) with no awareness
        // of ENF/ENF_AUTO - it would silently rebook into an unrelated NCFL session overlapping
        // the same room/time instead of the Enforcement session actually found. Passing the exact
        // courtScheduleId as a bookedSlot makes Listing list directly into that known session
        // (HearingDaysEnrichmentService.enrichByBookedSlotsIfPresent -> CourtScheduleEnrichmentService's
        // direct-listing case), bypassing that business-type-blind re-search entirely.
        final List<RotaSlot> bookedSlots = availableSlot
                .filter(slot -> nonNull(slot.courtScheduleId()))
                .map(slot -> List.of(RotaSlot.rotaSlot()
                        .withCourtScheduleId(slot.courtScheduleId())
                        .withCourtCentreId(listHearingRequest.getCourtCentre().getId().toString())
                        .withRoomId(slot.courtRoomId())
                        .withStartTime(listedStartDateTime)
                        .withDuration(listHearingRequest.getEstimateMinutes())
                        .build()))
                .orElseGet(listHearingRequest::getBookedSlots);

        return HearingListingNeeds.hearingListingNeeds()
                .withEarliestStartDateTime(listHearingRequest.getEarliestStartDateTime())
                .withListedStartDateTime(listedStartDateTime)
                .withEstimatedMinutes(listHearingRequest.getEstimateMinutes())
                .withEstimatedDuration(listHearingRequest.getEstimatedDuration())
                .withId(hearingId)
                .withJurisdictionType(listHearingRequest.getJurisdictionType())
                .withProsecutionCases(listOfProsecutionCase)
                .withProsecutorDatesToAvoid(listHearingRequest.getProsecutorDatesToAvoid())
                .withType(listHearingRequest.getHearingType())
                .withListingDirections(listHearingRequest.getListingDirections())
                .withReportingRestrictionReason(listHearingRequest.getReportingRestrictionReason())
                .withCourtCentre(courtCentre)
                .withDefendantListingNeeds(getListDefendantRequests(jsonEnvelope, listDefendantRequests))
                .withIsGroupProceedings(isGroupProceedings)
                .withNumberOfGroupCases(isNotEmpty(prosecutionCases) ? prosecutionCases.size() : null)
                .withWeekCommencingDate(listHearingRequest.getWeekCommencingDate())
                .withBookedSlots(bookedSlots)
                .withBookingType(listHearingRequest.getBookingType())
                .withJudiciary(listHearingRequest.getJudiciary())
                .withNonDefaultDays(listHearingRequest.getNonDefaultDays())
                .withSpecialRequirements(listHearingRequest.getSpecialRequirements())
                .withPriority(listHearingRequest.getPriority())
                .build();
    }

    /**
     * OTHER-type cases (initiationCode "O") must be allocated only to a genuinely confirmed
     * Enforcement session - find one by searching Listing's hearing-slots search.
     *
     * <p>The submitted courtHearingLocation OUCode tells us whether a specific courtroom was
     * requested: PCF's reference-data enrichment (see
     * ProsecutionCaseFileInitialHearingToCCHearingRequestConverter in cpp-context-prosecution-casefile)
     * only resolves {@code courtCentre.roomId} when the OUCode's last two digits matched a genuine
     * courtroom (i.e. did not end "00") - an OUCode with no courtroom digits (ends "00") leaves
     * {@code roomId} null. Per the business rule: no specific courtroom (roomId null) -> search all
     * courtrooms at that OU for the business type; a specific courtroom (roomId present) -> search
     * ONLY that courtroom, with no fallback to a different room if it has no Enforcement slot.
     *
     * <p>Two submission shapes, two business types: a date range (business type "ENF_AUTO") searches
     * the whole listedStartDateTime-to-listedEndDateTime span for the first available slot on any
     * day/time within it (or, when a specific courtroom was requested, within that courtroom only).
     * A single specific dateOfHearing+timeOfHearing (business type "ENF") searches only that one day,
     * constrained to a session that genuinely covers that exact time - the found slot's own room is
     * used, but the hearing keeps its originally-requested exact time rather than whatever time the
     * matched session-window itself reports (that's just the availability check).
     *
     * <p>When that single exact date/time has already passed (a past-dated hearing, e.g. submitted
     * for a breach that already occurred), a session matching business type "ENF" genuinely may not
     * exist, so the search cascades: "ENF" -> "ENF_AUTO" -> no business type (still constrained to
     * the requested courtroom, if one was requested) -> no business type and no courtroom (any room
     * at the OU). Each step stops at the first genuinely-available slot; only once every step is
     * exhausted is the hearing left unallocated.
     */
    private Optional<AvailableHearingSlot> resolveEnforcementSlot(final JsonEnvelope jsonEnvelope, final ListHearingRequest listHearingRequest,
                                                                   final List<ProsecutionCase> listOfProsecutionCase, final ZonedDateTime expectedListingStartDateTime) {
        if (isNull(listHearingRequest.getCourtCentre()) || isNull(listHearingRequest.getCourtCentre().getCode())) {
            return Optional.empty();
        }
        final String ouCode = listHearingRequest.getCourtCentre().getCode();
        final String panel = resolvePanel(expectedListingStartDateTime, listOfProsecutionCase);
        final UUID requestedCourtRoomId = listHearingRequest.getCourtCentre().getRoomId();
        final String courtRoomId = nonNull(requestedCourtRoomId) ? requestedCourtRoomId.toString() : null;
        final JurisdictionType jurisdictionType = listHearingRequest.getJurisdictionType();

        final ZonedDateTime endDateTime = listHearingRequest.getListedEndDateTime();
        if (nonNull(endDateTime)) {
            final ZonedDateTime startDateTime = nonNull(listHearingRequest.getListedStartDateTime())
                    ? listHearingRequest.getListedStartDateTime() : listHearingRequest.getEarliestStartDateTime();
            if (isNull(startDateTime)) {
                return Optional.empty();
            }
            return listingService.findAvailableHearingSlot(
                    jsonEnvelope,
                    ouCode,
                    jurisdictionType,
                    ENFORCEMENT_AUTO_BUSINESS_TYPE,
                    panel,
                    startDateTime.toLocalDate(),
                    endDateTime.toLocalDate(),
                    courtRoomId,
                    null);
        }

        final ZonedDateTime exactStartDateTime = listHearingRequest.getListedStartDateTime();
        if (isNull(exactStartDateTime)) {
            return Optional.empty();
        }

        if (exactStartDateTime.isBefore(utcClock.now())) {
            return findEnforcementSlotForExactDate(jsonEnvelope, ouCode, jurisdictionType, ENFORCEMENT_BUSINESS_TYPE, panel, courtRoomId, exactStartDateTime)
                    .or(() -> findEnforcementSlotForExactDate(jsonEnvelope, ouCode, jurisdictionType, ENFORCEMENT_AUTO_BUSINESS_TYPE, panel, courtRoomId, exactStartDateTime))
                    .or(() -> findEnforcementSlotForExactDate(jsonEnvelope, ouCode, jurisdictionType, null, panel, courtRoomId, exactStartDateTime))
                    .or(() -> findEnforcementSlotForExactDate(jsonEnvelope, ouCode, jurisdictionType, null, panel, null, exactStartDateTime));
        }

        return findEnforcementSlotForExactDate(jsonEnvelope, ouCode, jurisdictionType, ENFORCEMENT_BUSINESS_TYPE, panel, courtRoomId, exactStartDateTime);
    }

    /**
     * Searches a single exact day for a given business type (null to search across all business
     * types) and courtroom (null to search every courtroom at the OU). The matched session only
     * proves a genuinely-available Enforcement slot exists at this exact time and which room it's
     * in - the hearing keeps its originally-requested exact time rather than the session-window's
     * own (coarser) reported start time.
     */
    private Optional<AvailableHearingSlot> findEnforcementSlotForExactDate(final JsonEnvelope jsonEnvelope, final String ouCode,
                                                                            final JurisdictionType jurisdictionType, final String businessType,
                                                                            final String panel, final String courtRoomId,
                                                                            final ZonedDateTime exactStartDateTime) {
        return listingService.findAvailableHearingSlot(
                        jsonEnvelope,
                        ouCode,
                        jurisdictionType,
                        businessType,
                        panel,
                        exactStartDateTime.toLocalDate(),
                        exactStartDateTime.toLocalDate(),
                        courtRoomId,
                        exactStartDateTime)
                .map(slot -> new AvailableHearingSlot(slot.courtRoomId(), exactStartDateTime, slot.courtScheduleId()));
    }

    /**
     * Panel is mandatory on Listing's hearing-slots search. Derived the same way the rest of this
     * transformer already decides youth vs adult ({@link #isDefendantYouth}) - any defendant under
     * 18 at the expected hearing date means a youth panel is required; defaults to adult when that
     * can't be determined (no date of birth, or no expected hearing date yet).
     */
    private String resolvePanel(final ZonedDateTime expectedListingStartDateTime, final List<ProsecutionCase> listOfProsecutionCase) {
        final boolean anyDefendantIsYouth = nonNull(expectedListingStartDateTime) && listOfProsecutionCase.stream()
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .map(this::getDateOfBirth)
                .flatMap(Optional::stream)
                .anyMatch(dateOfBirth -> calculateIsYouth(dateOfBirth, expectedListingStartDateTime));
        return anyDefendantIsYouth ? PANEL_YOUTH : PANEL_ADULT;
    }

    /**
     * InitiationCode.O ("other case") alone is not Enforcement-specific - the exact same code is
     * used for every plain civil "other case" submission (see
     * ProsecutionCaseToGroupProsecutionConverterForOthers in cpp-context-staging-prosecutors-civil,
     * which hardcodes InitiationCode "O" regardless of prosecuting authority, since both share the
     * same submission endpoint). Only cases PCF has resolved to the Enforcement prosecuting
     * authority may be searched against the Enforcement-only "ENF"/"ENF_AUTO" business types -
     * anything else (an ordinary civil "other case") must follow the normal civil listing path.
     */
    private static boolean isEnforcementCase(final List<ProsecutionCase> prosecutionCases) {
        return isNotEmpty(prosecutionCases) && prosecutionCases.stream()
                .allMatch(prosecutionCase -> InitiationCode.O.equals(prosecutionCase.getInitiationCode())
                        && nonNull(prosecutionCase.getProsecutionCaseIdentifier())
                        && ENFORCEMENT_PROSECUTION_AUTHORITY_OU_CODE.equals(prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityOUCode()));
    }

    private List<ListDefendantRequest> updateListDefendantRequestsForYouth(final ZonedDateTime expectedListingStartDateTime, final List<ProsecutionCase> listOfProsecutionCase, final List<ListDefendantRequest> listDefendantRequests) {

        return listDefendantRequests.stream().map(listDefendantRequest ->
                ListDefendantRequest.listDefendantRequest()
                        .withDatesToAvoid(listDefendantRequest.getDatesToAvoid())
                        // SPI cases will not have referral reason
                        .withDefendantId(listDefendantRequest.getDefendantId())
                        .withHearingLanguageNeeds(listDefendantRequest.getHearingLanguageNeeds())
                        .withProsecutionCaseId(listDefendantRequest.getProsecutionCaseId())
                        .withReferralReason(listDefendantRequest.getReferralReason())
                        .withDefendantOffences(listDefendantRequest.getDefendantOffences())
                        .withSummonsRequired(isDefendantYouth(expectedListingStartDateTime, listDefendantRequest.getDefendantId(), listOfProsecutionCase) ? SummonsType.YOUTH : listDefendantRequest.getSummonsRequired())
                        .build()
        ).toList();
    }

    private boolean isDefendantYouth(final ZonedDateTime expectedListingStartDateTime, final UUID defendantId, final List<ProsecutionCase> listOfProsecutionCase) {
        boolean isYouth = false;
        final Optional<Defendant> defendant = listOfProsecutionCase.stream()
                .flatMap(pc -> pc.getDefendants().stream())
                .filter(d -> d.getId().equals(defendantId))
                .findFirst();

        if (defendant.isPresent() && nonNull(expectedListingStartDateTime)) {
            final Optional<LocalDate> birthDate = getDateOfBirth(defendant.get());
            if (birthDate.isPresent() && calculateIsYouth(birthDate.get(), expectedListingStartDateTime)) {
                isYouth = true;
            }
        }

        return isYouth;
    }

    private Optional<LocalDate> getDateOfBirth(final uk.gov.justice.core.courts.Defendant defendant) {
        return ofNullable(defendant)
                .map(uk.gov.justice.core.courts.Defendant::getPersonDefendant)
                .map(PersonDefendant::getPersonDetails)
                .map(Person::getDateOfBirth);
    }

    private boolean calculateIsYouth(final LocalDate birthDate, final ZonedDateTime earliestHearingDate) {
        final ZonedDateTime dateOfBirth = ZonedDateTime.of(birthDate.atTime(0, 0), ZoneId.systemDefault());
        return earliestHearingDate.minusYears(18).isBefore(dateOfBirth);
    }

    private String getReferralReasonDescription(final JsonEnvelope jsonEnvelope, final ReferralReason referralReason) {
        if (referralReason == null) {
            return null;
        }
        final UUID referralId = referralReason.getId();
        final JsonObject jsonObject = referenceDataService.getReferralReasonByReferralReasonId(jsonEnvelope, referralId, requester)
                .orElseThrow(() -> new ReferenceDataNotFoundException("ReferralReason", referralId.toString()));
        return jsonObject.getString("reason", null);
    }

    /**
     * Take list of ListDefendantRequest (progresssion) Returns list of ListDefendantRequests
     * (listing)
     */
    private List<DefendantListingNeeds> getListDefendantRequests(final JsonEnvelope jsonEnvelope, final List<ListDefendantRequest> collectionOfListDefendantRequest) {
        return collectionOfListDefendantRequest.stream().map(listDefendantRequest ->
                DefendantListingNeeds.defendantListingNeeds()
                        .withDatesToAvoid(listDefendantRequest.getDatesToAvoid())
                        // SPI cases will not have referral reason
                        .withDefendantId(isNull(listDefendantRequest.getDefendantId()) ?
                                listDefendantRequest.getReferralReason().getDefendantId() : listDefendantRequest.getDefendantId())
                        .withHearingLanguageNeeds(listDefendantRequest.getHearingLanguageNeeds())
                        .withProsecutionCaseId(listDefendantRequest.getProsecutionCaseId())
                        .withListingReason(getReferralReasonDescription(jsonEnvelope, listDefendantRequest.getReferralReason()))
                        .withIsYouth(listDefendantRequest.getSummonsRequired() != null && SummonsType.YOUTH.equals(listDefendantRequest.getSummonsRequired()))
                        .build()
        ).toList();
    }

    private CourtCentre calculateCourtCentre(final SjpReferral sjpReferral,
                                             final RefDataService referenceDataService,
                                             final JsonEnvelope jsonEnvelope,
                                             final List<ProsecutionCase> listOfProsecutionCase,
                                             final List<ProsecutionCase> prosecutionCases,
                                             final Requester requester) {
        try {
            final Optional<JsonObject> responseOuCode =
                    referenceDataService.getCourtsByPostCodeAndProsecutingAuthority(
                            jsonEnvelope,
                            getDefendantPostcode(listOfProsecutionCase),
                            getProsecutionAuthorityCode(prosecutionCases),
                            requester);

            final String ouCode;
            if (responseOuCode.isPresent() && !responseOuCode.get().getJsonArray("courts").isEmpty()) {
                ouCode = ((JsonObject)
                        responseOuCode.get().getJsonArray("courts").get(0)).getString("oucode");
            } else {
                ouCode = sjpReferral.getReferringJudicialDecision().getCourtHouseCode();
            }
            return referenceDataService.getCourtCentre(ouCode, jsonEnvelope, requester);

        } catch (MissingRequiredFieldException e) {
            if (e.getMessage().contains(POSTCODE_IS_MISSING)) {
                return referenceDataService.getCourtCentre(sjpReferral.getReferringJudicialDecision().getCourtHouseCode(), jsonEnvelope, requester);
            } else {
                throw e;
            }
        }
    }


    @SuppressWarnings("squid:S1188")
    private static List<ProsecutionCase> filterProsecutionCases(final List<ProsecutionCase> prosecutionCases, final
    List<ListDefendantRequest> listDefendantRequests) {
        final Map<UUID, List<Defendant>> mapOfProsecutionCaseIdWithDefendants = new HashMap<>();
        listDefendantRequests.forEach(listDefendantRequest -> {

            final ProsecutionCase matchedProsecutionCase = prosecutionCases.stream()
                    .filter(prosecutionCase -> prosecutionCase.getId()
                            .equals(listDefendantRequest.getProsecutionCaseId())).findFirst().orElseThrow(() -> new DataValidationException("Matching caseId missing in referral"));

            final Defendant matchedDefendant = matchedProsecutionCase.getDefendants().stream()
                    .filter(defendant -> ofNullable(listDefendantRequest.getReferralReason()).map(ReferralReason::getDefendantId).orElse(listDefendantRequest.getDefendantId())
                            .equals(defendant.getId())).findFirst().orElseThrow(() -> new DataValidationException("Matching defendant missing in referral"));
            final List<Offence> matchedDefendantOffence = matchedDefendant.getOffences().stream()
                    .filter(offence -> listDefendantRequest.getDefendantOffences()
                            .contains(offence.getId())).toList();

            final Defendant defendant = getCopyOfDefendant(matchedDefendant, matchedDefendantOffence);

            if (mapOfProsecutionCaseIdWithDefendants.containsKey(listDefendantRequest.getProsecutionCaseId())) {
                mapOfProsecutionCaseIdWithDefendants.get(listDefendantRequest.getProsecutionCaseId()).add(defendant);
            } else {
                final List<Defendant> defendants = new ArrayList<>();
                defendants.add(defendant);
                mapOfProsecutionCaseIdWithDefendants.put(listDefendantRequest.getProsecutionCaseId(), defendants);
            }

        });

        final List<ProsecutionCase> listOfProsecutionCase = new ArrayList<>();
        mapOfProsecutionCaseIdWithDefendants.keySet().forEach(prosecutionCaseId -> {
            final ProsecutionCase matchedProsecutionCase = prosecutionCases.stream()
                    .filter(prosecutionCase -> prosecutionCase.getId()
                            .equals(prosecutionCaseId)).findFirst().orElseThrow(() -> new DataValidationException("Matching caseId missing in referral"));

            final ProsecutionCase.Builder builder = ProsecutionCase.prosecutionCase().withId(prosecutionCaseId)
                    .withCaseStatus(matchedProsecutionCase.getCaseStatus())
                    .withDefendants(mapOfProsecutionCaseIdWithDefendants.get(prosecutionCaseId))
                    .withInitiationCode(matchedProsecutionCase.getInitiationCode())
                    .withOriginatingOrganisation(matchedProsecutionCase.getOriginatingOrganisation())
                    .withCpsOrganisation(matchedProsecutionCase.getCpsOrganisation())
                    .withCpsOrganisationId(matchedProsecutionCase.getCpsOrganisationId())
                    .withIsCpsOrgVerifyError(matchedProsecutionCase.getIsCpsOrgVerifyError())
                    .withProsecutionCaseIdentifier(matchedProsecutionCase.getProsecutionCaseIdentifier())
                    .withStatementOfFacts(matchedProsecutionCase.getStatementOfFacts())
                    .withStatementOfFactsWelsh(matchedProsecutionCase.getStatementOfFactsWelsh());

            if (nonNull(matchedProsecutionCase.getProsecutor())) {
                builder.withProsecutor(Prosecutor.prosecutor()
                        .withValuesFrom(matchedProsecutionCase.getProsecutor())
                        .build());
            }

            listOfProsecutionCase.add(builder.build());

        });
        return listOfProsecutionCase;
    }

    private static Defendant getCopyOfDefendant(final Defendant matchedDefendant, final List<Offence>
            matchedDefendantOffence) {
        return Defendant.defendant()
                .withId(matchedDefendant.getId())
                .withMasterDefendantId(matchedDefendant.getMasterDefendantId())
                .withCourtProceedingsInitiated(matchedDefendant.getCourtProceedingsInitiated())
                .withOffences(matchedDefendantOffence)
                .withAssociatedPersons(matchedDefendant.getAssociatedPersons())
                .withDefenceOrganisation(matchedDefendant.getDefenceOrganisation())
                .withLegalEntityDefendant(matchedDefendant.getLegalEntityDefendant())
                .withMitigation(matchedDefendant.getMitigation())
                .withMitigationWelsh(matchedDefendant.getMitigationWelsh())
                .withNumberOfPreviousConvictionsCited(matchedDefendant.getNumberOfPreviousConvictionsCited())
                .withPersonDefendant(matchedDefendant.getPersonDefendant())
                .withProsecutionAuthorityReference(matchedDefendant.getProsecutionAuthorityReference())
                .withProsecutionCaseId(matchedDefendant.getProsecutionCaseId())
                .withWitnessStatement(matchedDefendant.getWitnessStatement())
                .withWitnessStatementWelsh(matchedDefendant.getWitnessStatementWelsh())
                .withIsYouth(matchedDefendant.getIsYouth())
                .build();
    }

    @SuppressWarnings("squid:S1188")
    private static List<ProsecutionCase> filterProsecutionCasesFromSpi(final List<ProsecutionCase> prosecutionCases, final
    List<ListDefendantRequest> listDefendantRequests) {
        final Map<UUID, List<Defendant>> mapOfProsecutionCaseIdWithDefendants = new HashMap<>();
        listDefendantRequests.forEach(listDefendantRequest -> {

            final ProsecutionCase matchedProsecutionCase = prosecutionCases.stream()
                    .filter(prosecutionCase -> prosecutionCase.getId()
                            .equals(listDefendantRequest.getProsecutionCaseId())).findFirst().orElseThrow(() -> new DataValidationException("Matching caseId missing in SPI initiate court proceedings"));

            final Defendant matchedDefendant = matchedProsecutionCase.getDefendants().stream()
                    .filter(defendant -> defendant.getId().equals(listDefendantRequest.getDefendantId()))
                    .findFirst().orElseThrow(() -> new DataValidationException("Matching defendant missing in SPI initiate court proceedings"));

            final List<Offence> matchedDefendantOffence = matchedDefendant.getOffences().stream()
                    .filter(offence -> listDefendantRequest.getDefendantOffences()
                            .contains(offence.getId()))
                    .toList();

            final Defendant defendant = getCopyOfDefendant(matchedDefendant, matchedDefendantOffence);

            if (mapOfProsecutionCaseIdWithDefendants.containsKey(listDefendantRequest.getProsecutionCaseId())) {
                mapOfProsecutionCaseIdWithDefendants.get(listDefendantRequest.getProsecutionCaseId()).add(defendant);
            } else {
                final List<Defendant> defendants = new ArrayList<>();
                defendants.add(defendant);
                mapOfProsecutionCaseIdWithDefendants.put(listDefendantRequest.getProsecutionCaseId(), defendants);
            }

        });

        final List<ProsecutionCase> listOfProsecutionCase = new ArrayList<>();
        mapOfProsecutionCaseIdWithDefendants.keySet().forEach(prosecutionCaseId -> {
            final ProsecutionCase matchedProsecutionCase = prosecutionCases.stream()
                    .filter(prosecutionCase -> prosecutionCase.getId()
                            .equals(prosecutionCaseId)).findFirst().orElseThrow(() -> new DataValidationException("Matching caseId missing in SPI initiate court proceedings"));

            listOfProsecutionCase.add(ProsecutionCase.prosecutionCase()
                    .withValuesFrom(matchedProsecutionCase)
                    .withId(prosecutionCaseId)
                    .withDefendants(mapOfProsecutionCaseIdWithDefendants.get(prosecutionCaseId))
                    .withInitiationCode(matchedProsecutionCase.getInitiationCode())
                    .withOriginatingOrganisation(matchedProsecutionCase.getOriginatingOrganisation())
                    .withCpsOrganisation(matchedProsecutionCase.getCpsOrganisation())
                    .withCpsOrganisationId(matchedProsecutionCase.getCpsOrganisationId())
                    .withIsCpsOrgVerifyError(matchedProsecutionCase.getIsCpsOrgVerifyError())
                    .withProsecutionCaseIdentifier(matchedProsecutionCase.getProsecutionCaseIdentifier())
                    .withStatementOfFacts(matchedProsecutionCase.getStatementOfFacts())
                    .withStatementOfFactsWelsh(matchedProsecutionCase.getStatementOfFactsWelsh())
                    .withCaseMarkers(matchedProsecutionCase.getCaseMarkers())
                    .withTrialReceiptType(matchedProsecutionCase.getTrialReceiptType())
                    .build());

        });
        return listOfProsecutionCase;
    }

    private static LocalDate getNoticeDate(final SjpReferral sjpReferral) {
        return sjpReferral.getNoticeDate();
    }

    private static LocalDate getReferralDate(final SjpReferral sjpReferral) {
        return sjpReferral.getReferralDate();
    }

    private static String getProsecutionAuthorityCode(final List<ProsecutionCase> prosecutionCases) {
        return prosecutionCases.get(0).getProsecutionCaseIdentifier().getProsecutionAuthorityCode();
    }

    private static String getDefendantPostcode(final List<ProsecutionCase> prosecutionCases) {
        final Optional<Defendant> defendant = ofNullable(prosecutionCases.get(0).getDefendants().get(0));
        final Optional<PersonDefendant> personDefendant;
        final Optional<LegalEntityDefendant> legalEntityDefendant;

        if (defendant.isPresent()) {
            personDefendant = ofNullable(defendant.get().getPersonDefendant());
            legalEntityDefendant = ofNullable(defendant.get().getLegalEntityDefendant());
            if (personDefendant.isPresent()) {
                final Address address = getRequiredField(personDefendant.get().getPersonDetails().getAddress(), "Address is missing for personDefendant");
                final String postcode = getRequiredField(address.getPostcode(), POSTCODE_IS_MISSING + " personDefendant");
                return postcode.split(" ")[0];
            } else if (legalEntityDefendant.isPresent()) {
                final Address address = getRequiredField(legalEntityDefendant.get().getOrganisation().getAddress(), "Address is missing for legalEntityDefendant");
                final String postcode = getRequiredField(address.getPostcode(), POSTCODE_IS_MISSING + " legalEntityDefendant");
                return postcode.split(" ")[0];
            }
        }
        throw new MissingRequiredFieldException("Defendant is missing");
    }

    private static <T> T getRequiredField(final T field, final String message) {
        if (isNull(field)) {
            throw new MissingRequiredFieldException(message);
        }
        return field;
    }

    /**
     * earliestDate = add 28 days to the notice date earliest lead date = add 14 days to the
     * referral date Earliest court date is earliest date or earliest lead date, whichever is the
     * latest
     */
    private LocalDate calculateEarliestHearingDate(final LocalDate noticeDate, final LocalDate referralDate) {

        final LocalDate earliestDate = noticeDate.plusDays(28);
        final LocalDate earliestLeadDate = referralDate.plusDays(14);

        if (earliestDate.isAfter(earliestLeadDate)) {
            return earliestDate;
        }
        return earliestLeadDate;
    }
}
