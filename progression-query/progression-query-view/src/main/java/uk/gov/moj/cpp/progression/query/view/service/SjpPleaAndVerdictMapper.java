package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyMap;
import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpOffence;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpPleaAndVerdict;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.inject.Inject;
import javax.json.JsonObject;

/**
 * Turns SJP's current pleas and convictions into the core-domain pleas and verdicts CAAG shows, the same way SJP does
 * when it publishes a decision's results (its {@code PleaConverter} and {@code VerdictConverter}).
 */
public class SjpPleaAndVerdictMapper {

    static final String MAGISTRATES = "MAGISTRATES";

    /**
     * SJP's verdict types and the reference data verdict codes SJP publishes them as. SJP does not publish
     * {@code NO_VERDICT}.
     */
    private static final Map<String, String> VERDICT_CODES = Map.of(
            "FOUND_GUILTY", "G",
            "FOUND_NOT_GUILTY", "N",
            "PROVED_SJP", "PSJ");

    @Inject
    private ReferenceDataService referenceDataService;

    /**
     * @return each offence's plea and verdict, by offence id; reference data is only asked for verdict types if an
     * offence has a conviction
     */
    public Map<UUID, SjpPleaAndVerdict> getPleasAndVerdicts(final List<SjpOffence> offences) {
        if (offences.isEmpty()) {
            return emptyMap();
        }
        final Map<String, JsonObject> verdictTypes = offences.stream().anyMatch(SjpPleaAndVerdictMapper::hasConviction)
                ? getVerdictTypesByCode()
                : emptyMap();
        return offences.stream().collect(toMap(SjpOffence::id,
                offence -> new SjpPleaAndVerdict(toPlea(offence), toVerdict(offence, verdictTypes)),
                (first, second) -> second));
    }

    private Map<String, JsonObject> getVerdictTypesByCode() {
        return referenceDataService.getVerdictTypes(MAGISTRATES).stream()
                .filter(verdictType -> nonNull(verdictType.getString("verdictCode", null)))
                .collect(toMap(verdictType -> verdictType.getString("verdictCode"), identity(), (first, second) -> first));
    }

    private static boolean hasConviction(final SjpOffence offence) {
        return nonNull(offence.conviction()) && VERDICT_CODES.containsKey(offence.conviction());
    }

    private static Plea toPlea(final SjpOffence offence) {
        if (isNull(offence.plea())) {
            return null;
        }
        return Plea.plea()
                .withOffenceId(offence.id())
                .withPleaValue(offence.plea())
                .withPleaDate(isNull(offence.pleaDate()) ? null : offence.pleaDate().toLocalDate())
                .build();
    }

    /**
     * @return {@code null} if the offence has no conviction, or reference data has no verdict type for it
     */
    private static Verdict toVerdict(final SjpOffence offence, final Map<String, JsonObject> verdictTypes) {
        final JsonObject verdictType = hasConviction(offence) ? verdictTypes.get(VERDICT_CODES.get(offence.conviction())) : null;
        if (isNull(verdictType)) {
            return null;
        }
        return Verdict.verdict()
                .withOffenceId(offence.id())
                .withVerdictDate(offence.convictionDate())
                .withVerdictType(VerdictType.verdictType()
                        .withId(UUID.fromString(verdictType.getString("id")))
                        .withCategory(verdictType.getString("category", null))
                        .withCategoryType(verdictType.getString("categoryType", null))
                        .withVerdictCode(verdictType.getString("verdictCode", null))
                        .withCjsVerdictCode(verdictType.getString("cjsVerdictCode", null))
                        .withDescription(verdictType.getString("description", null))
                        .build())
                .build();
    }
}
