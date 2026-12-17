package uk.gov.moj.cpp.progression.query;

import static java.time.LocalDate.now;
import static java.time.Period.between;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Objects.nonNull;
import static java.util.Optional.of;
import static java.util.Optional.ofNullable;
import static javax.json.JsonValue.EMPTY_JSON_OBJECT;
import static java.util.UUID.fromString;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsLast;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.apache.commons.collections.CollectionUtils.containsAny;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.moj.cpp.progression.domain.constant.DateTimeFormats.STANDARD;
import static uk.gov.moj.cpp.progression.domain.helper.JsonHelper.addProperty;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.DefenceCounsel;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.LjaDetails;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.OffenceFacts;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.ProsecutingAuthority;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.core.annotation.Component;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.progression.query.view.service.ListingService;
import uk.gov.moj.cpp.prosecutioncase.persistence.entity.ProsecutionCaseEntity;
import uk.gov.moj.cpp.prosecutioncase.persistence.repository.ProsecutionCaseRepository;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.inject.Inject;
import javax.json.JsonArray;
import javax.json.JsonArrayBuilder;
import javax.json.JsonNumber;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SuppressWarnings({"squid:S1170", "squid:S00116", "squid:S3776"})
@ServiceComponent(Component.QUERY_VIEW)
public class CourtlistQueryView {

    private static final String NAME = "name";
    private static final String DATE_OF_BIRTH = "dateOfBirth";
    private static final String APPLICANT = "applicant";
    private static final String RESPONDENTS = "respondents";
    private static final String APPLICATION_TYPE = "applicationType";
    private static final String APPLICATION_PARTICULARS = "applicationParticulars";
    private static final String REPORTING_RESTRICTIONS = "reportingRestrictions";
    private static final DateTimeFormatter DATE_FORMATTER = ofPattern(STANDARD.getValue());
    private static final DateTimeFormatter DOB_FORMATTER = DateTimeFormatter.ofPattern("d MMM yyyy");
    private static final Logger LOGGER = LoggerFactory.getLogger(CourtlistQueryView.class);
    public static final String STRING_STRING = "%s %s";
    private final String ID = "id";
    private final String CASE_ID = "caseId";
    private final String DEFENDANTS = "defendants";
    private final String COURT_APPLICATION = "courtApplication";
    private final String OFFENCES = "offences";
    private final String HEARING_DATES = "hearingDates";
    private final String COURT_ROOMS = "courtRooms";
    private final String TIME_SLOTS = "timeslots";
    private final String HEARINGS = "hearings";
    private final String LISTING_NUMBER = "listingNumber";
    private final String COURT_APPLICATION_ID = "courtApplicationId";
    private final String PROSECUTOR_TYPE = "prosecutorType";
    private final String DEFENCE_COUNSELS = "defenceCounsels";
    private final String PROSECUTION_COUNSELS = "prosecutionCounsels";
    private static final String APPLICATION_OFFENCES = "applicationOffences";
    private static final String ORGANISATION_NAME = "organisationName";
    private static final String WELSH_ORGANISATION_NAME = "welshOrganisationName";
    private static final String FIRST_NAME = "firstName";
    private static final String SURNAME = "surname";
    private static final String WELSH_SURNAME = "welshSurname";
    private static final String AGE = "age";
    private static final String NATIONALITY = "nationality";
    private static final String ADDRESS = "address";
    private static final String LABEL = "label";
    private static final String LJA_CODE = "ljaCode";
    private static final String LJA_NAME = "ljaName";
    private static final String WELSH_LJA_NAME = "welshLjaName";
    private static final String GENDER = "gender";
    private static final String DEFENCE_ORGANIZATION = "defenceOrganization";
    private static final String ASN = "asn";
    private static final String PNC_ID = "pncId";
    private static final String OFFENCE_CODE = "offenceCode";
    private static final String OFFENCE_TITLE = "offenceTitle";
    private static final String OFFENCE_WORDING = "offenceWording";
    private static final String WELSH_OFFENCE_TITLE = "welshOffenceTitle";
    private static final String OFFENCE_LEGISLATION = "offenceLegislation";
    private static final String MAX_PENALTY = "maxPenalty";
    private static final String PLEA = "plea";
    private static final String PLEA_DATE = "pleaDate";
    private static final String CONVICTED_ON = "convictedOn";
    private static final String ADJOURNED_DATE = "adjournedDate";
    private static final String ADJOURNED_HEARING_TYPE = "adjournedHearingType";
    private static final String ORDER_INDEX = "orderIndex";
    private static final String COUNT = "count";
    private static final String ALCOHOL_READING_AMOUNT = "alcoholReadingAmount";
    private static final String ALCOHOL_READING_METHOD_DESCRIPTION = "alcoholReadingMethodDescription";
    private static final String MIDDLE_NAME = "middleName";
    private static final String LAST_NAME = "lastName";
    @Inject
    private ListingService listingService;
    @Inject
    private HearingQueryView hearingQueryView;
    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;
    @Inject
    private ProsecutionCaseRepository prosecutionCaseRepository;
    @Inject
    private StringToJsonObjectConverter stringToJsonObjectConverter;
    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Handles("progression.search.court.list")
    public JsonEnvelope searchCourtlist(final JsonEnvelope query) {
        LOGGER.info("Calling listing.search.court.list.payload with query parameters: {}", query);
        final Optional<JsonObject> optionalJsonObject = listingService.searchCourtlist(query);
        if (optionalJsonObject.isPresent()) {
            JsonObject documentPayload = optionalJsonObject.get();
            LOGGER.info("Response from listing.search.court.list.payload: {}", documentPayload);
            final List<UUID> hearingIds = getHearingIds(documentPayload);
            if (isNotEmpty(hearingIds)) {
                final Map<UUID, Hearing> hearingsMap = getHearingsMap(hearingIds);
                if (!hearingsMap.isEmpty()) {
                    documentPayload = addLjaInformation(documentPayload, getCourtCentreFromHearingMap(hearingsMap));
                    documentPayload = addHearingInformation(documentPayload, hearingsMap);
                }
            }
            return envelopeFrom(query.metadata(), documentPayload);
        }
        return envelopeFrom(query.metadata(), createObjectBuilder().build());
    }

    @Handles("progression.search.prison.court.list")
    public JsonEnvelope searchPrisonCourtlist(final JsonEnvelope query) {
        return searchCourtlist(query);
    }

    private CourtCentre getCourtCentreFromHearingMap(final Map<UUID, Hearing> hearingsMap) {

        return hearingsMap.values().stream()
                .filter(hearing -> nonNull(hearing))
                .filter(hearing -> nonNull(hearing.getCourtCentre()))
                .map(Hearing::getCourtCentre)
                .findFirst().orElse(null);

    }

    private Map<UUID, Hearing> getHearingsMap(final List<UUID> hearingIds) {

        return hearingQueryView.getHearings(hearingIds).stream()
                .collect(toMap(Hearing::getId, hearing -> hearing));

    }

    private List<UUID> getHearingIds(final JsonObject listingResponse) {
        final JsonArray hearings = listingResponse.getJsonArray(HEARING_DATES);
        if (isNotEmpty(hearings)) {
            return hearings.stream()
                    .flatMap(jsonValue -> ((JsonObject) jsonValue).getJsonArray(COURT_ROOMS).stream())
                    .flatMap(jsonValue -> ((JsonObject) jsonValue).getJsonArray(TIME_SLOTS).stream())
                    .flatMap(jsonValue -> ((JsonObject) jsonValue).getJsonArray(HEARINGS).stream())
                    .map(jsonValue -> fromString(((JsonObject) jsonValue).getString(ID)))
                    .collect(toList());
        }
        return emptyList();
    }

    private List<UUID> getApplicationOffenceListingNumbers(final JsonObject hearingJson) {
        if (hearingJson.containsKey(APPLICATION_OFFENCES)) {
            return hearingJson.getJsonArray(APPLICATION_OFFENCES).stream()
                    .map(jsonValue -> ((JsonObject) jsonValue))
                    .map(jsonObject -> fromString(jsonObject.getString(ID)))
                    .collect(toList());
        }
        return emptyList();
    }

    private JsonObject addHearingInformation(JsonObject documentPayload, final Map<UUID, Hearing> hearingsMap) {
        final JsonArrayBuilder hearingDatesArray = createArrayBuilder();

        documentPayload.getJsonArray(HEARING_DATES).stream()
                .map(hearingDate -> (JsonObject) hearingDate)
                .forEach(hearingFromListing -> hearingDatesArray.add(enrichHearingDate(hearingFromListing, hearingsMap)));

        documentPayload = addProperty(documentPayload, HEARING_DATES, hearingDatesArray.build());
        return documentPayload;
    }

    private JsonObject enrichHearingDate(JsonObject hearingFromListing, final Map<UUID, Hearing> hearingsMap) {
        final JsonArrayBuilder courtRoomsArray = createArrayBuilder();

        hearingFromListing.getJsonArray(COURT_ROOMS).stream()
                .map(courtRoom -> (JsonObject) courtRoom)
                .forEach(courtRoomFromListing -> courtRoomsArray.add(enrichCourtRoom(courtRoomFromListing, hearingsMap)));

        hearingFromListing = addProperty(hearingFromListing, COURT_ROOMS, courtRoomsArray.build());
        return hearingFromListing;
    }

    private JsonObject enrichCourtRoom(JsonObject courtRoomFromListing, final Map<UUID, Hearing> hearingsMap) {
        final JsonArrayBuilder timeSlotsArray = createArrayBuilder();

        courtRoomFromListing.getJsonArray(TIME_SLOTS).stream()
                .map(timeSlot -> (JsonObject) timeSlot)
                .forEach(timeSlotFromListing -> timeSlotsArray.add(enrichTimeslot(timeSlotFromListing, hearingsMap)));

        courtRoomFromListing = addProperty(courtRoomFromListing, TIME_SLOTS, timeSlotsArray.build());
        return courtRoomFromListing;
    }


    private JsonObject enrichTimeslot(JsonObject timeSlotFromListing, final Map<UUID, Hearing> hearingsMap) {
        final JsonArrayBuilder hearingsArray = createArrayBuilder();

        timeSlotFromListing.getJsonArray(HEARINGS).stream()
                .map(hearing -> (JsonObject) hearing)
                .forEach(hearingFromListing -> {
                    final UUID hearingId = fromString(hearingFromListing.getString(ID));
                    final Hearing hearing = hearingsMap.get(hearingId);
                    if (nonNull(hearing)) {
                        if (hearingFromListing.containsKey(CASE_ID)) {
                            final UUID caseId = fromString(hearingFromListing.getString(CASE_ID));
                            hearingsArray.add(enrichHearingFromCase(hearingFromListing, hearing, caseId));
                        } else if (hearingFromListing.containsKey(COURT_APPLICATION_ID)) {
                            final UUID courtApplicationId = fromString(hearingFromListing.getString(COURT_APPLICATION_ID));
                            hearingsArray.add(enrichHearingFromCourtApplication(hearingFromListing, hearing, courtApplicationId));
                        }
                    }
                });

        timeSlotFromListing = addProperty(timeSlotFromListing, HEARINGS, hearingsArray.build());
        return timeSlotFromListing;
    }

    private JsonObject enrichHearingFromCase(JsonObject hearingFromListing, final Hearing hearing, final UUID caseId) {
        //DD-15717: deliberately loading case details from database as the copy of case on hearing object within progression is out of date
        final List<ProsecutionCase> prosecutionCasesFromViewStore = getProsecutionCaseFromDb(caseId);
        final List<ProsecutionCase> prosecutionCases = ofNullable(hearing.getProsecutionCases())
                .map(prosecutionCasesFromHearing -> getProsecutionCaseWithListingNumberInHearings(prosecutionCasesFromViewStore, prosecutionCasesFromHearing))
                .orElseGet(() -> prosecutionCasesFromViewStore);

        if (isNotEmpty(prosecutionCases)) {
            final Optional<ProsecutionCase> prosecutionCase = prosecutionCases.stream()
                    .filter(pc -> pc.getId().equals(caseId))
                    .findFirst();

            if (prosecutionCase.isPresent()) {
                final ProsecutionCase pc = prosecutionCase.get();
                if (nonNull(pc.getProsecutor())) {
                    hearingFromListing = addProperty(hearingFromListing, PROSECUTOR_TYPE, pc.getProsecutor().getProsecutorCode());
                } else {
                    hearingFromListing = addProperty(hearingFromListing, PROSECUTOR_TYPE, pc.getProsecutionCaseIdentifier().getProsecutionAuthorityCode());
                }
            }
        }

        final JsonArrayBuilder defendantsArray = createArrayBuilder();

        hearingFromListing.getJsonArray(DEFENDANTS)
                .stream()
                .map(defendant -> (JsonObject) defendant)
                .forEach(defendantFromListing -> {
                    final UUID defendantId = fromString((defendantFromListing).getString(ID));
                    prosecutionCases.stream()
                            .filter(prosecutionCase -> prosecutionCase.getId().equals(caseId))
                            .forEach(prosecutionCase -> prosecutionCase.getDefendants()
                                    .forEach(defendant -> {
                                        if (defendantId.equals(defendant.getId())) {
                                            defendantsArray.add(enrichDefendant(defendantFromListing, defendant, hearing, prosecutionCase));
                                        }
                                    }));
                });

        hearingFromListing = addProperty(hearingFromListing, DEFENDANTS, defendantsArray.build());
        return hearingFromListing;
    }

    private List<ProsecutionCase> getProsecutionCaseWithListingNumberInHearings(final List<ProsecutionCase> prosecutionCasesFromViewStore, final List<ProsecutionCase> prosecutionCasesFromHearing) {

        final Map<UUID, Integer> listingMap = prosecutionCasesFromHearing.stream().flatMap(pc -> pc.getDefendants().stream())
                .flatMap(defendant -> defendant.getOffences().stream())
                .filter(offence -> nonNull(offence.getListingNumber()))
                .collect(toMap(uk.gov.justice.core.courts.Offence::getId, uk.gov.justice.core.courts.Offence::getListingNumber, Math::max));

        return prosecutionCasesFromViewStore.stream()
                .map(ps -> ProsecutionCase.prosecutionCase().withValuesFrom(ps)
                        .withDefendants(ps.getDefendants().stream()
                                .map(def -> Defendant.defendant().withValuesFrom(def)
                                        .withOffences(def.getOffences().stream()
                                                .map(of -> Offence.offence().withValuesFrom(of)
                                                        .withListingNumber(listingMap.get(of.getId()))
                                                        .build())
                                                .collect(toList()))
                                        .build())
                                .collect(toList()))
                        .build())
                .collect(toList());
    }

    private List<ProsecutionCase> getProsecutionCaseFromDb(final UUID caseId) {
        final ProsecutionCaseEntity prosecutionCaseEntity = prosecutionCaseRepository.findByCaseId(caseId);
        final JsonObject prosecutionCaseJson = stringToJsonObjectConverter.convert(prosecutionCaseEntity.getPayload());
        final ProsecutionCase prosecutionCaseFromDb = jsonObjectToObjectConverter.convert(prosecutionCaseJson, ProsecutionCase.class);
        return singletonList(prosecutionCaseFromDb);
    }

    private JsonObject enrichHearingFromCourtApplication(JsonObject hearingFromListing, final Hearing hearing, final UUID courtApplicationId) {

        final List<UUID> offencesForApplications = getApplicationOffenceListingNumbers(hearingFromListing);

        final JsonArrayBuilder defendantsArray = createArrayBuilder();

        if (isNotEmpty(hearing.getCourtApplications())) {
            final JsonObject finalHearingFromListing = hearingFromListing;
            hearing.getCourtApplications()
                    .forEach(courtApplication -> {
                        if (courtApplication.getId().equals(courtApplicationId)) {
                            defendantsArray.add(buildDefendantFromCourtApplication(finalHearingFromListing, courtApplication, hearing, offencesForApplications));
                        }
                    });

            final Optional<CourtApplication> hearingCourtApplication = hearing.getCourtApplications().stream()
                    .filter(courtApplication -> courtApplication.getId().equals(courtApplicationId))
                    .findFirst();

            final JsonObjectBuilder courtApplicationBuilder = createObjectBuilder();
            hearingCourtApplication.ifPresent(courtApplication -> {
                if (nonNull(courtApplication.getType())) {
                    courtApplicationBuilder.add(APPLICATION_TYPE, courtApplication.getType().getType());
                }
                ofNullable(courtApplication.getApplicationParticulars())
                        .ifPresent(particulars -> courtApplicationBuilder.add(APPLICATION_PARTICULARS, particulars));
                if (nonNull(courtApplication.getApplicant())) {
                    courtApplicationBuilder.add(APPLICANT, buildApplicantForCourtApplication(courtApplication, offencesForApplications, hearing.getJurisdictionType()));
                }
                ofNullable(courtApplication.getRespondents()).ifPresent(respondents -> {
                    final JsonArrayBuilder respondentsBuilder = createArrayBuilder();
                    respondents.forEach(respondent -> respondentsBuilder.add(buildCourtApplicationParty(respondent)));
                    courtApplicationBuilder.add(RESPONDENTS, respondentsBuilder.build());
                });
            });
            hearingFromListing = addProperty(hearingFromListing, COURT_APPLICATION, courtApplicationBuilder.build());

        }

        hearingFromListing = addProperty(hearingFromListing, DEFENDANTS, defendantsArray.build());
        return hearingFromListing;
    }

    private JsonObject buildCourtApplicationParty(final CourtApplicationParty applicant) {
        final JsonObjectBuilder partyBuilder = createObjectBuilder();
        if (applicant.getMasterDefendant() != null) {
            addMasterDefendantToPartyBuilder(applicant.getMasterDefendant(), partyBuilder);
        } else if (applicant.getProsecutingAuthority() != null) {
            addProsecutionAuthorityToPartyBuilder(applicant.getProsecutingAuthority(), partyBuilder);
        } else if (applicant.getOrganisation() != null && applicant.getOrganisation().getName() != null) {
            partyBuilder.add(NAME, applicant.getOrganisation().getName());
        } else if (applicant.getPersonDetails() != null) {
            final Person person = applicant.getPersonDetails();
            partyBuilder.add(NAME, String.format(STRING_STRING, person.getFirstName(), person.getLastName()));
            ofNullable(person.getDateOfBirth()).ifPresent(dateOfBirth -> partyBuilder.add(DATE_OF_BIRTH, dateOfBirth.format(DOB_FORMATTER)));
        } else if (applicant.getRepresentationOrganisation() != null && applicant.getRepresentationOrganisation().getName() != null) {
            partyBuilder.add(NAME, applicant.getRepresentationOrganisation().getName());
        }
        return partyBuilder.build();
    }

    private void addProsecutionAuthorityToPartyBuilder(final ProsecutingAuthority prosecutingAuthority, final JsonObjectBuilder partyBuilder) {
        if (prosecutingAuthority.getName() != null) {
            partyBuilder.add(NAME, prosecutingAuthority.getName());
        } else if (prosecutingAuthority.getProsecutionAuthorityCode() != null) {
            partyBuilder.add(NAME, prosecutingAuthority.getProsecutionAuthorityCode());
        }
    }

    private void addMasterDefendantToPartyBuilder(final MasterDefendant masterDefendant, final JsonObjectBuilder partyBuilder) {
        ofNullable(masterDefendant.getPncId()).ifPresent(pncId -> partyBuilder.add(PNC_ID, pncId));
        if (masterDefendant.getPersonDefendant() != null
            && masterDefendant.getPersonDefendant().getPersonDetails() != null) {
            final Person person = masterDefendant.getPersonDefendant().getPersonDetails();
            partyBuilder.add(NAME, String.format(STRING_STRING, person.getFirstName(), person.getLastName()));
            ofNullable(person.getDateOfBirth()).ifPresent(dateOfBirth -> partyBuilder.add(DATE_OF_BIRTH, dateOfBirth.format(DOB_FORMATTER)));
        } else if (masterDefendant.getLegalEntityDefendant() != null
                   && masterDefendant.getLegalEntityDefendant().getOrganisation() != null
                   && masterDefendant.getLegalEntityDefendant().getOrganisation().getName() != null) {
            partyBuilder.add(NAME, masterDefendant.getLegalEntityDefendant().getOrganisation().getName());
        }
    }

    private JsonObject buildApplicantForCourtApplication(final CourtApplication courtApplication, final List<UUID> offencesForApplications, final JurisdictionType jurisdictionType) {
        final JsonObjectBuilder applicantBuilder = createObjectBuilder();
        final CourtApplicationParty applicant = courtApplication.getApplicant();

        if (nonNull(applicant.getMasterDefendant())) {
            final MasterDefendant masterDefendant = applicant.getMasterDefendant();
            final Supplier<List<Defendant>> linkedCaseDefendants = linkedCaseDefendantsLoader(masterDefendant, courtApplication);
            resolvePncId(masterDefendant, linkedCaseDefendants).ifPresent(pncId -> applicantBuilder.add(PNC_ID, pncId));
            if (nonNull(masterDefendant.getPersonDefendant()) && nonNull(masterDefendant.getPersonDefendant().getPersonDetails())) {
                final PersonDefendant pd = masterDefendant.getPersonDefendant();
                // defendantASN on the application belongs to the subject, so the applicant starts from its own snapshot
                final String asn = resolveAsn(null, masterDefendant, linkedCaseDefendants).orElse("");
                addApplicantPersonFields(applicantBuilder, pd.getPersonDetails(), asn);
            } else if (nonNull(masterDefendant.getLegalEntityDefendant()) && nonNull(masterDefendant.getLegalEntityDefendant().getOrganisation())) {
                final Organisation org = masterDefendant.getLegalEntityDefendant().getOrganisation();
                addApplicantOrganisationFields(applicantBuilder, org.getName(), ofNullable(org.getName()).orElse(""), true);
            }
        } else if (nonNull(applicant.getPersonDetails())) {
            addApplicantPersonFields(applicantBuilder, applicant.getPersonDetails(), "");
        } else if (nonNull(applicant.getOrganisation())) {
            final Organisation org = applicant.getOrganisation();
            addApplicantOrganisationFields(applicantBuilder, ofNullable(org.getName()).orElse(""), "", false);
            ofNullable(org.getAddress()).ifPresent(addr -> applicantBuilder.add(ADDRESS, objectToJsonObjectConverter.convert(addr)));
        } else if (nonNull(applicant.getProsecutingAuthority())) {
            final ProsecutingAuthority pa = applicant.getProsecutingAuthority();
            final String paName = ofNullable(pa.getName()).orElse(pa.getProsecutionAuthorityCode());
            applicantBuilder.add(NAME, ofNullable(paName).orElse(""));
            applicantBuilder.add(ADDRESS, createObjectBuilder().build());
        } else if (nonNull(applicant.getRepresentationOrganisation())) {
            final String repName = applicant.getRepresentationOrganisation().getName();
            applicantBuilder.add(NAME, ofNullable(repName).orElse(""));
            applicantBuilder.add(ADDRESS, createObjectBuilder().build());
        }

        applicantBuilder.add(REPORTING_RESTRICTIONS, buildApplicantReportingRestrictions(courtApplication, offencesForApplications));
        applicantBuilder.add(OFFENCES, buildApplicationOffences(courtApplication, offencesForApplications, jurisdictionType));
        return applicantBuilder.build();
    }

    private void addApplicantPersonFields(final JsonObjectBuilder applicantBuilder, final Person person, final String asn) {
        final String fullName = String.format(STRING_STRING, ofNullable(person.getFirstName()).orElse(""), ofNullable(person.getLastName()).orElse("")).trim();
        applicantBuilder.add(NAME, fullName.isEmpty() ? "" : fullName);
        ofNullable(person.getFirstName()).ifPresent(fn -> applicantBuilder.add(FIRST_NAME, fn));
        applicantBuilder.add(SURNAME, ofNullable(person.getLastName()).orElse(""));
        applicantBuilder.add(WELSH_SURNAME, ofNullable(person.getLastName()).orElse(""));
        ofNullable(person.getDateOfBirth()).ifPresent(dob -> applicantBuilder.add(DATE_OF_BIRTH, dob.format(DOB_FORMATTER)));
        ofNullable(getAge(person.getDateOfBirth())).ifPresent(age -> applicantBuilder.add(AGE, String.valueOf(age)));
        applicantBuilder.add(NATIONALITY, ofNullable(person.getNationalityDescription()).orElse(""));
        applicantBuilder.add(ASN, ofNullable(asn).orElse(""));
        applicantBuilder.add(GENDER, ofNullable(person.getGender()).map(Object::toString).orElse(""));
        ofNullable(person.getAddress()).ifPresent(addr -> applicantBuilder.add(ADDRESS, objectToJsonObjectConverter.convert(addr)));
    }

    private void addApplicantOrganisationFields(final JsonObjectBuilder applicantBuilder, final String organisationName, final String welshOrganisationName, final boolean withEmptyAddress) {
        applicantBuilder.add(NAME, organisationName);
        applicantBuilder.add(ORGANISATION_NAME, organisationName);
        applicantBuilder.add(WELSH_ORGANISATION_NAME, welshOrganisationName);
        if (withEmptyAddress) {
            applicantBuilder.add(ADDRESS, createObjectBuilder().build());
        }
    }


    private JsonArray buildApplicantReportingRestrictions(final CourtApplication courtApplication, final List<UUID> offencesForApplications) {
        final JsonArrayBuilder arrayBuilder = createArrayBuilder();
        final Set<String> seenLabels = new LinkedHashSet<>();
        if (isNotEmpty(courtApplication.getCourtApplicationCases())) {
            courtApplication.getCourtApplicationCases().stream()
                    .filter(courtApplicationCase -> isNotEmpty(courtApplicationCase.getOffences()))
                    .flatMap(courtApplicationCase -> courtApplicationCase.getOffences().stream())
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .forEach(offence -> addReportingRestrictionsFromOffence(offence, arrayBuilder, seenLabels));
        } else if (nonNull(courtApplication.getCourtOrder()) && isNotEmpty(courtApplication.getCourtOrder().getCourtOrderOffences())) {
            courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                    .map(CourtOrderOffence::getOffence)
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .forEach(offence -> addReportingRestrictionsFromOffence(offence, arrayBuilder, seenLabels));
        }
        return arrayBuilder.build();
    }

    private void addReportingRestrictionsFromOffence(final Offence offence, final JsonArrayBuilder arrayBuilder, final Set<String> seenLabels) {
        if (isNotEmpty(offence.getReportingRestrictions())) {
            offence.getReportingRestrictions().stream()
                    .filter(rr -> rr != null && rr.getLabel() != null && seenLabels.add(rr.getLabel()))
                    .forEach(rr -> arrayBuilder.add(createObjectBuilder()
                            .add(ID, ofNullable(rr.getId()).map(UUID::toString).orElse(""))
                            .add(LABEL, rr.getLabel())
                            .build()));
        }
    }

    private JsonArray buildApplicationOffences(final CourtApplication courtApplication, final List<UUID> offencesForApplications, final JurisdictionType jurisdictionType) {
        final JsonArrayBuilder offencesArray = createArrayBuilder();
        if (isNotEmpty(courtApplication.getCourtApplicationCases())) {
            courtApplication.getCourtApplicationCases().stream()
                    .filter(courtApplicationCase -> isNotEmpty(courtApplicationCase.getOffences()))
                    .flatMap(courtApplicationCase -> courtApplicationCase.getOffences().stream())
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .sorted(courtListOrder(jurisdictionType))
                    .forEach(offence -> {
                        final JsonObjectBuilder offenceBuilder = createObjectBuilder();
                        buildOffence(offenceBuilder, offence, null);
                        addApplicationInformation(offenceBuilder, courtApplication);
                        addOffenceInformation(offenceBuilder, offence);
                        addOrdering(offenceBuilder, offence, EMPTY_JSON_OBJECT);
                        offencesArray.add(offenceBuilder.build());
                    });
        } else if (nonNull(courtApplication.getCourtOrder()) && isNotEmpty(courtApplication.getCourtOrder().getCourtOrderOffences())) {
            courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                    .map(CourtOrderOffence::getOffence)
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .sorted(courtListOrder(jurisdictionType))
                    .forEach(offence -> {
                        final JsonObjectBuilder offenceBuilder = createObjectBuilder();
                        buildOffence(offenceBuilder, offence, null);
                        addApplicationInformation(offenceBuilder, courtApplication);
                        addOffenceInformation(offenceBuilder, offence);
                        addOrdering(offenceBuilder, offence, EMPTY_JSON_OBJECT);
                        offencesArray.add(offenceBuilder.build());
                    });
        }
        return offencesArray.build();
    }

    private JsonObject buildDefendantFromCourtApplication(JsonObject hearingFromListing, final CourtApplication courtApplication, final Hearing hearing, final List<UUID> offencesForApplications) {

        final JsonObjectBuilder defendantBuilder = createObjectBuilder();
        final JsonArrayBuilder offencesArray = createArrayBuilder();
        final List<UUID> caseIdList = new ArrayList<>();

        if (isNotEmpty(courtApplication.getCourtApplicationCases())) {

            caseIdList.addAll(courtApplication.getCourtApplicationCases().stream()
                    .filter(courtApplicationCase -> isNotEmpty(courtApplicationCase.getOffences()))
                    .map(CourtApplicationCase::getProsecutionCaseId)
                    .collect(toSet()));

            courtApplication.getCourtApplicationCases().stream()
                    .filter(courtApplicationCase -> isNotEmpty(courtApplicationCase.getOffences()))
                    .flatMap(courtApplicationCase -> courtApplicationCase.getOffences().stream())
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .sorted(courtListOrder(hearing.getJurisdictionType()))
                    .forEach(offence -> {
                        final JsonObjectBuilder offenceBuilder = createObjectBuilder();
                        buildOffence(offenceBuilder, offence, null);
                        addApplicationInformation(offenceBuilder, courtApplication);
                        addOrdering(offenceBuilder, offence, EMPTY_JSON_OBJECT);
                        offencesArray.add(offenceBuilder.build());
                    });

        } else if (nonNull(courtApplication.getCourtOrder()) && isNotEmpty(courtApplication.getCourtOrder().getCourtOrderOffences())) {
            caseIdList.addAll(courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                    .map(CourtOrderOffence::getProsecutionCaseId)
                    .collect(toSet()));

            courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                    .map(CourtOrderOffence::getOffence)
                    .filter(offence -> offencesForApplications.contains(offence.getId()))
                    .sorted(courtListOrder(hearing.getJurisdictionType()))
                    .forEach(offence -> {
                        final JsonObjectBuilder offenceBuilder = createObjectBuilder();
                        buildOffence(offenceBuilder, offence, null);
                        addApplicationInformation(offenceBuilder, courtApplication);
                        addOrdering(offenceBuilder, offence, EMPTY_JSON_OBJECT);
                        offencesArray.add(offenceBuilder.build());
                    });
        }

        final MasterDefendant masterDefendant = courtApplication.getSubject().getMasterDefendant();
        if (nonNull(masterDefendant) && nonNull(masterDefendant.getPersonDefendant())) {
            final Person person = masterDefendant.getPersonDefendant().getPersonDetails();

            final JsonObjectBuilder defendantFromListingBuilder = createObjectBuilder();
            if (isNotEmpty(hearingFromListing.getJsonArray(DEFENDANTS))) {
                hearingFromListing.getJsonArray(DEFENDANTS)
                        .stream()
                        .map(defendant -> (JsonObject) defendant)
                        .forEach(defFromListing -> {
                            final UUID defendantId = fromString((defFromListing).getString(ID));
                            if (defendantId.equals(masterDefendant.getMasterDefendantId()) || defendantId.equals(courtApplication.getSubject().getId())) {
                                defFromListing.forEach((name, value) -> defendantFromListingBuilder.add(name, value));
                            }
                        });
            }
            defendantBuilder.add(ID, masterDefendant.getMasterDefendantId().toString());
            ofNullable(person.getFirstName()).ifPresent(firstName -> defendantBuilder.add(FIRST_NAME, firstName));
            defendantBuilder.add(SURNAME, person.getLastName());
            defendantBuilder.add(GENDER, person.getGender().toString());

            //Replace defendant name found from Listing
            final JsonObject defeFromListingJsonObject = defendantFromListingBuilder.build();
            if (!defeFromListingJsonObject.isEmpty() && nonNull(defeFromListingJsonObject.getString(ID))) {
                final UUID defendantId = fromString(defeFromListingJsonObject.getString(ID));
                if (defendantId.equals(masterDefendant.getMasterDefendantId()) || defendantId.equals(courtApplication.getSubject().getId())) {
                    defeFromListingJsonObject.forEach((name, value) -> defendantBuilder.add(name, value));
                }
            }

            final Integer defendantAge = getAge(person.getDateOfBirth());
            if (nonNull(defendantAge)) {
                defendantBuilder.add(AGE, defendantAge);
            }
            ofNullable(person.getAddress()).ifPresent(address -> defendantBuilder.add(ADDRESS, objectToJsonObjectConverter.convert(address)));
            ofNullable(person.getDateOfBirth()).ifPresent(dateOfBirth -> defendantBuilder.add(DATE_OF_BIRTH, dateOfBirth.format(DOB_FORMATTER)));
            ofNullable(person.getNationalityDescription()).ifPresent(nationalityDescription -> defendantBuilder.add(NATIONALITY, nationalityDescription));
            if (isNotEmpty(hearing.getDefenceCounsels())) {
                defendantBuilder.add(DEFENCE_COUNSELS, buildDefenceCounsels(hearing.getDefenceCounsels(), masterDefendant.getMasterDefendantId()));
            }
        }
        final Supplier<List<Defendant>> linkedCaseDefendants = ofNullable(masterDefendant)
                .map(md -> linkedCaseDefendantsLoader(md, courtApplication))
                .orElse(() -> emptyList());
        ofNullable(masterDefendant).flatMap(md -> resolvePncId(md, linkedCaseDefendants)).ifPresent(pncId -> defendantBuilder.add(PNC_ID, pncId));
        resolveAsn(courtApplication.getDefendantASN(), masterDefendant, linkedCaseDefendants).ifPresent(asn -> defendantBuilder.add(ASN, asn));
        //TODO not sure about defenceOrganization
        defendantBuilder.add(DEFENCE_ORGANIZATION, "-");
        if (isNotEmpty(hearing.getProsecutionCounsels())) {
            defendantBuilder.add(PROSECUTION_COUNSELS, buildProsecutionCounsels(hearing.getProsecutionCounsels(), caseIdList));
        }

        defendantBuilder.add(OFFENCES, offencesArray.build());

        return defendantBuilder.build();
    }


    /**
     * PNC ID for an application party backed by a master defendant. The master defendant snapshot held on the
     * application (e.g. a reopen application raised after the case was resulted and became inactive) frequently
     * has no pncId, even though the defendant on the linked prosecution case does. Fall back to the linked case
     * defendant so the PNC ID still appears on court lists (notably the prison list).
     */
    private Optional<String> resolvePncId(final MasterDefendant masterDefendant, final Supplier<List<Defendant>> linkedCaseDefendants) {
        if (isNonBlank(masterDefendant.getPncId())) {
            return Optional.of(masterDefendant.getPncId());
        }
        return linkedCaseDefendants.get().stream()
                .map(Defendant::getPncId)
                .filter(CourtlistQueryView::isNonBlank)
                .findFirst();
    }

    /**
     * ASN for an application party. {@code applicationAsn} (the application's {@code defendantASN}, which only applies
     * to the subject and is only populated when the caller supplies it) wins; otherwise, as with the PNC ID, fall back
     * to the master defendant snapshot and then to the linked case defendant.
     */
    private Optional<String> resolveAsn(final String applicationAsn, final MasterDefendant masterDefendant,
                                        final Supplier<List<Defendant>> linkedCaseDefendants) {
        if (isNonBlank(applicationAsn)) {
            return Optional.of(applicationAsn);
        }
        if (masterDefendant == null) {
            return Optional.empty();
        }
        final Optional<String> snapshotAsn = ofNullable(masterDefendant.getPersonDefendant())
                .map(PersonDefendant::getArrestSummonsNumber)
                .filter(CourtlistQueryView::isNonBlank);
        if (snapshotAsn.isPresent()) {
            return snapshotAsn;
        }
        return linkedCaseDefendants.get().stream()
                .map(Defendant::getPersonDefendant)
                .filter(Objects::nonNull)
                .map(PersonDefendant::getArrestSummonsNumber)
                .filter(CourtlistQueryView::isNonBlank)
                .findFirst();
    }

    /**
     * Loads the linked case defendants on first use and reuses them, so each linked prosecution case is read from the
     * viewstore at most once per party (shared by the PNC ID and ASN fallbacks) and only when a fallback is needed.
     */
    private Supplier<List<Defendant>> linkedCaseDefendantsLoader(final MasterDefendant masterDefendant, final CourtApplication courtApplication) {
        final AtomicReference<List<Defendant>> loaded = new AtomicReference<>();
        return () -> {
            if (loaded.get() == null) {
                loaded.set(findLinkedCaseDefendants(masterDefendant, courtApplication).collect(toList()));
            }
            return loaded.get();
        };
    }

    /**
     * Defendants on the prosecution case(s) linked to the application that represent the given master defendant.
     */
    private Stream<Defendant> findLinkedCaseDefendants(final MasterDefendant masterDefendant, final CourtApplication courtApplication) {
        final UUID masterDefendantId = masterDefendant.getMasterDefendantId();
        final Set<UUID> defendantIds = new LinkedHashSet<>();
        ofNullable(masterDefendantId).ifPresent(defendantIds::add);
        ofNullable(masterDefendant.getDefendantCase()).orElse(emptyList()).stream()
                .map(DefendantCase::getDefendantId)
                .filter(Objects::nonNull)
                .forEach(defendantIds::add);
        if (defendantIds.isEmpty()) {
            return Stream.empty();
        }
        return getLinkedCaseIds(masterDefendant, courtApplication).stream()
                .map(this::findProsecutionCaseInDb)
                .flatMap(Optional::stream)
                .flatMap(prosecutionCase -> ofNullable(prosecutionCase.getDefendants()).orElse(emptyList()).stream())
                .filter(defendant -> defendantIds.contains(defendant.getId())
                        || (nonNull(masterDefendantId) && masterDefendantId.equals(defendant.getMasterDefendantId())));
    }

    private Set<UUID> getLinkedCaseIds(final MasterDefendant masterDefendant, final CourtApplication courtApplication) {
        final Set<UUID> caseIds = new LinkedHashSet<>();
        ofNullable(masterDefendant.getDefendantCase()).orElse(emptyList()).stream()
                .map(DefendantCase::getCaseId)
                .forEach(caseIds::add);
        ofNullable(courtApplication.getCourtApplicationCases()).orElse(emptyList()).stream()
                .map(CourtApplicationCase::getProsecutionCaseId)
                .forEach(caseIds::add);
        ofNullable(courtApplication.getCourtOrder())
                .map(courtOrder -> courtOrder.getCourtOrderOffences())
                .map(List::stream).orElseGet(Stream::empty)
                .map(CourtOrderOffence::getProsecutionCaseId)
                .forEach(caseIds::add);
        caseIds.remove(null);
        return caseIds;
    }

    private Optional<ProsecutionCase> findProsecutionCaseInDb(final UUID caseId) {
        try {
            return ofNullable(prosecutionCaseRepository.findByCaseId(caseId))
                    .map(entity -> jsonObjectToObjectConverter.convert(
                            stringToJsonObjectConverter.convert(entity.getPayload()), ProsecutionCase.class));
        } catch (RuntimeException e) {
            LOGGER.warn("Unable to load prosecution case {} to resolve application party PNC ID / ASN", caseId, e);
            return Optional.empty();
        }
    }

    private static boolean isNonBlank(final String value) {
        return nonNull(value) && !value.isBlank();
    }

    private JsonObject enrichDefendant(final JsonObject defendantFromListing, final Defendant defendant, final Hearing hearing, final ProsecutionCase prosecutionCase) {
        final JsonObjectBuilder defendantJsonBuilder = createObjectBuilder();
        defendantFromListing.forEach((name, value) -> defendantJsonBuilder.add(name, value));

        ofNullable(defendant.getPncId()).ifPresent(pncId -> defendantJsonBuilder.add(PNC_ID, pncId));

        final PersonDefendant personDefendant = defendant.getPersonDefendant();
        if (nonNull(personDefendant)) {
            defendantJsonBuilder.add(GENDER, personDefendant.getPersonDetails().getGender().toString());
            ofNullable(personDefendant.getArrestSummonsNumber()).ifPresent(arrestSummonsNumber -> defendantJsonBuilder.add(ASN, arrestSummonsNumber));
        } else {
            if (nonNull(defendant.getLegalEntityDefendant())) {
                ofNullable(defendant.getLegalEntityDefendant().getOrganisation().getName()).ifPresent(name -> defendantJsonBuilder.add(NAME, name));
                ofNullable(defendant.getLegalEntityDefendant().getOrganisation().getAddress()).ifPresent(address -> defendantJsonBuilder.add(ADDRESS, objectToJsonObjectConverter.convert(address)));
            }
        }

        final Optional<String> defenceOrganisation = findDefenceOrg(defendant);

        defenceOrganisation.ifPresent(org -> defendantJsonBuilder.add(DEFENCE_ORGANIZATION, org));

        final List<Offence> offencesFromHearing = getOffencesFromHearing(defendant, hearing, prosecutionCase);

        final JsonArrayBuilder offencesArray = createArrayBuilder();
        JsonObject newDefendantFromListing = defendantJsonBuilder.build();
        ofNullable(newDefendantFromListing.get(OFFENCES)).map(jsonValue -> (JsonArray) jsonValue).orElseGet(() -> createArrayBuilder().build()).stream()
                .map(offenceFromListing -> ((JsonObject) offenceFromListing))
                .forEach(offenceFromListing -> {
                    final UUID offenceId = fromString(offenceFromListing.getString(ID));
                    defendant.getOffences()
                            .forEach(offence -> {
                                if (offence.getId().equals(offenceId)) {
                                    final JsonObjectBuilder offenceBuilder = createObjectBuilder();

                                    if (nonNull(offencesFromHearing)) {
                                        offencesFromHearing.forEach(offence1 -> {
                                            if (offence1.getId().equals(offenceId)) {
                                                buildOffence(offenceBuilder, offence, offence1);
                                            }
                                        });
                                    } else {
                                        buildOffence(offenceBuilder, offence, null);
                                    }
                                    addOffenceInformation(offenceBuilder, offence);
                                    addWelshOffenceTitleFromListingIfMissing(offenceBuilder, offence, offenceFromListing);
                                    addOrdering(offenceBuilder, offence, offenceFromListing);
                                    offencesArray.add(offenceBuilder.build());
                                }
                            });
                });
        if (isNotEmpty(hearing.getProsecutionCounsels())) {
            newDefendantFromListing = addProperty(newDefendantFromListing, PROSECUTION_COUNSELS, buildProsecutionCounsels(hearing.getProsecutionCounsels(), singletonList(prosecutionCase.getId())));
        }
        if (isNotEmpty(hearing.getDefenceCounsels())) {
            newDefendantFromListing = addProperty(newDefendantFromListing, DEFENCE_COUNSELS, buildDefenceCounsels(hearing.getDefenceCounsels(), defendant.getId()));
        }
        newDefendantFromListing = addProperty(newDefendantFromListing, OFFENCES, offencesArray.build());
        return newDefendantFromListing;
    }

    private List<Offence> getOffencesFromHearing(final Defendant defendant, final Hearing hearing, final ProsecutionCase prosecutionCase) {
        final AtomicReference<List<Offence>> offencesFromHearing = new AtomicReference<>();
        if (nonNull(hearing.getProsecutionCases())) {
            hearing.getProsecutionCases().forEach(pc -> {
                if (pc.getId().equals(prosecutionCase.getId())) {
                    pc.getDefendants().forEach(defendant1 -> {
                        if (defendant1.getId().equals(defendant.getId())) {
                            offencesFromHearing.set(defendant1.getOffences());
                        }
                    });
                }
            });
        }

        return offencesFromHearing.get();
    }

    private Optional<String> findDefenceOrg(final Defendant defendant) {

        return nonNull(defendant.getAssociatedDefenceOrganisation()) ?
                of(defendant.getAssociatedDefenceOrganisation().getDefenceOrganisation().getOrganisation().getName())
                : getDefenceOrganisation(defendant);
    }

    private Optional<String> getDefenceOrganisation(final Defendant defendant) {

        return nonNull(defendant.getDefenceOrganisation()) ? of(defendant.getDefenceOrganisation().getName()) : Optional.empty();
    }

    private void addOffenceInformation(final JsonObjectBuilder offenceBuilder, final Offence offence) {
        offenceBuilder.add(OFFENCE_CODE, offence.getOffenceCode());
        offenceBuilder.add(OFFENCE_TITLE, offence.getOffenceTitle());
        offenceBuilder.add(OFFENCE_WORDING, offence.getWording());
        ofNullable(offence.getListingNumber()).ifPresent(listingNumber -> offenceBuilder.add(LISTING_NUMBER, listingNumber));
        ofNullable(offence.getOffenceTitleWelsh()).ifPresent(welshOffenceTitle -> offenceBuilder.add(WELSH_OFFENCE_TITLE, welshOffenceTitle));
        ofNullable(offence.getOffenceLegislation()).ifPresent(offenceLegislation -> offenceBuilder.add(OFFENCE_LEGISLATION, offenceLegislation));
        ofNullable(offence.getMaxPenalty()).ifPresent(maxPenalty -> offenceBuilder.add(MAX_PENALTY, maxPenalty));
    }

    /**
     * LPT-2677: the court list template numbers each offence with its orderIndex, the number Case at a
     * glance and Manage hearing show. Listing's value comes first because listing sorted the offences
     * by it; progression's own value covers offences whose orderIndex listing lost.
     */
    private void addOrdering(final JsonObjectBuilder offenceBuilder, final Offence offence, final JsonObject offenceFromListing) {
        ofNullable(intFromListing(offenceFromListing, ORDER_INDEX).orElse(offence.getOrderIndex()))
                .ifPresent(orderIndex -> offenceBuilder.add(ORDER_INDEX, orderIndex));
        ofNullable(intFromListing(offenceFromListing, COUNT).orElse(offence.getCount()))
                .ifPresent(count -> offenceBuilder.add(COUNT, count));
    }

    /**
     * LPT-2677: application offences come from progression's own court application in stored array
     * order, which carries no meaning. Order them as listing orders a case's offences: by orderIndex for
     * Magistrates; otherwise offences with a count first, by count, then by orderIndex. Missing values last.
     */
    private static Comparator<Offence> courtListOrder(final JurisdictionType jurisdictionType) {
        final Comparator<Offence> byOrderIndex = comparing(Offence::getOrderIndex, nullsLast(naturalOrder()));
        return JurisdictionType.MAGISTRATES == jurisdictionType
                ? byOrderIndex
                : comparing(CourtlistQueryView::countOrNull, nullsLast(Comparator.<Integer>naturalOrder())).thenComparing(byOrderIndex);
    }

    private static Integer countOrNull(final Offence offence) {
        return offence.getCount() == null || offence.getCount() == 0 ? null : offence.getCount();
    }

    private static Optional<Integer> intFromListing(final JsonObject offenceFromListing, final String key) {
        final JsonValue value = offenceFromListing.get(key);
        return value instanceof JsonNumber ? Optional.of(((JsonNumber) value).intValue()) : Optional.empty();
    }

    private void addWelshOffenceTitleFromListingIfMissing(final JsonObjectBuilder offenceBuilder, final Offence offence, final JsonObject offenceFromListing) {
        final boolean progressionHasNoWelshTitle = offence.getOffenceTitleWelsh() == null || offence.getOffenceTitleWelsh().isEmpty();
        final boolean listingHasWelshTitle = offenceFromListing.containsKey(WELSH_OFFENCE_TITLE)
                && !offenceFromListing.isNull(WELSH_OFFENCE_TITLE);
        if (progressionHasNoWelshTitle && listingHasWelshTitle) {
            final String welshFromListing = offenceFromListing.getString(WELSH_OFFENCE_TITLE);
            if (welshFromListing != null && !welshFromListing.isEmpty()) {
                offenceBuilder.add(WELSH_OFFENCE_TITLE, welshFromListing);
            }
        }
    }

    private void addApplicationInformation(final JsonObjectBuilder offenceBuilder, final CourtApplication courtApplication) {
        final CourtApplicationType type = courtApplication.getType();

        offenceBuilder.add(OFFENCE_TITLE, type.getType());

        ofNullable(type.getCode()).ifPresent(offenceCode -> offenceBuilder.add(OFFENCE_CODE, offenceCode));
        ofNullable(type.getTypeWelsh()).ifPresent(welshOffenceTitle -> offenceBuilder.add(WELSH_OFFENCE_TITLE, welshOffenceTitle));
        ofNullable(type.getLegislation()).ifPresent(offenceLegislation -> offenceBuilder.add(OFFENCE_LEGISLATION, offenceLegislation));
        ofNullable(courtApplication.getApplicationParticulars()).ifPresent(offenceWording -> offenceBuilder.add(OFFENCE_WORDING, offenceWording));
    }

    private void buildOffence(final JsonObjectBuilder offenceBuilder, final Offence offence, final Offence offenceFromHearing) {
        offenceBuilder.add(ID, offence.getId().toString());

        if (nonNull(offence.getOffenceFacts())) {
            final OffenceFacts offenceFacts = offence.getOffenceFacts();
            ofNullable(offenceFacts.getAlcoholReadingAmount())
                    .ifPresent(alcoholReadingAmount -> offenceBuilder.add(ALCOHOL_READING_AMOUNT, alcoholReadingAmount));

            ofNullable(offenceFacts.getAlcoholReadingMethodDescription())
                    .ifPresent(alcoholReadingMethodDescription -> offenceBuilder.add(ALCOHOL_READING_METHOD_DESCRIPTION, alcoholReadingMethodDescription));
        }


        if ((nonNull(offenceFromHearing)) && (nonNull(offenceFromHearing.getPlea()))) {
            final Plea pLea = offenceFromHearing.getPlea();
            setPleaAndPleaDateIfNotIndicatedNotGuilty(offenceBuilder, pLea.getPleaValue(), pLea.getPleaDate());
        } else if (nonNull(offence.getPlea())) {
            final Plea pLea = offence.getPlea();
            setPleaAndPleaDateIfNotIndicatedNotGuilty(offenceBuilder, pLea.getPleaValue(), pLea.getPleaDate());
        }

        if ((nonNull(offenceFromHearing)) && (nonNull(offenceFromHearing.getIndicatedPlea()))) {
            final IndicatedPlea pLea = offenceFromHearing.getIndicatedPlea();
            setPleaAndPleaDateIfNotIndicatedNotGuilty(offenceBuilder, pLea.getIndicatedPleaValue().name(), pLea.getIndicatedPleaDate());
        } else if (nonNull(offence.getIndicatedPlea())) {
            final IndicatedPlea pLea = offence.getIndicatedPlea();
            setPleaAndPleaDateIfNotIndicatedNotGuilty(offenceBuilder, pLea.getIndicatedPleaValue().name(), pLea.getIndicatedPleaDate());
        }

        ofNullable(offence.getMaxPenalty()).ifPresent(maxPenalty -> offenceBuilder.add(MAX_PENALTY, maxPenalty));
        ofNullable(offence.getConvictionDate()).ifPresent(convictedOn -> offenceBuilder.add(CONVICTED_ON, convictedOn.format(DATE_FORMATTER)));
        ofNullable(offence.getLastAdjournDate()).ifPresent(adjournedDate -> offenceBuilder.add(ADJOURNED_DATE, adjournedDate.format(DATE_FORMATTER)));
        ofNullable(offence.getLastAdjournedHearingType()).ifPresent(adjournedHearingType -> offenceBuilder.add(ADJOURNED_HEARING_TYPE, adjournedHearingType.replace("\n", ",")));
    }

    private void setPleaAndPleaDateIfNotIndicatedNotGuilty(final JsonObjectBuilder offenceBuilder, final String plea, LocalDate pleaDate) {
        if (!plea.equals(IndicatedPleaValue.INDICATED_NOT_GUILTY.name())) {
            offenceBuilder.add(PLEA, plea);
            offenceBuilder.add(PLEA_DATE, pleaDate.format(DATE_FORMATTER));
        }
    }


    private JsonArray buildProsecutionCounsels(final List<ProsecutionCounsel> prosecutionCounsels, final List<UUID> prosecutionCaseIds) {
        final JsonArrayBuilder prosecutionCounselsArray = createArrayBuilder();
        prosecutionCounsels.stream()
                .filter(prosecutionCounsel -> containsAny(prosecutionCounsel.getProsecutionCases(), prosecutionCaseIds))
                .forEach(prosecutionCounsel -> prosecutionCounselsArray.add(buildCounsel(prosecutionCounsel.getFirstName(), prosecutionCounsel.getMiddleName(), prosecutionCounsel.getLastName())));
        return prosecutionCounselsArray.build();
    }

    private JsonArray buildDefenceCounsels(final List<DefenceCounsel> defenceCounsels, final UUID defendantId) {
        final JsonArrayBuilder defenceCounselArray = createArrayBuilder();
        defenceCounsels.stream()
                .filter(defenceCounsel -> defenceCounsel.getDefendants().contains(defendantId))
                .forEach(defenceCounsel -> defenceCounselArray.add(buildCounsel(defenceCounsel.getFirstName(), defenceCounsel.getMiddleName(), defenceCounsel.getLastName())));
        return defenceCounselArray.build();
    }

    private JsonObject buildCounsel(final String firstName, final String middleName, final String lastName) {
        final JsonObjectBuilder counsel = createObjectBuilder();
        ofNullable(firstName).ifPresent(fn -> counsel.add(FIRST_NAME, fn));
        ofNullable(middleName).ifPresent(mn -> counsel.add(MIDDLE_NAME, mn));
        ofNullable(lastName).ifPresent(ln -> counsel.add(LAST_NAME, ln));
        return counsel.build();
    }


    private Integer getAge(final LocalDate dateOfBirth) {
        return nonNull(dateOfBirth) ? between(dateOfBirth, now()).getYears() : null;
    }

    private JsonObject addLjaInformation(JsonObject documentPayload, final CourtCentre courtCentre) {
        if (nonNull(courtCentre)) {
            final LjaDetails ljaDetails = courtCentre.getLja();
            if (nonNull(ljaDetails)) {
                documentPayload = addProperty(documentPayload, LJA_CODE, ljaDetails.getLjaCode());
                documentPayload = addProperty(documentPayload, LJA_NAME, ljaDetails.getLjaName());
                if (nonNull(ljaDetails.getWelshLjaName())) {
                    documentPayload = addProperty(documentPayload, WELSH_LJA_NAME, ljaDetails.getWelshLjaName());
                }
            }
        }
        return documentPayload;
    }
}
