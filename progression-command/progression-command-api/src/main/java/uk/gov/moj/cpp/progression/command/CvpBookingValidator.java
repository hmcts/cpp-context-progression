package uk.gov.moj.cpp.progression.command;

import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.adapter.rest.exception.BadRequestException;

import java.util.List;
import java.util.Set;

import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonString;
import javax.json.JsonValue;

/**
 * CVP booking rules: only on STAT DEC and reopen applications; VIDCVP needs joiningLink and pin, TELCVP needs
 * telephoneNumber and pin. Details not for the selected type are dropped. Errors never include values.
 */
class CvpBookingValidator {

    static final String BOOKING_TYPE_DETAILS = "bookingTypeDetails";
    static final String VIDEO_CVP = "VIDCVP";
    static final String TELEPHONE_CVP = "TELCVP";

    private static final Set<String> CVP_APPLICATION_TYPE_CODES = Set.of("MC80527", "MC80528", "MC80524");
    private static final String JOINING_LINK = "joiningLink";
    private static final String TELEPHONE_NUMBER = "telephoneNumber";
    private static final String PIN = "pin";

    /**
     * @return the payload with bookingTypeDetails trimmed to the selected CVP type, or removed
     * @throws BadRequestException when the CVP rules are broken
     */
    JsonObject validateAndSanitise(final JsonObject payload) {
        final String bookingType = bookingType(payload);
        final boolean cvpBookingType = isCvp(bookingType);
        final boolean detailsPresent = payload.containsKey(BOOKING_TYPE_DETAILS);
        if (!cvpBookingType && !detailsPresent) {
            return payload;
        }
        if (!CVP_APPLICATION_TYPE_CODES.contains(applicationTypeCode(payload))) {
            throw new BadRequestException("CVP booking type and joining details are only allowed on STAT DEC and reopen applications!");
        }
        if (!cvpBookingType) {
            return withDetails(payload, null);
        }
        final JsonObject details = detailsPresent ? payload.getJsonObject(BOOKING_TYPE_DETAILS) : JsonValue.EMPTY_JSON_OBJECT;
        final List<String> requiredFields = VIDEO_CVP.equals(bookingType) ? List.of(JOINING_LINK, PIN) : List.of(TELEPHONE_NUMBER, PIN);
        final JsonObjectBuilder kept = createObjectBuilder();
        for (final String field : requiredFields) {
            if (isBlank(details, field)) {
                throw new BadRequestException(bookingType + " booking requires " + field + "!");
            }
            kept.add(field, details.getString(field));
        }
        return withDetails(payload, kept.build());
    }

    static boolean isCvp(final String bookingType) {
        return VIDEO_CVP.equals(bookingType) || TELEPHONE_CVP.equals(bookingType);
    }

    private static String bookingType(final JsonObject payload) {
        final JsonObject courtHearing = payload.containsKey("courtHearing") ? payload.getJsonObject("courtHearing") : null;
        return courtHearing != null ? courtHearing.getString("bookingType", null) : null;
    }

    private static String applicationTypeCode(final JsonObject payload) {
        return payload.getJsonObject("courtApplication").getJsonObject("type").getString("code", null);
    }

    private static boolean isBlank(final JsonObject details, final String field) {
        final JsonValue value = details.get(field);
        return !(value instanceof JsonString) || ((JsonString) value).getString().trim().isEmpty();
    }

    private static JsonObject withDetails(final JsonObject payload, final JsonObject details) {
        final JsonObjectBuilder builder = createObjectBuilder();
        payload.forEach((key, value) -> {
            if (!BOOKING_TYPE_DETAILS.equals(key)) {
                builder.add(key, value);
            }
        });
        if (details != null) {
            builder.add(BOOKING_TYPE_DETAILS, details);
        }
        return builder.build();
    }
}
