package uk.gov.moj.cpp.progression.command;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.UUID.fromString;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static uk.gov.justice.core.courts.LinkType.STANDALONE;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_API;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.moj.cpp.progression.command.api.UserDetailsLoader.getAllowedHearingTypes;
import static uk.gov.moj.cpp.progression.command.api.UserDetailsLoader.isUserHasPermissionForApplicationTypeCode;

import uk.gov.justice.services.adapter.rest.exception.BadRequestException;
import uk.gov.justice.services.common.exception.ForbiddenRequestException;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.inject.Inject;
import javax.json.JsonObject;
import javax.json.JsonValue;

@ServiceComponent(COMMAND_API)
public class InitiateCourtApplicationProceedingsCommandApi {

    private static final Pattern URN_PATTERN = Pattern.compile("^[A-Z0-9]{11}$");
    private static final String LINK_TYPE = "linkType";
    public static final String COURT_APPLICATION = "courtApplication";
    private static final String BOOKING_TYPE_DETAILS = "bookingTypeDetails";
    private static final String VIDEO_CVP = "VIDCVP";
    private static final String TELEPHONE_CVP = "TELCVP";
    private static final Set<String> CVP_APPLICATION_TYPE_CODES = Set.of("MC80527", "MC80528", "MC80524");

    @Inject
    private Sender sender;

    @Inject
    private Requester requester;

    @Handles("progression.initiate-court-proceedings-for-application")
    public void initiateCourtApplicationProceedings(final JsonEnvelope command) {

        if (isUserNotAuthorised(command)) {
            throw new ForbiddenRequestException("User is not authorised to use this application type!");
        }

        validateInputsForApplication(command);

        this.sender.send(Envelope.envelopeFrom(metadataFrom(command.metadata()).withName("progression.command.initiate-court-proceedings-for-application").build(),
                command.payloadAsJsonObject()));
    }

    private void validateDefaultHearingType(final JsonEnvelope command) {
        final JsonObject payload = command.payloadAsJsonObject();
        final JsonObject courtApplication = payload.getJsonObject(COURT_APPLICATION);
        if (!standaloneApplication(courtApplication)) {
            return;
        }

        final String applicationTypeId = courtApplication.getJsonObject("type").getString("id");
        final List<UUID> allowedHearingTypes = getAllowedHearingTypes(command.metadata(), requester, applicationTypeId);
        if (isNotEmpty(allowedHearingTypes)) {
            final Optional<UUID> submittedHearingTypeId = submittedHearingTypeId(payload);
            if (!submittedHearingTypeId.isPresent() || !allowedHearingTypes.contains(submittedHearingTypeId.get())) {
                throw new BadRequestException("Hearing type must be one of the allowed hearing types for this application type!");
            }
        }
    }

    private Optional<UUID> submittedHearingTypeId(final JsonObject payload) {
        if (!payload.containsKey("courtHearing")) {
            return empty();
        }
        final JsonObject courtHearing = payload.getJsonObject("courtHearing");
        if (!courtHearing.containsKey("hearingType")) {
            return empty();
        }
        return of(fromString(courtHearing.getJsonObject("hearingType").getString("id")));
    }

    private void validateInputsForApplication(final JsonEnvelope command) {
        final JsonObject courtApplication = command.payloadAsJsonObject().getJsonObject(COURT_APPLICATION);
        if (standaloneApplication(courtApplication) && courtApplication.containsKey("applicationReference") && isNotValidUrn(courtApplication.getString("applicationReference"))) {
            throw new BadRequestException("Entered URN is not valid!");
        }
        validateDefaultHearingType(command);
        validateCvpBooking(command.payloadAsJsonObject(), courtApplication);
    }

    /**
     * CVP booking type and joining details: STAT DEC and reopen only; VIDCVP needs link + PIN, TELCVP needs number + PIN.
     */
    private static void validateCvpBooking(final JsonObject payload, final JsonObject courtApplication) {
        final String bookingType = bookingType(payload);
        if ((isCvp(bookingType) || payload.containsKey(BOOKING_TYPE_DETAILS))
                && !CVP_APPLICATION_TYPE_CODES.contains(courtApplication.getJsonObject("type").getString("code", null))) {
            throw new BadRequestException("CVP booking type and joining details are only allowed on STAT DEC and reopen applications!");
        }
        if (isCvp(bookingType)) {
            final JsonObject details = joiningDetails(payload);
            for (final String field : cvpRequiredFields(bookingType)) {
                if (isBlank(details.getString(field, null))) {
                    throw new BadRequestException(bookingType + " booking requires " + field + "!");
                }
            }
        }
    }

    private static boolean isCvp(final String bookingType) {
        return VIDEO_CVP.equals(bookingType) || TELEPHONE_CVP.equals(bookingType);
    }

    private static List<String> cvpRequiredFields(final String bookingType) {
        return VIDEO_CVP.equals(bookingType) ? List.of("joiningLink", "pin") : List.of("telephoneNumber", "pin");
    }

    private static String bookingType(final JsonObject payload) {
        return payload.containsKey("courtHearing") ? payload.getJsonObject("courtHearing").getString("bookingType", null) : null;
    }

    private static JsonObject joiningDetails(final JsonObject payload) {
        return payload.containsKey(BOOKING_TYPE_DETAILS) ? payload.getJsonObject(BOOKING_TYPE_DETAILS) : JsonValue.EMPTY_JSON_OBJECT;
    }

    private boolean standaloneApplication(final JsonObject courtApplication) {
        return STANDALONE.toString().equals(courtApplication.getJsonObject("type").getString(LINK_TYPE));
    }

    private boolean isNotValidUrn(final String applicationReference) {
        return !URN_PATTERN.matcher(applicationReference).matches();
    }

    private boolean isUserNotAuthorised(final JsonEnvelope command) {
        final String applicationTypeCode = command.payloadAsJsonObject().getJsonObject(COURT_APPLICATION).getJsonObject("type").getString("code");
        return !isUserHasPermissionForApplicationTypeCode(command.metadata(), requester, applicationTypeCode);
    }

    @Handles("progression.edit-court-proceedings-for-application")
    public void editCourtApplicationProceedings(final JsonEnvelope command) {
        this.sender.send(Envelope.envelopeFrom(metadataFrom(command.metadata()).withName("progression.command.edit-court-proceedings-for-application").build(),
                command.payloadAsJsonObject()));
    }

    @Handles("progression.add-breach-application")
    public void addBreachApplication(final JsonEnvelope command) {
        this.sender.send(Envelope.envelopeFrom(metadataFrom(command.metadata()).withName("progression.command.add-breach-application").build(),
                command.payloadAsJsonObject()));
    }

}
