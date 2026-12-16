package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Optional.ofNullable;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static org.apache.commons.collections.CollectionUtils.isEmpty;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Puts the offence results of an SJP session hearing where CAAG reads them.
 *
 * <p>A case decision made in the SJP session that granted a reopening or statutory declaration is not published under
 * its decision id. SJP copies the decision's offence results into the application's hearing and publishes that hearing
 * under the session id, with the offences under {@code courtApplications[].courtApplicationCases[]} and no
 * {@code prosecutionCases}. CAAG reads offence results from {@code prosecutionCases} only, so the case's application
 * offences are moved onto the case's defendants. The application itself is dropped, because the results of application
 * decisions are not shown on CAAG.
 *
 * <p>The plea and verdict are removed from every offence of the hearing, so CAAG shows the plea and verdict held on the
 * prosecution case and not the ones SJP published with its decision.
 */
final class SjpApplicationFlowHearing {

    private SjpApplicationFlowHearing() {
    }

    /**
     * @param defendants the case's defendants, used to find which defendant each offence belongs to
     * @return the hearing, without offence pleas and verdicts, as it is if it already has prosecution cases or has no
     * applications; otherwise with the case's application offences under the case's defendants and without the applications
     */
    static Hearing toCaseHearing(final Hearing hearing, final UUID caseId, final List<Defendant> defendants) {
        if (isNotEmpty(hearing.getProsecutionCases())) {
            return Hearing.hearing()
                    .withValuesFrom(hearing)
                    .withProsecutionCases(hearing.getProsecutionCases().stream()
                            .map(SjpApplicationFlowHearing::withoutPleasAndVerdicts)
                            .toList())
                    .build();
        }
        if (isEmpty(hearing.getCourtApplications())) {
            return hearing;
        }
        final Map<UUID, Offence> applicationOffences = getApplicationOffences(hearing.getCourtApplications(), caseId);
        final List<Defendant> defendantsWithResults = ofNullable(defendants).orElse(emptyList()).stream()
                .map(defendant -> withApplicationOffences(defendant, caseId, applicationOffences))
                .filter(defendant -> isNotEmpty(defendant.getOffences()))
                .toList();
        return Hearing.hearing()
                .withValuesFrom(hearing)
                .withCourtApplications(null)
                .withProsecutionCases(defendantsWithResults.isEmpty() ? null : singletonList(ProsecutionCase.prosecutionCase()
                        .withId(caseId)
                        .withDefendants(defendantsWithResults)
                        .build()))
                .build();
    }

    private static Map<UUID, Offence> getApplicationOffences(final List<CourtApplication> courtApplications, final UUID caseId) {
        return courtApplications.stream()
                .map(CourtApplication::getCourtApplicationCases)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(courtApplicationCase -> caseId.equals(courtApplicationCase.getProsecutionCaseId()))
                .map(CourtApplicationCase::getOffences)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .map(SjpApplicationFlowHearing::withoutPleaAndVerdict)
                .collect(toMap(Offence::getId, identity(), (first, second) -> second));
    }

    private static ProsecutionCase withoutPleasAndVerdicts(final ProsecutionCase prosecutionCase) {
        if (isEmpty(prosecutionCase.getDefendants())) {
            return prosecutionCase;
        }
        return ProsecutionCase.prosecutionCase()
                .withValuesFrom(prosecutionCase)
                .withDefendants(prosecutionCase.getDefendants().stream()
                        .map(SjpApplicationFlowHearing::withoutPleasAndVerdicts)
                        .toList())
                .build();
    }

    private static Defendant withoutPleasAndVerdicts(final Defendant defendant) {
        if (isEmpty(defendant.getOffences())) {
            return defendant;
        }
        return Defendant.defendant()
                .withValuesFrom(defendant)
                .withOffences(defendant.getOffences().stream()
                        .map(SjpApplicationFlowHearing::withoutPleaAndVerdict)
                        .toList())
                .build();
    }

    private static Offence withoutPleaAndVerdict(final Offence offence) {
        return Offence.offence()
                .withValuesFrom(offence)
                .withPlea(null)
                .withVerdict(null)
                .build();
    }

    /**
     * Only the defendant's identity and name are kept, so that the defendant's results from court hearings are not
     * shown a second time under the SJP hearing.
     */
    private static Defendant withApplicationOffences(final Defendant defendant, final UUID caseId, final Map<UUID, Offence> applicationOffences) {
        final List<Offence> offences = ofNullable(defendant.getOffences()).orElse(emptyList()).stream()
                .map(Offence::getId)
                .filter(applicationOffences::containsKey)
                .map(applicationOffences::get)
                .toList();
        return Defendant.defendant()
                .withId(defendant.getId())
                .withMasterDefendantId(defendant.getMasterDefendantId())
                .withProsecutionCaseId(caseId)
                .withPersonDefendant(defendant.getPersonDefendant())
                .withLegalEntityDefendant(defendant.getLegalEntityDefendant())
                .withOffences(offences)
                .build();
    }
}
