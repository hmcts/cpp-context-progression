package uk.gov.justice.api.resource.utils.payload;

import java.util.Set;

import javax.json.Json;
import javax.json.JsonArray;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

/**
 * Reduces the size of the payload sent to the document generator for the RecordSheet
 * template. Judicial results carry 30+ fields (prompts, nextHearing, clerk and amendment
 * metadata) but RecordSheetTemplate.docx only references resultText, category and
 * orderedDate. Large cases produce multi-megabyte payloads that make the synchronous
 * Docmosis render exceed the gateway timeout, so everything the template never reads is
 * stripped here. Must run after all transformers (ResultTextHelper and the
 * *WithAmendments builders read the full result pre-render).
 */
public class RecordSheetPayloadSlimmer {

    private static final Set<String> RESULT_ARRAY_KEYS = Set.of("results", "defendantResults", "applicationResults");
    private static final Set<String> RESULT_FIELDS_USED_BY_TEMPLATE = Set.of("resultText", "category", "orderedDate");
    private static final String RESULT = "result";

    public JsonObject slim(final JsonObject payload) {
        return slimObject(payload);
    }

    private JsonObject slimObject(final JsonObject jsonObject) {
        final JsonObjectBuilder builder = Json.createObjectBuilder();
        jsonObject.forEach((key, value) -> builder.add(key, slimValue(key, value)));
        return builder.build();
    }

    private JsonValue slimValue(final String key, final JsonValue value) {
        if (value instanceof JsonObject jsonObject) {
            return RESULT.equals(key) ? pruneJudicialResult(jsonObject) : slimObject(jsonObject);
        }
        if (value instanceof JsonArray jsonArray) {
            return slimArray(key, jsonArray);
        }
        return value;
    }

    private JsonArray slimArray(final String key, final JsonArray jsonArray) {
        final JsonArrayBuilder builder = Json.createArrayBuilder();
        for (final JsonValue element : jsonArray) {
            if (element instanceof JsonObject jsonObject) {
                // result arrays hold either wrappers ({result: {...}}) or bare judicial results
                if (RESULT_ARRAY_KEYS.contains(key) && !jsonObject.containsKey(RESULT)) {
                    builder.add(pruneJudicialResult(jsonObject));
                } else {
                    builder.add(slimObject(jsonObject));
                }
            } else if (element instanceof JsonArray nestedArray) {
                builder.add(slimArray(key, nestedArray));
            } else {
                builder.add(element);
            }
        }
        return builder.build();
    }

    private JsonObject pruneJudicialResult(final JsonObject result) {
        final JsonObjectBuilder builder = Json.createObjectBuilder();
        result.forEach((key, value) -> {
            if (RESULT_FIELDS_USED_BY_TEMPLATE.contains(key)) {
                builder.add(key, value);
            }
        });
        return builder.build();
    }
}
