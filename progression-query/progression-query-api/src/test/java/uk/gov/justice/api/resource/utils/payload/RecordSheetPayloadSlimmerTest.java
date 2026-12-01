package uk.gov.justice.api.resource.utils.payload;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import java.io.StringReader;

import javax.json.Json;
import javax.json.JsonArray;
import javax.json.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class RecordSheetPayloadSlimmerTest {

    private static final String FULL_JUDICIAL_RESULT = """
            {
                "resultText": "Remanded in custody",
                "category": "FINAL",
                "orderedDate": "2026-09-01",
                "judicialResultId": "0b0d2f32-2b44-47bd-a505-6b7c1e1d5a1e",
                "judicialResultTypeId": "f0d2f32b-2b44-47bd-a505-6b7c1e1d5a1e",
                "label": "Remand",
                "isDeleted": false,
                "isAvailableForCourtExtract": true,
                "cjsCode": "4588",
                "courtClerk": {"firstName": "A", "lastName": "Clerk"},
                "delegatedPowers": {"firstName": "B", "lastName": "Power"},
                "nextHearing": {"courtCentre": {"id": "c6c3e6ec-84dc-4b2e-bd62-ac6b0b4b3a46"}, "listedStartDateTime": "2026-10-01T10:00:00Z"},
                "judicialResultPrompts": [{"label": "Prompt", "value": "Something", "courtExtract": "Y"}],
                "amendmentDate": "2026-09-02",
                "amendmentReason": "Slip rule",
                "lastSharedDateTime": "2026-09-01T16:00:00Z",
                "orderedHearingId": "d372f3a1-c87f-4f62-a275-1efee4f015c9"
            }
            """;

    private RecordSheetPayloadSlimmer slimmer;

    @BeforeEach
    public void setUp() {
        slimmer = new RecordSheetPayloadSlimmer();
    }

    @Test
    public void shouldPruneWrappedOffenceResultsToTemplateFields() {
        final JsonObject payload = jsonObject("""
                {
                    "defendant": {
                        "hearings": [{
                            "offences": [{
                                "offenceCode": "TTH105HY",
                                "wording": "No Travel Card",
                                "results": [{"result": %s, "amendments": [{"amendmentType": "DELETED"}]}]
                            }]
                        }]
                    }
                }
                """.formatted(FULL_JUDICIAL_RESULT));

        final JsonObject slimmed = slimmer.slim(payload);

        final JsonObject resultWrapper = slimmed.getJsonObject("defendant").getJsonArray("hearings").getJsonObject(0)
                .getJsonArray("offences").getJsonObject(0)
                .getJsonArray("results").getJsonObject(0);
        final JsonObject result = resultWrapper.getJsonObject("result");

        assertThat(result.keySet(), is(java.util.Set.of("resultText", "category", "orderedDate")));
        assertThat(result.getString("resultText"), is("Remanded in custody"));
        assertThat(result.getString("category"), is("FINAL"));
        assertThat(result.getString("orderedDate"), is("2026-09-01"));
        assertThat(resultWrapper.containsKey("amendments"), is(true));
    }

    @Test
    public void shouldPruneWrappedDefendantResultsAndApplicationResults() {
        final JsonObject payload = jsonObject("""
                {
                    "defendant": {
                        "hearings": [{
                            "defendantResults": [{"result": %s}],
                            "courtApplications": [{
                                "applicationType": "Breach of a community order",
                                "applicationResults": [{"result": %s}]
                            }]
                        }]
                    }
                }
                """.formatted(FULL_JUDICIAL_RESULT, FULL_JUDICIAL_RESULT));

        final JsonObject slimmed = slimmer.slim(payload);
        final JsonObject hearing = slimmed.getJsonObject("defendant").getJsonArray("hearings").getJsonObject(0);

        final JsonObject defendantResult = hearing.getJsonArray("defendantResults").getJsonObject(0).getJsonObject("result");
        assertThat(defendantResult.keySet(), is(java.util.Set.of("resultText", "category", "orderedDate")));

        final JsonObject application = hearing.getJsonArray("courtApplications").getJsonObject(0);
        assertThat(application.getString("applicationType"), is("Breach of a community order"));
        final JsonObject applicationResult = application.getJsonArray("applicationResults").getJsonObject(0).getJsonObject("result");
        assertThat(applicationResult.keySet(), is(java.util.Set.of("resultText", "category", "orderedDate")));
    }

    @Test
    public void shouldPruneBareJudicialResultArrays() {
        final JsonObject payload = jsonObject("""
                {
                    "defendant": {
                        "results": [%s],
                        "offences": [{"results": [%s]}]
                    }
                }
                """.formatted(FULL_JUDICIAL_RESULT, FULL_JUDICIAL_RESULT));

        final JsonObject slimmed = slimmer.slim(payload);

        final JsonObject defendantResult = slimmed.getJsonObject("defendant").getJsonArray("results").getJsonObject(0);
        assertThat(defendantResult.keySet(), is(java.util.Set.of("resultText", "category", "orderedDate")));

        final JsonObject offenceResult = slimmed.getJsonObject("defendant").getJsonArray("offences").getJsonObject(0)
                .getJsonArray("results").getJsonObject(0);
        assertThat(offenceResult.keySet(), is(java.util.Set.of("resultText", "category", "orderedDate")));
    }

    @Test
    public void shouldPreserveAllFieldsReferencedByTheTemplate() {
        final JsonObject payload = jsonObject("""
                {
                    "caseReference": "04ZL2060322",
                    "extractType": "RecordSheet",
                    "defendant": {
                        "name": "John Smith",
                        "remandStatus": "Remanded in custody",
                        "address": {"address1": "1 High St", "postcode": "AB1 2CD"},
                        "hearings": [{
                            "type": "Sentence",
                            "jurisdictionType": "CROWN",
                            "allOffencesProceedingsConcluded": true,
                            "courtCentre": {"name": "Leeds Crown Court"},
                            "hearingDays": [{"day": "2026-09-01"}],
                            "crownCourtDecisions": {"judiciaryNamesByRole": [{"role": "Judge", "names": ["HHJ Test"]}]},
                            "defenceCounsels": [{"name": "Ms Counsel", "attendanceDays": [{"day": "2026-09-01", "attendanceType": "In person"}]}],
                            "offences": [{
                                "count": 1,
                                "orderIndex": 1,
                                "offenceCode": "TTH105HY",
                                "offenceTitle": "Theft",
                                "offenceLegislation": "Theft Act 1968",
                                "wording": "Stole a bicycle",
                                "startDate": "2026-01-01",
                                "proceedingsConcluded": true,
                                "pleas": [{"pleaDate": "2026-05-01", "description": "Guilty"}],
                                "verdicts": [{"verdictDate": "2026-06-01", "verdictType": {"category": "Guilty"}}],
                                "allocationDecision": {"motReasonDescription": "Defendant chose trial"},
                                "results": [{"result": %s}]
                            }],
                            "courtApplications": [{
                                "applicationType": "Breach",
                                "applicationLegislation": "Some Act",
                                "applicationDate": "2026-07-01",
                                "applicationParticulars": "Particulars",
                                "courtOrders": [{
                                    "canBeSubjectOfBreachProceedings": true,
                                    "courtOrderOffences": [{"offenceTitle": "Theft", "resultTextList": ["Fined 100"]}]
                                }]
                            }]
                        }],
                        "defenceOrganisations": [{
                            "associationStartDate": "2026-01-01",
                            "defenceOrganisation": {"organisation": {"name": "Law Firm", "address": {"address1": "2 Law St", "postcode": "XY9 8ZW"}}}
                        }]
                    }
                }
                """.formatted(FULL_JUDICIAL_RESULT));

        final JsonObject slimmed = slimmer.slim(payload);

        assertThat(slimmed.getString("caseReference"), is("04ZL2060322"));
        final JsonObject defendant = slimmed.getJsonObject("defendant");
        assertThat(defendant.getString("remandStatus"), is("Remanded in custody"));

        final JsonObject hearing = defendant.getJsonArray("hearings").getJsonObject(0);
        assertThat(hearing.getString("type"), is("Sentence"));
        assertThat(hearing.getString("jurisdictionType"), is("CROWN"));
        assertThat(hearing.getBoolean("allOffencesProceedingsConcluded"), is(true));
        assertThat(hearing.getJsonObject("courtCentre").getString("name"), is("Leeds Crown Court"));
        assertThat(hearing.getJsonObject("crownCourtDecisions").getJsonArray("judiciaryNamesByRole").getJsonObject(0).getString("role"), is("Judge"));

        final JsonObject offence = hearing.getJsonArray("offences").getJsonObject(0);
        assertThat(offence.getInt("count"), is(1));
        assertThat(offence.getString("wording"), is("Stole a bicycle"));
        assertThat(offence.getBoolean("proceedingsConcluded"), is(true));
        assertThat(offence.getJsonArray("pleas").getJsonObject(0).getString("description"), is("Guilty"));
        assertThat(offence.getJsonArray("verdicts").getJsonObject(0).getJsonObject("verdictType").getString("category"), is("Guilty"));
        assertThat(offence.getJsonObject("allocationDecision").getString("motReasonDescription"), is("Defendant chose trial"));

        final JsonObject courtOrder = hearing.getJsonArray("courtApplications").getJsonObject(0).getJsonArray("courtOrders").getJsonObject(0);
        assertThat(courtOrder.getBoolean("canBeSubjectOfBreachProceedings"), is(true));
        final JsonArray resultTextList = courtOrder.getJsonArray("courtOrderOffences").getJsonObject(0).getJsonArray("resultTextList");
        assertThat(resultTextList.getString(0), is("Fined 100"));

        final JsonObject defenceOrganisation = defendant.getJsonArray("defenceOrganisations").getJsonObject(0);
        assertThat(defenceOrganisation.getString("associationStartDate"), is("2026-01-01"));
        assertThat(defenceOrganisation.getJsonObject("defenceOrganisation").getJsonObject("organisation").getString("name"), is("Law Firm"));
    }

    @Test
    public void shouldSignificantlyReducePayloadWithManyResults() {
        final StringBuilder results = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            if (i > 0) {
                results.append(',');
            }
            results.append("{\"result\": ").append(FULL_JUDICIAL_RESULT).append('}');
        }
        final JsonObject payload = jsonObject("""
                {"defendant": {"hearings": [{"offences": [{"results": [%s]}]}]}}
                """.formatted(results));

        final JsonObject slimmed = slimmer.slim(payload);

        final int originalSize = payload.toString().length();
        final int slimmedSize = slimmed.toString().length();
        assertThat(slimmedSize < originalSize / 5, is(true));
    }

    private JsonObject jsonObject(final String json) {
        try (var reader = Json.createReader(new StringReader(json))) {
            return reader.readObject();
        }
    }
}
