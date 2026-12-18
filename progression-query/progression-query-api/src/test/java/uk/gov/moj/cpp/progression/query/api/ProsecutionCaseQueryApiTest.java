package uk.gov.moj.cpp.progression.query.api;

import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.QueryClientTestBase.readJson;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.moj.cpp.progression.query.api.CourtDocumentQueryApi.CASE_ID;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;

import uk.gov.QueryClientTestBase;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.progression.query.ProsecutionCaseQuery;
import uk.gov.moj.cpp.progression.query.api.service.CourtOrderService;
import uk.gov.moj.cpp.progression.query.api.service.OrganisationService;
import uk.gov.moj.cpp.progression.query.api.service.RecordSheetService;
import uk.gov.moj.cpp.systemusers.ServiceContextSystemUserProvider;

import java.util.Optional;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class ProsecutionCaseQueryApiTest {

    private static final String JSON_CAAG_RESPONSE_JSON = "json/caagQueryResponse.json";
    private static final String JSON_CAAG_NO_DEFENDANTS_RESPONSE_JSON = "json/caagQueryNoDefendantsResponse.json";
    private static final String JSON_CAAG_EXPECTED_RESPONSE_JSON = "json/caagQueryResponse_expected.json";
    private static final String JSON_ASSOCIATED_CASE_DEFENDANTS_ORGANISATION_JSON = "json/associatedCaseDefendantsOrganisation.json";
    private static final String CAAG_PROSECUTION_QUERY = "progression.query.prosecutioncase.caag";

    private static final String PROSECUTION_CASE_QUERY_VIEW_JSON = "json/prosecutionCaseQueryResponse.json";
    private static final String PROSECUTION_CASE_QUERY_WITH_PROSECUTOR_VIEW_JSON = "json/prosecutionCaseQueryResponseWithProsecutor.json";
    private static final String PROSECUTION_CASE_QUERY_VIEW_MULTIPLE_DEFENDANTS_JSON = "json/prosecutionCaseQueryMultipleDefendantsResponse.json";
    private static final String DEFENDANT_WITH_COURT_ORDERS_JSON = "json/defendantWithCourtOrders.json";
    private static final String PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_JSON = "json/caseQueryApiWithCourtOrdersExpectedResponse.json";
    private static final String PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_AND_PROSECUTOR_JSON = "json/caseQueryApiWithCourtOrdersAndProsecutorExpectedResponse.json";
    private static final String PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_MULTIPLE_DEFENDANTS_JSON = "json/caseQueryApiWithCourtOrdersMultipleDefendantsExpectedResponse.json";
    private static final String PROSECUTION_CASE_QUERY_API_EXPECTED_WIT_NO_COURT_ORDERS_JSON = "json/caseQueryApiWithNoCourtOrdersExpectedResponse.json";
    private static final String CASE_QUERY_VIEW_JSON = "json/caseQueryResponse.json";
    private static final String PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY_JSON = "json/searchInActiveMigratedCasesQueryResponse.json";
    private static final String COTR_QUERY_VIEW_JSON = "json/cotrQueryResponse.json";
    private static final String CASE_QUERY_API_EXPECTED_JSON = "json/caseQueryExpectedResponse.json";
    private static final String PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY_EXPECTED_JSON = "json/searchInActiveMigratedCasesQueryResponse.json";
    private static final String COTR_QUERY_API_EXPECTED_JSON = "json/cotrQueryExpectedResponse.json";

    private static final String PROSECUTION_CASE_QUERY = "progression.query.prosecutioncase";
    private static final String PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY = "progression.query.search-inactive-migrated-cases";
    private static final String PROSECUTION_CASE_QUERY_V2 = "progression.query.prosecutioncase-v2";
    private static final String COTR_CASE_QUERY = "progression.query.cotr.details.prosecutioncase";
    private static final String PROSECUTION_CASE_QUERY_ACTIVE_APPLICATIONS_JSON  = "json/activeApplicationsOnCaseResponse.json";
    private static final String PROSECUTION_CASE_QUERY_DETAILS = "progression.query.prosecutioncase-details";
    private static final String GROUP_MEMBER_CASES_QUERY_DETAILS = "progression.query.group-member-cases";
    private static final String GROUP_MEMBER_CASES_QUERY_VIEW_JSON = "json/groupMemberCasesQueryResponse.json";



    @Mock
    private JsonEnvelope query;
    @Mock
    private JsonEnvelope response;

    @Mock
    private Requester requester;

    @Mock
    private ProsecutionCaseQuery prosecutionCaseQuery;

    @InjectMocks
    private ProsecutionCaseQueryApi prosecutionCaseQueryApi;

    @Mock
    private OrganisationService organisationService;

    @Mock
    private CourtOrderService courtOrderService;

    @Mock
    private RecordSheetService recordSheetService;

    @Mock
    private ServiceContextSystemUserProvider serviceContextSystemUserProvider;

    @Spy
    private JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectToObjectConverter(new ObjectMapperProducer().objectMapper());

    @Test
    public void shouldHandleGetCaseHearings() {
        when(prosecutionCaseQuery.getCaseHearings(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.getCaseHearings(query), equalTo(response));
    }

    @Test
    public void shouldHandleGetCaseDefendantHearings() {
        when(prosecutionCaseQuery.getCaseDefendantHearings(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.getCaseDefendantHearings(query), equalTo(response));
    }

    @Test
    public void shouldHandleSearchProsecutionCaseQuery() {
        when(prosecutionCaseQuery.searchCase(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchCaseProsecutionCase(query), equalTo(response));
    }

    @Test
    public void shouldHandleSearchProsecutorIdProsecutionAuthorityIdByCaseId() {
        when(prosecutionCaseQuery.searchProsecutorIdProsecutionAuthorityId(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchProsecutorIdProsecutionAuthorityIdByCaseId(query), equalTo(response));
    }

    @Test
    public void shouldHandleSearchForUserGroupsByMaterialId() {
        when(prosecutionCaseQuery.searchByMaterialId(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchForUserGroupsByMaterialId(query), equalTo(response));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithNoRecord() {

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonObject emptyPayload = createObjectBuilder().build();
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, emptyPayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(emptyPayload));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithCourtOrders() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = readJson(DEFENDANT_WITH_COURT_ORDERS_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseDetailsQuery() {
        final JsonObject prosecutionCasePayload = QueryClientTestBase.readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY_DETAILS, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        when(prosecutionCaseQuery.getProsecutionCaseDetails(query)).thenReturn(envelope);
        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCaseDetails(query);

        final JsonObject expectedProsecutionCaseResponse = QueryClientTestBase.readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WIT_NO_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleGroupMasterCaseDetailsQuery() {
        final JsonObject prosecutionCasePayload = QueryClientTestBase.readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY_DETAILS, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        when(prosecutionCaseQuery.getProsecutionMasterCaseDetails(query)).thenReturn(envelope);
        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getProsecutionMasterCaseDetails(query);

        final JsonObject expectedProsecutionCaseResponse = QueryClientTestBase.readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WIT_NO_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleGroupMemberCasesQuery() {
        final JsonObject prosecutionCasePayload = QueryClientTestBase.readJson(GROUP_MEMBER_CASES_QUERY_VIEW_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(GROUP_MEMBER_CASES_QUERY_DETAILS, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        when(prosecutionCaseQuery.getGroupMemberCases(query)).thenReturn(envelope);
        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.geGroupMemberCases(query);

        final JsonObject expectedProsecutionCaseResponse = QueryClientTestBase.readJson(GROUP_MEMBER_CASES_QUERY_VIEW_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithCourtOrdersMultipleDefendantIds() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_MULTIPLE_DEFENDANTS_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = readJson(DEFENDANT_WITH_COURT_ORDERS_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_MULTIPLE_DEFENDANTS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithNoCourtOrders() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = createObjectBuilder().build();

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WIT_NO_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithEmptyCourtOrders() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = createObjectBuilder().add("courtOrders", createArrayBuilder().build()).build();

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WIT_NO_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }


    @Test
    public void shouldHandleProsecutionCaseAtAGlanceWithRepresentation() {
        final JsonObject caagResponse = readJson(JSON_CAAG_RESPONSE_JSON, JsonObject.class);
        final JsonObject jsonObjectPayload = readJson(JSON_ASSOCIATED_CASE_DEFENDANTS_ORGANISATION_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(CAAG_PROSECUTION_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, caagResponse);

        when(prosecutionCaseQuery.getProsecutionCaseForCaseAtAGlance(query)).thenReturn(envelope);
        when(organisationService.getAssociatedCaseDefendantsWithOrganisationAddress(any(), any(), any())).thenReturn(jsonObjectPayload.getJsonObject("caseDefendantOrganisation"));
        final JsonEnvelope prosecutionCaseForCaseAtAGlance = prosecutionCaseQueryApi.getProsecutionCaseForCaseAtAGlance(query);

        final JsonObject expectedCaagResponse = readJson(JSON_CAAG_EXPECTED_RESPONSE_JSON, JsonObject.class);

        assertThat(prosecutionCaseForCaseAtAGlance.payloadAsJsonObject(), equalTo(expectedCaagResponse));
    }


    @Test
    public void shouldHandleProsecutionCaseAtAGlanceWithOutRepresentation() {
        final JsonObject caagResponse = readJson(JSON_CAAG_RESPONSE_JSON, JsonObject.class);
        final JsonObject jsonObjectPayload = createObjectBuilder().add("defendants", createArrayBuilder().build()).build();

        final Metadata metadata = QueryClientTestBase.metadataFor(CAAG_PROSECUTION_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, caagResponse);

        when(prosecutionCaseQuery.getProsecutionCaseForCaseAtAGlance(query)).thenReturn(envelope);
        when(organisationService.getAssociatedCaseDefendantsWithOrganisationAddress(any(), any(), any())).thenReturn(jsonObjectPayload);
        final JsonEnvelope prosecutionCaseForCaseAtAGlance = prosecutionCaseQueryApi.getProsecutionCaseForCaseAtAGlance(query);

        assertThat(prosecutionCaseForCaseAtAGlance.payloadAsJsonObject(), equalTo(caagResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseAtAGlanceWithNoDefendant() {
        final JsonObject caagResponse = readJson(JSON_CAAG_NO_DEFENDANTS_RESPONSE_JSON, JsonObject.class);
        final Metadata metadata = QueryClientTestBase.metadataFor(CAAG_PROSECUTION_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, caagResponse);

        when(prosecutionCaseQuery.getProsecutionCaseForCaseAtAGlance(query)).thenReturn(envelope);
        final JsonEnvelope prosecutionCaseForCaseAtAGlance = prosecutionCaseQueryApi.getProsecutionCaseForCaseAtAGlance(query);

        assertThat(prosecutionCaseForCaseAtAGlance.payloadAsJsonObject(), equalTo(caagResponse));
    }

    @Test
    public void shouldHandleCaseQuery() {
        final JsonObject prosecutionCasePayload = readJson(CASE_QUERY_VIEW_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        when(prosecutionCaseQuery.getCase(query)).thenReturn(envelope);
        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getProsecutionCase(query);

        final JsonObject expectedProsecutionCaseResponse = readJson(CASE_QUERY_API_EXPECTED_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleCotrDetailsProsecutionCase() {
        final JsonObject cotrPayload = readJson(COTR_QUERY_VIEW_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(COTR_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, cotrPayload);

        when(prosecutionCaseQuery.getCotrDetailsByCaseId(query)).thenReturn(envelope);
        final JsonEnvelope actualCotrCaseResponse = prosecutionCaseQueryApi.getCotrDetailsProsecutionCase(query);

        final JsonObject expectedCotrCaseResponse = readJson(COTR_QUERY_API_EXPECTED_JSON, JsonObject.class);

        assertThat(actualCotrCaseResponse.payloadAsJsonObject(), equalTo(expectedCotrCaseResponse));
    }

    @Test
    public void shouldHandleSearchProsecutionAuthorityIdByCaseId() {
        when(prosecutionCaseQuery.searchProsecutionAuthorityId(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchProsecutionAuthorityIdByCaseId(query), equalTo(response));
    }

    @Test
    public void shouldHandleSearchCaseByUrn() {
        when(prosecutionCaseQuery.searchCaseByCaseUrn(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchCaseByUrn(query), equalTo(response));
    }

    @Test
    public void shouldHandleSearchCaseExistsByCaseUrn() {
        when(prosecutionCaseQuery.caseExistsByCaseUrn(query)).thenReturn(response);
        assertThat(prosecutionCaseQueryApi.searchCaseExistsByCaseUrn(query), equalTo(response));
    }

    @Test
    public void shouldGetActiveApplicationsOnCase() {
        final JsonObject payload = readJson(PROSECUTION_CASE_QUERY_ACTIVE_APPLICATIONS_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor("progression.query.active-applications-on-case", randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, payload);
        when(prosecutionCaseQuery.getActiveApplicationsOnCase(query)).thenReturn(envelope);

        final JsonEnvelope response = prosecutionCaseQueryApi.getActiveApplicationsOnCase(query);

        assertThat(response.payloadAsJsonObject().getJsonArray("linkedApplications")
                .getJsonObject(0).getString("applicationId"), equalTo("fcb1edc9-786a-462d-9400-318c95c7b700"));
        assertThat(response.payloadAsJsonObject().getJsonArray("linkedApplications")
                .getJsonObject(1).getString("applicationId"), equalTo("fcb1edc9-786a-562d-9400-318c95c7b701"));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithCourtOrdersForNonCPSProsecutors() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = readJson(DEFENDANT_WITH_COURT_ORDERS_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    public void shouldHandleProsecutionCaseQueryWithCourtOrdersForNonCPSProsecutorsWithProsecutorObjectExists() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_CASE_QUERY_WITH_PROSECUTOR_VIEW_JSON, JsonObject.class);
        final JsonObject courtOrdersPayload = readJson(DEFENDANT_WITH_COURT_ORDERS_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = JsonEnvelope.envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);
        when(courtOrderService.getCourtOrdersByDefendant(any(), any(), any())).thenReturn(courtOrdersPayload);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCase(queryEnvelope);

        final JsonObject expectedProsecutionCaseResponse = readJson(PROSECUTION_CASE_QUERY_API_EXPECTED_WITH_COURT_ORDERS_AND_PROSECUTOR_JSON, JsonObject.class);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(expectedProsecutionCaseResponse));
    }

    @Test
    void shouldHandleProsecutionCaseQuery() {

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY_V2, randomUUID());
        final JsonObject casePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonEnvelope envelope = envelopeFrom(metadata, casePayload);

        final String caseId = randomUUID().toString();
        final JsonObject jsonObjectPayload = createObjectBuilder().add(CASE_ID, caseId).build();
        final JsonEnvelope queryEnvelope = envelopeFrom(metadata, jsonObjectPayload);

        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);

        final JsonEnvelope actualProsecutionCaseResponse = prosecutionCaseQueryApi.getCaseProsecutionCaseV2(queryEnvelope);

        assertThat(actualProsecutionCaseResponse.payloadAsJsonObject(), equalTo(casePayload));
    }

    @Test
    void shouldReturnRelatedUrnFromProsecutionCaseV2QueryWithoutCallingCourtOrders() {
        final String accountNumber = "24000123X";
        final JsonObject prosecutionCase = createObjectBuilder(readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class).getJsonObject("prosecutionCase"))
                .add("relatedUrn", accountNumber)
                .build();
        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY_V2, randomUUID());
        final JsonEnvelope envelope = envelopeFrom(metadata, createObjectBuilder().add("prosecutionCase", prosecutionCase).build());
        final JsonEnvelope queryEnvelope = envelopeFrom(metadata, createObjectBuilder().add(CASE_ID, randomUUID().toString()).build());
        when(prosecutionCaseQuery.getProsecutionCase(queryEnvelope)).thenReturn(envelope);

        final JsonObject actualProsecutionCase = prosecutionCaseQueryApi.getCaseProsecutionCaseV2(queryEnvelope)
                .payloadAsJsonObject().getJsonObject("prosecutionCase");

        assertThat(actualProsecutionCase.getJsonArray("defendants").isEmpty(), is(false));
        assertThat(actualProsecutionCase.getString("relatedUrn"), is(accountNumber));
        verifyNoInteractions(courtOrderService);
    }

    @Test
    void shouldGetRecordSheetForApplication() {
        final UUID userId = randomUUID();
        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_CASE_QUERY_V2, randomUUID());
        final JsonObject casePayload = readJson(PROSECUTION_CASE_QUERY_VIEW_JSON, JsonObject.class);
        final JsonEnvelope documentEnvelope = envelopeFrom(metadata, casePayload);

        final JsonObject payload = createObjectBuilder().add(CASE_ID, randomUUID().toString()).add("offenceIds", randomUUID().toString()).build();
        final JsonEnvelope envelope = envelopeFrom(QueryClientTestBase.metadataFor("progression.query.record-sheet-for-application", randomUUID()), payload);
        when(prosecutionCaseQuery.getProsecutionCase(any())).thenReturn(documentEnvelope);
        when(recordSheetService.getTrialRecordSheetPayloadForApplication(envelope, documentEnvelope, userId)).thenReturn(response);
        when(serviceContextSystemUserProvider.getContextSystemUserId()).thenReturn(Optional.of(userId));

        final JsonEnvelope actual = prosecutionCaseQueryApi.getRecordSheetForApplication(envelope);
        assertThat(actual, is(response));
    }

    @Test
    public void shouldHandleSearchInactiveMigratedCasesQuery() {
        final JsonObject prosecutionCasePayload = readJson(PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY_JSON, JsonObject.class);

        final Metadata metadata = QueryClientTestBase.metadataFor(PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY, randomUUID());
        final JsonEnvelope envelope = JsonEnvelope.envelopeFrom(metadata, prosecutionCasePayload);

        when(prosecutionCaseQuery.searchInactiveMigratedCases(query)).thenReturn(envelope);
        final JsonEnvelope actualResponse = prosecutionCaseQueryApi.searchInactiveMigratedCases(query);

        final JsonObject expectedResponse = readJson(PROSECUTION_SEARCH_INACTIVE_MIGRATED_CASE_QUERY_EXPECTED_JSON, JsonObject.class);
        verify(prosecutionCaseQuery).searchInactiveMigratedCases(any(JsonEnvelope.class));

        assertThat(actualResponse.payloadAsJsonObject(), equalTo(expectedResponse));
    }
}
