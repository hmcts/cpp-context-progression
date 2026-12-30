package uk.gov.moj.cpp.progression.domain.aggregate.utils;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static org.apache.commons.collections.CollectionUtils.isEmpty;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.CourtApplicationParty.courtApplicationParty;
import static uk.gov.justice.core.courts.MasterDefendant.masterDefendant;
import static uk.gov.justice.core.courts.PersonDefendant.personDefendant;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.ProsecutingAuthority;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;

/**
 * Applies an edit to a court application without losing what the edit does not own.
 * <p>
 * The edit-court-proceedings-for-application command carries the application as the UI loaded
 * it from the initiated application, so it never holds results or anything else set by other
 * events since. Wherever the edit and the existing application hold the same item (the
 * application itself, a party and its defendant), the merge starts from the existing item and
 * takes from the edit only the fields the application edit screens own. Every other field,
 * including any added to the schema later, is kept. A case or court order already on the
 * application is kept whole, offences included, as the edit never changes, adds or removes
 * offences. An item the edit adds, or replaces with a different one, is taken as sent; an item
 * the edit removes is dropped.
 */
public final class EditedCourtApplicationMerger {

    private EditedCourtApplicationMerger() {
    }

    public static CourtApplication retainResultedState(final CourtApplication existing, final CourtApplication edited) {
        if (isNull(existing) || isNull(edited)) {
            return edited;
        }

        return courtApplication()
                .withValuesFrom(existing)
                // Owned by the edit screens: taken as sent, so a field the user cleared is cleared
                .withType(edited.getType())
                .withApplicationReference(edited.getApplicationReference())
                .withApplicationReceivedDate(edited.getApplicationReceivedDate())
                .withApplicationParticulars(edited.getApplicationParticulars())
                .withAllegationOrComplaintStartDate(edited.getAllegationOrComplaintStartDate())
                .withAllegationOrComplaintEndDate(edited.getAllegationOrComplaintEndDate())
                .withDefendantASN(edited.getDefendantASN())
                .withHasSummonsSupplied(edited.getHasSummonsSupplied())
                .withOutOfTimeReasons(edited.getOutOfTimeReasons())
                .withCommissionerOfOath(edited.getCommissionerOfOath())
                .withCourtApplicationPayment(edited.getCourtApplicationPayment())
                .withCourtCivilApplication(edited.getCourtCivilApplication())
                .withHearingIdToBeVacated(edited.getHearingIdToBeVacated())
                .withFutureSummonsHearing(edited.getFutureSummonsHearing())
                // Owned by the edit screens, merged so the state other events set on them is kept
                .withApplicant(mergeParty(existing.getApplicant(), edited.getApplicant()))
                .withSubject(mergeParty(existing.getSubject(), edited.getSubject()))
                .withRespondents(mergeById(existing.getRespondents(), edited.getRespondents(),
                        CourtApplicationParty::getId, EditedCourtApplicationMerger::mergeParty))
                .withThirdParties(mergeById(existing.getThirdParties(), edited.getThirdParties(),
                        CourtApplicationParty::getId, EditedCourtApplicationMerger::mergeParty))
                // The edit never changes, adds or removes offences: a case or court order already on
                // the application is kept whole, with its offences and their results
                .withCourtApplicationCases(mergeById(existing.getCourtApplicationCases(), edited.getCourtApplicationCases(),
                        CourtApplicationCase::getProsecutionCaseId, EditedCourtApplicationMerger::keepExisting))
                .withCourtOrder(existingIfSameItem(existing.getCourtOrder(), edited.getCourtOrder(), CourtOrder::getId))
                .build();
    }

    /**
     * The party details are entered on the applicant, respondent and third-party screens, or,
     * for the subject, taken from the case defendant. The defence organisation association and
     * any other state set by other events are kept.
     */
    private static CourtApplicationParty mergeParty(final CourtApplicationParty existing, final CourtApplicationParty edited) {
        if (!isSameItem(existing, edited, CourtApplicationParty::getId)) {
            return edited;
        }
        return courtApplicationParty()
                .withValuesFrom(existing)
                .withPersonDetails(edited.getPersonDetails())
                .withOrganisation(edited.getOrganisation())
                .withOrganisationPersons(edited.getOrganisationPersons())
                .withProsecutingAuthority(mergeProsecutingAuthority(existing.getProsecutingAuthority(), edited.getProsecutingAuthority()))
                .withNotificationRequired(edited.getNotificationRequired())
                .withSummonsRequired(edited.getSummonsRequired())
                .withSynonym(edited.getSynonym())
                .withMasterDefendant(mergeMasterDefendant(existing.getMasterDefendant(), edited.getMasterDefendant()))
                .withUpdatedOn(edited.getUpdatedOn())
                .build();
    }

    /**
     * The user chooses the prosecutor; its details are enriched from reference data, so for the
     * same prosecutor the stored details are kept.
     */
    private static ProsecutingAuthority mergeProsecutingAuthority(final ProsecutingAuthority existing, final ProsecutingAuthority edited) {
        return existingIfSameItem(existing, edited, ProsecutingAuthority::getProsecutionAuthorityId);
    }

    private static MasterDefendant mergeMasterDefendant(final MasterDefendant existing, final MasterDefendant edited) {
        if (!isSameItem(existing, edited, MasterDefendant::getMasterDefendantId)) {
            return edited;
        }
        return masterDefendant()
                .withValuesFrom(existing)
                .withPncId(edited.getPncId())
                .withProsecutionAuthorityReference(edited.getProsecutionAuthorityReference())
                .withCpsDefendantId(edited.getCpsDefendantId())
                .withIsYouth(edited.getIsYouth())
                .withDefendantCase(edited.getDefendantCase())
                .withAssociatedPersons(edited.getAssociatedPersons())
                .withLegalEntityDefendant(edited.getLegalEntityDefendant())
                .withPersonDefendant(mergePersonDefendant(existing.getPersonDefendant(), edited.getPersonDefendant()))
                .build();
    }

    /**
     * The defendant's details come from the case. Bail and custody, which the court sets when
     * resulting, are kept.
     */
    private static PersonDefendant mergePersonDefendant(final PersonDefendant existing, final PersonDefendant edited) {
        if (isNull(existing) || isNull(edited)) {
            return edited;
        }
        return personDefendant()
                .withValuesFrom(existing)
                .withPersonDetails(edited.getPersonDetails())
                .withArrestSummonsNumber(edited.getArrestSummonsNumber())
                .withDriverNumber(edited.getDriverNumber())
                .withDriverLicenceCode(edited.getDriverLicenceCode())
                .withDriverLicenseIssue(edited.getDriverLicenseIssue())
                .withVehicleOperatorLicenceNumber(edited.getVehicleOperatorLicenceNumber())
                .withPerceivedBirthYear(edited.getPerceivedBirthYear())
                .withEmployerOrganisation(edited.getEmployerOrganisation())
                .withEmployerPayrollReference(edited.getEmployerPayrollReference())
                .withPoliceBailStatus(edited.getPoliceBailStatus())
                .withPoliceBailConditions(edited.getPoliceBailConditions())
                .build();
    }

    /**
     * Keeps an item already on the application as it is. Cases and court orders carry offences,
     * which the edit never changes, adds or removes, and details derived from the case or the
     * ordering hearing (case status, prosecutor details, results), which the edit carries as
     * initiated.
     */
    private static <T> T keepExisting(final T existing, final T edited) {
        return existing;
    }

    private static <T> T existingIfSameItem(final T existing, final T edited, final Function<T, UUID> idOf) {
        return isSameItem(existing, edited, idOf) ? existing : edited;
    }

    private static <T> boolean isSameItem(final T existing, final T edited, final Function<T, UUID> idOf) {
        return nonNull(existing) && nonNull(edited)
                && nonNull(idOf.apply(existing)) && idOf.apply(existing).equals(idOf.apply(edited));
    }

    /**
     * Merges each edited item with the existing item of the same id. Items only in the edited
     * list are kept as they are; items only in the existing list are dropped, as the edit
     * removed them.
     */
    private static <T> List<T> mergeById(final List<T> existing, final List<T> edited,
                                         final Function<T, UUID> idOf, final BinaryOperator<T> merge) {
        if (isEmpty(existing) || isEmpty(edited)) {
            return edited;
        }
        final Map<UUID, T> existingById = existing.stream()
                .filter(existingItem -> nonNull(idOf.apply(existingItem)))
                .collect(toMap(idOf, identity(), (first, second) -> first));
        return edited.stream()
                .map(editedItem -> {
                    final T existingItem = isNull(idOf.apply(editedItem)) ? null : existingById.get(idOf.apply(editedItem));
                    return isNull(existingItem) ? editedItem : merge.apply(existingItem, editedItem);
                })
                .toList();
    }
}
