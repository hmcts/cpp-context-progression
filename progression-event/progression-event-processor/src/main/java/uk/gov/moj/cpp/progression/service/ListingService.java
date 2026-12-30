package uk.gov.moj.cpp.progression.service;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.Optional.empty;
import static java.util.Optional.ofNullable;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.moj.cpp.progression.service.MetadataUtil.metadataWithNewActionName;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.core.courts.CommittingCourt;
import uk.gov.justice.core.courts.HearingListingNeeds;
import uk.gov.justice.core.courts.HearingUnscheduledListingNeeds;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.ListCourtHearing;
import uk.gov.justice.core.courts.ListUnscheduledCourtHearing;
import uk.gov.justice.core.courts.ListUnscheduledNextHearings;
import uk.gov.justice.listing.courts.ListNextHearings;
import uk.gov.justice.listing.courts.ListNextHearingsV3;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.progression.listing.domain.Hearing;
import uk.gov.moj.cpp.progression.listing.domain.ListedCase;
import uk.gov.moj.cpp.progression.listing.domain.Offence;
import uk.gov.moj.cpp.progression.processor.CasesReferredToCourtProcessor;
import uk.gov.moj.cpp.progression.service.dto.HearingList;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.json.Json;
import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ListingService {

    private static final String LISTING_COMMAND_SEND_CASE_FOR_LISTING = "listing.command.list-court-hearing";
    private static final String LISTING_COMMAND_SEND_LIST_NEXT_HEARINGS = "listing.list-next-hearings-v2";
    private static final String LISTING_COMMAND_SEND_UNSCHEDULED_COURT_HEARING = "listing.command.list-unscheduled-court-hearing";
    private static final String LISTING_COMMAND_SEND_UNSCHEDULED_NEXT_COURT_HEARINGS = "listing.list-unscheduled-next-hearings";
    private static final String LISTING_SEARCH_HEARING = "listing.search.hearing";
    private static final String LISTING_ANY_ALLOCATION_SEARCH_HEARINGS = "listing.any-allocation.search.hearings";
    private static final String LISTING_SEARCH_HEARING_SLOTS = "listing.search.hearing.slots";
    private static final int HEARING_SLOTS_SEARCH_PAGE_SIZE = 20;

    private static final Logger LOGGER = LoggerFactory.getLogger(CasesReferredToCourtProcessor.class.getCanonicalName());

    @Inject
    @ServiceComponent(EVENT_PROCESSOR)
    private Sender sender;

    @Inject
    @ServiceComponent(EVENT_PROCESSOR)
    private Requester requester;

    @Inject
    private UtcClock utcClock;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    public void listCourtHearing(final JsonEnvelope jsonEnvelope, final ListCourtHearing listCourtHearing) {
        final JsonObject listCourtHearingJson = objectToJsonObjectConverter.convert(listCourtHearing);
        LOGGER.info("Posting Send Case For Listing to listing for hearings {}",
                ofNullable(listCourtHearing.getHearings()).orElseGet(List::of).stream().map(HearingListingNeeds::getId).toList());
        sender.send(Enveloper.envelop(listCourtHearingJson).withName(LISTING_COMMAND_SEND_CASE_FOR_LISTING).withMetadataFrom(jsonEnvelope));
    }

    public void listNextCourtHearings(final JsonEnvelope jsonEnvelope, final ListNextHearings listNextHearings) {
        final JsonObject nextHearingsJson = objectToJsonObjectConverter.convert(listNextHearings);

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Posting next hearings to listing for hearing '{}' ", listNextHearings.getHearingId());
        }

        sender.send(Enveloper.envelop(nextHearingsJson).withName(LISTING_COMMAND_SEND_LIST_NEXT_HEARINGS).withMetadataFrom(jsonEnvelope));
    }

    public void listNextCourtHearings(final JsonEnvelope jsonEnvelope, final ListNextHearingsV3 listNextHearings) {

        // Sent as is: listing re-lists a re-share from bookingReferencesWithCourtScheduleIds when the
        // booking no longer resolves, so it must not be stripped.
        final JsonObject nextHearingsJson = objectToJsonObjectConverter.convert(listNextHearings);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Posting next hearings to listing for hearing V3 '{}' ", listNextHearings.getHearingId());
        }
        sender.send(Enveloper.envelop(nextHearingsJson).withName(LISTING_COMMAND_SEND_LIST_NEXT_HEARINGS).withMetadataFrom(jsonEnvelope));
    }

    public void listUnscheduledHearings(final JsonEnvelope jsonEnvelope, final ListUnscheduledCourtHearing listUnscheduledCourtHearing) {
        final JsonObject payloadJson = objectToJsonObjectConverter.convert(listUnscheduledCourtHearing);
        LOGGER.info("Posting UnscheduledCourtHearing to listing for hearings {}",
                ofNullable(listUnscheduledCourtHearing.getHearings()).orElseGet(List::of).stream().map(HearingUnscheduledListingNeeds::getId).toList());
        sender.send(Enveloper.envelop(payloadJson).withName(LISTING_COMMAND_SEND_UNSCHEDULED_COURT_HEARING).withMetadataFrom(jsonEnvelope));
    }

    public void listUnscheduledNextHearings(final JsonEnvelope jsonEnvelope, final ListUnscheduledNextHearings listUnscheduledNextHearings) {
        LOGGER.info("Posting listUnscheduledNextHearings to listing for hearing '{}' ", listUnscheduledNextHearings.getHearingId());

        final JsonObject payloadJson = objectToJsonObjectConverter.convert(listUnscheduledNextHearings);
        sender.send(Enveloper.envelop(payloadJson).withName(LISTING_COMMAND_SEND_UNSCHEDULED_NEXT_COURT_HEARINGS).withMetadataFrom(jsonEnvelope));
    }

    public List<UUID> getShadowListedOffenceIds(final JsonEnvelope jsonEnvelope, final UUID hearingId) {
        final Set<UUID> shadowListedOffenceIds = new HashSet<>();
        final Metadata metadata = metadataWithNewActionName(jsonEnvelope.metadata(), LISTING_SEARCH_HEARING);
        final JsonObject jsonPayLoad = createObjectBuilder()
                .add("id", hearingId.toString())
                .build();
        final Hearing hearingListed = requester.requestAsAdmin(envelopeFrom(metadata, jsonPayLoad), Hearing.class).payload();
        ofNullable(hearingListed).ifPresent(hearing ->
                ofNullable(hearing.getListedCases()).ifPresent(listedCases -> {
                    final List<ListedCase> shadowListedCases = listedCases.stream()
                            .filter(listedCase -> ofNullable(listedCase.getShadowListed()).isPresent() && listedCase.getShadowListed().orElse(Boolean.FALSE))
                            .collect(Collectors.toList());

                    shadowListedCases.stream()
                            .forEach(listedCase ->
                                    listedCase.getDefendants().stream().forEach(defendant ->
                                            defendant.getOffences().stream()
                                                    .forEach(offence -> shadowListedOffenceIds.add(offence.getId()))));

                    listedCases.stream()
                            .filter(listedCase -> !shadowListedCases.contains(listedCase))
                            .forEach(listedCase ->
                                    listedCase.getDefendants().stream().forEach(defendant ->
                                            defendant.getOffences().stream()
                                                    .filter(offence -> ofNullable(offence.getShadowListed()).isPresent() && offence.getShadowListed().orElse(Boolean.FALSE))
                                                    .forEach(offence -> shadowListedOffenceIds.add(offence.getId()))));
                })
        );
        return shadowListedOffenceIds.stream().collect(Collectors.toList());
    }

    public List<Hearing> getFutureHearings(final JsonEnvelope jsonEnvelope, final String caseUrn) {
        final Metadata metadata = metadataWithNewActionName(jsonEnvelope.metadata(), LISTING_ANY_ALLOCATION_SEARCH_HEARINGS);
        final LocalDate startDate = utcClock.now().toLocalDate();
        final JsonObject jsonPayLoad = createObjectBuilder()
                .add("caseUrn", caseUrn)
                .add("startDate", startDate.toString())
                .build();
        final HearingList hearingListed = requester.requestAsAdmin(envelopeFrom(metadata, jsonPayLoad), HearingList.class).payload();

        if (hearingListed == null || hearingListed.getHearings() == null) {
            return Collections.emptyList();
        }
        return hearingListed.getHearings().stream()
                .filter(hearing -> hearing.getHearingDays() != null && hearing.getHearingDays().stream()
                        .anyMatch(hearingDay -> hearingDay.getStartTime().compareTo(utcClock.now()) >= 0))
                .collect(Collectors.toList());
    }

    /**
     * Searches for an available Enforcement hearing slot. {@code courtRoomId}, when present,
     * constrains the search to that one specific courtroom (Courtscheduler's {@code courtRoomId}
     * filter) rather than any courtroom within {@code ouCode} - used when the caller already knows
     * a genuinely-requested specific courtroom must be matched exactly, with no fallback to a
     * different room. {@code exactHearingStartDateTime}, when present, additionally constrains the
     * search to a session whose window contains it - Listing/Courtscheduler's own range-containment
     * filter (wire param {@code hearingStartTime}, matched against the session's start/end time),
     * used for a single specific dateOfHearing+timeOfHearing submission, where the slot must
     * genuinely cover that exact time rather than merely exist somewhere in the date range.
     */
    public Optional<AvailableHearingSlot> findAvailableHearingSlot(final JsonEnvelope jsonEnvelope,
                                                                    final String ouCode,
                                                                    final JurisdictionType jurisdictionType,
                                                                    final String businessType,
                                                                    final String panel,
                                                                    final LocalDate sessionStartDate,
                                                                    final LocalDate sessionEndDate,
                                                                    final String courtRoomId,
                                                                    final ZonedDateTime exactHearingStartDateTime) {
        int pageNumber = 1;
        while (true) {
            final Metadata metadata = metadataWithNewActionName(jsonEnvelope.metadata(), LISTING_SEARCH_HEARING_SLOTS);
            final JsonObjectBuilder jsonPayLoadBuilder = Json.createObjectBuilder()
                    .add("ouCode", ouCode)
                    .add("jurisdiction", jurisdictionType.name())
                    .add("businessType", businessType)
                    .add("panel", panel)
                    .add("sessionStartDate", sessionStartDate.toString())
                    .add("sessionEndDate", sessionEndDate.toString())
                    .add("pageSize", String.valueOf(HEARING_SLOTS_SEARCH_PAGE_SIZE))
                    .add("pageNumber", String.valueOf(pageNumber));
            if (nonNull(courtRoomId)) {
                jsonPayLoadBuilder.add("courtRoomId", courtRoomId);
            }
            if (nonNull(exactHearingStartDateTime)) {
                jsonPayLoadBuilder.add("hearingStartTime", exactHearingStartDateTime.toString());
            }
            final JsonObject jsonPayLoad = jsonPayLoadBuilder.build();
            final JsonObject response = requester.requestAsAdmin(envelopeFrom(metadata, jsonPayLoad), JsonObject.class).payload();

            if (isNull(response) || !response.containsKey("hearingSlots")) {
                return empty();
            }

            final Optional<AvailableHearingSlot> availableSlot = response.getJsonArray("hearingSlots").stream()
                    .map(JsonValue::asJsonObject)
                    .filter(hearingSlot -> hearingSlot.getInt("availableSlots", 0) > 0)
                    .map(ListingService::toAvailableHearingSlot)
                    .flatMap(Optional::stream)
                    .findFirst();

            if (availableSlot.isPresent()) {
                return availableSlot;
            }

            final int pageCount = response.getInt("pageCount", 1);
            if (pageNumber >= pageCount) {
                return empty();
            }
            pageNumber++;
        }
    }

    /**
     * The caller already establishes genuine capacity via the hearingSlot's top-level
     * availableSlots (max_slot minus total bookings across the WHOLE session, computed in
     * Courtscheduler's SQL) before this is called - capacity in this domain is session-wide, not
     * per hour, and Courtscheduler exposes no per-bucket capacity/max field at all. Each
     * slotStartTimes[] entry's own count is NOT a measure of remaining availability - Courtscheduler
     * computes it as the amount ALREADY BOOKED in that specific hour window (summed from
     * allocated_listings; see CourtScheduleRepositoryImpl#getSlotStartTimes in
     * cpp-context-listing-courtscheduler). A fully-open session with zero existing bookings
     * therefore has count=0 in every bucket - filtering on count > 0 rejected genuinely available
     * sessions outright (a live bug: a fully-open ENF_AUTO session with 20/20 available_slot was
     * reported as having no available slot at all). Once the session itself has room, any bucket
     * is a legitimate candidate start time; the earliest one is used.
     */
    private static Optional<AvailableHearingSlot> toAvailableHearingSlot(final JsonObject hearingSlot) {
        final String courtRoomId = hearingSlot.getString("courtRoomId");
        final String courtScheduleId = hearingSlot.getString("courtScheduleId", null);
        final JsonArray slotStartTimes = hearingSlot.getJsonArray("slotStartTimes");
        if (slotStartTimes == null || slotStartTimes.isEmpty()) {
            return empty();
        }
        final JsonObject earliestSlotStartTime = slotStartTimes.getJsonObject(0);
        return Optional.of(new AvailableHearingSlot(courtRoomId, ZonedDateTime.parse(earliestSlotStartTime.getString("sessionStartTime")), courtScheduleId));
    }

    public Optional<CommittingCourt> getCommittingCourt(final JsonEnvelope jsonEnvelope, final UUID hearingId) {

        final Hearing hearingListed = searchHearing(jsonEnvelope, hearingId);

        final CommittingCourt.Builder builder = CommittingCourt.committingCourt();

        if (nonNull(hearingListed) && nonNull(hearingListed.getListedCases())) {
            extractCommittingCourt(hearingListed, builder);
        }

        final CommittingCourt committingCourt = builder.build();

        if (nonNull(committingCourt.getCourtCentreId())) {
            LOGGER.info("Committing court found with ID: {}", committingCourt.getCourtCentreId());
        }
        return nonNull(committingCourt.getCourtHouseCode()) ? Optional.of(committingCourt) : empty();
    }

    private Hearing searchHearing(final JsonEnvelope jsonEnvelope, final UUID hearingId) {
        final Metadata metadata = metadataWithNewActionName(jsonEnvelope.metadata(), LISTING_SEARCH_HEARING);
        final JsonObject jsonPayLoad = createObjectBuilder()
                .add("id", hearingId.toString())
                .build();
        return requester.requestAsAdmin(envelopeFrom(metadata, jsonPayLoad), Hearing.class).payload();
    }

    @SuppressWarnings("squid:S3655")
    private void extractCommittingCourt(final Hearing hearingListed, final CommittingCourt.Builder builder) {

        if (nonNull(hearingListed)) {
            hearingListed.getListedCases().forEach(lc ->
                    lc.getDefendants().forEach(ld -> {
                        final Offence offence = ld.getOffences()
                                .stream()
                                .filter(lo -> nonNull(lo.getCommittingCourt()) && lo.getCommittingCourt().isPresent())
                                .findFirst()
                                .orElse(null);

                        if (nonNull(offence) && offence.getCommittingCourt().isPresent()) {
                            final uk.gov.moj.cpp.progression.listing.domain.CommittingCourt committingCourt = offence.getCommittingCourt().get();
                            builder.withCourtCentreId(committingCourt.getCourtCentreId())
                                    .withCourtHouseType(JurisdictionType.MAGISTRATES)
                                    .withCourtHouseShortName(committingCourt.getCourtHouseShortName().get())
                                    .withCourtHouseCode(committingCourt.getCourtHouseCode().get())
                                    .withCourtHouseName(committingCourt.getCourtHouseName());
                        }

                    }));
        }
    }
}
