package uk.gov.moj.cpp.progression.command.service;

import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.moj.cpp.progression.listing.common.service.CourtScheduleService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import javax.inject.Inject;
import javax.json.JsonObject;
import javax.ws.rs.InternalServerErrorException;
import javax.ws.rs.core.Response;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WeekCommencingSessionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WeekCommencingSessionService.class);
    private static final String COURT_SCHEDULES = "courtSchedules";
    private static final String COURT_SCHEDULE_ID = "courtScheduleId";
    private static final String IS_WEEK_COMMENCING = "isWeekCommencing";
    private static final String JURISDICTION_TYPE = "jurisdictionType";
    private static final String CROWN = "CROWN";
    private static final String WEEK_COMMENCING_DATE = "weekCommencingDate";
    private static final String START_DATE = "startDate";
    private static final String BOOKED_SLOTS = "bookedSlots";
    private static final String START_TIME = "startTime";
    private static final ZoneId UK_TIME_ZONE = ZoneId.of("Europe/London");

    @Inject
    private CourtScheduleService courtScheduleService;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    public JsonObject withWeekCommencingDate(final JsonObject hearingRequest) {
        if (!CROWN.equals(hearingRequest.getString(JURISDICTION_TYPE, null))) {
            return hearingRequest;
        }
        final List<JsonObject> bookedSlots = getBookedSlotsWithCourtScheduleId(hearingRequest);
        final List<String> weekCommencingSessionIds = getWeekCommencingSessionIds(
                bookedSlots.stream().map(bookedSlot -> bookedSlot.getString(COURT_SCHEDULE_ID)).toList());
        return bookedSlots.stream()
                .filter(bookedSlot -> weekCommencingSessionIds.contains(bookedSlot.getString(COURT_SCHEDULE_ID)))
                .findFirst()
                .map(bookedSlot -> createObjectBuilder(hearingRequest)
                        .add(WEEK_COMMENCING_DATE, createObjectBuilder()
                                .add(START_DATE, toUkLocalDate(bookedSlot.getString(START_TIME)).toString()))
                        .build())
                .orElse(hearingRequest);
    }

    public List<String> getWeekCommencingSessionIds(final List<String> courtScheduleIds) {
        if (courtScheduleIds.isEmpty()) {
            return List.of();
        }

        final List<JsonObject> courtSchedules = getCourtSchedulesByIds(courtScheduleIds);
        if (courtSchedules.size() < courtScheduleIds.stream().distinct().count()) {
            LOGGER.warn("Court scheduler returned {} court schedules for ids {}", courtSchedules.size(), courtScheduleIds);
        }

        return courtSchedules.stream()
                .filter(courtSchedule -> courtSchedule.getBoolean(IS_WEEK_COMMENCING, false))
                .map(courtSchedule -> courtSchedule.getString(COURT_SCHEDULE_ID))
                .toList();
    }

    private static LocalDate toUkLocalDate(final String startTime) {
        return ZonedDateTime.parse(startTime).withZoneSameInstant(UK_TIME_ZONE).toLocalDate();
    }

    private List<JsonObject> getBookedSlotsWithCourtScheduleId(final JsonObject hearingRequest) {
        if (!hearingRequest.containsKey(BOOKED_SLOTS) || hearingRequest.isNull(BOOKED_SLOTS)) {
            return List.of();
        }
        return hearingRequest.getJsonArray(BOOKED_SLOTS).getValuesAs(JsonObject.class).stream()
                .filter(bookedSlot -> !bookedSlot.getString(COURT_SCHEDULE_ID, "").isBlank())
                .toList();
    }

    private List<JsonObject> getCourtSchedulesByIds(final List<String> courtScheduleIds) {
        final Response response = courtScheduleService.getCourtSchedulesById(courtScheduleIds);
        if (response.getStatus() != Response.Status.OK.getStatusCode()) {
            throw new InternalServerErrorException("Court schedules by id endpoint returned an error");
        }

        final JsonObject responseJson = objectToJsonObjectConverter.convert(response.getEntity());
        if (!responseJson.containsKey(COURT_SCHEDULES) || responseJson.isNull(COURT_SCHEDULES)) {
            return List.of();
        }
        return responseJson.getJsonArray(COURT_SCHEDULES).getValuesAs(JsonObject.class);
    }
}
