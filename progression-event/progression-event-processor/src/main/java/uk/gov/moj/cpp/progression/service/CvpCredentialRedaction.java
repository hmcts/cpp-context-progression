package uk.gov.moj.cpp.progression.service;

import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import java.util.Set;

import javax.json.JsonArray;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

/**
 * Masks CVP joining details in a copy of the payload for logging.
 */
public final class CvpCredentialRedaction {

    static final String MASK = "***";

    private static final Set<String> CREDENTIAL_KEYS = Set.of("pin", "joiningLink", "telephoneNumber");

    private CvpCredentialRedaction() {
    }

    public static JsonObject redact(final JsonObject payload) {
        if (payload == null) {
            return null;
        }
        final JsonObjectBuilder builder = createObjectBuilder();
        payload.forEach((key, value) -> builder.add(key, CREDENTIAL_KEYS.contains(key) && value.getValueType() != JsonValue.ValueType.NULL
                ? createMask()
                : redactValue(value)));
        return builder.build();
    }

    private static JsonValue createMask() {
        return createObjectBuilder().add("v", MASK).build().get("v");
    }

    private static JsonValue redactValue(final JsonValue value) {
        switch (value.getValueType()) {
            case OBJECT:
                return redact((JsonObject) value);
            case ARRAY:
                final JsonArrayBuilder arrayBuilder = createArrayBuilder();
                ((JsonArray) value).forEach(item -> arrayBuilder.add(redactValue(item)));
                return arrayBuilder.build();
            default:
                return value;
        }
    }
}
