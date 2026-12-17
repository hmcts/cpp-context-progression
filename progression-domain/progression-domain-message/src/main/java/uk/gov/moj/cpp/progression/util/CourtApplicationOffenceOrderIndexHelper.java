package uk.gov.moj.cpp.progression.util;

import static java.util.Objects.nonNull;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence;
import static uk.gov.justice.core.courts.Offence.offence;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.progression.courts.OffenceOrderIndexes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Updates the order index of the court order offences of a court application whose offence id
 * matches a requested offence id; other offences are left untouched. Never throws: when the
 * application, its court order, or a matching offence is absent the application is returned unchanged.
 */
public final class CourtApplicationOffenceOrderIndexHelper {

    private CourtApplicationOffenceOrderIndexHelper() {
    }

    public static Map<UUID, Integer> toOrderIndexByOffenceId(final List<OffenceOrderIndexes> offenceOrderIndexes) {
        final Map<UUID, Integer> orderIndexByOffenceId = new HashMap<>();
        if (nonNull(offenceOrderIndexes)) {
            offenceOrderIndexes.stream()
                    .filter(offenceOrderIndex -> nonNull(offenceOrderIndex) && nonNull(offenceOrderIndex.getOffenceId()) && nonNull(offenceOrderIndex.getOrderIndex()))
                    .forEach(offenceOrderIndex -> orderIndexByOffenceId.put(offenceOrderIndex.getOffenceId(), offenceOrderIndex.getOrderIndex()));
        }
        return orderIndexByOffenceId;
    }

    public static boolean hasAnyMatchingCourtOrderOffence(final CourtApplication courtApplication, final Map<UUID, Integer> orderIndexByOffenceId) {
        return nonNull(courtApplication) && nonNull(courtApplication.getCourtOrder())
                && nonNull(courtApplication.getCourtOrder().getCourtOrderOffences())
                && courtApplication.getCourtOrder().getCourtOrderOffences().stream()
                .anyMatch(courtOrderOffence -> isMatching(courtOrderOffence, orderIndexByOffenceId));
    }

    public static CourtApplication updateCourtOrderOffencesOrderIndex(final CourtApplication courtApplication, final Map<UUID, Integer> orderIndexByOffenceId) {
        if (!hasAnyMatchingCourtOrderOffence(courtApplication, orderIndexByOffenceId)) {
            return courtApplication;
        }
        final CourtOrder courtOrder = courtApplication.getCourtOrder();
        return courtApplication()
                .withValuesFrom(courtApplication)
                .withCourtOrder(courtOrder()
                        .withValuesFrom(courtOrder)
                        .withCourtOrderOffences(courtOrder.getCourtOrderOffences().stream()
                                .map(courtOrderOffence -> updateCourtOrderOffence(courtOrderOffence, orderIndexByOffenceId))
                                .toList())
                        .build())
                .build();
    }

    private static CourtOrderOffence updateCourtOrderOffence(final CourtOrderOffence courtOrderOffence, final Map<UUID, Integer> orderIndexByOffenceId) {
        if (!isMatching(courtOrderOffence, orderIndexByOffenceId)) {
            return courtOrderOffence;
        }
        final Offence offence = courtOrderOffence.getOffence();
        return courtOrderOffence()
                .withValuesFrom(courtOrderOffence)
                .withOffence(offence()
                        .withValuesFrom(offence)
                        .withOrderIndex(orderIndexByOffenceId.get(offence.getId()))
                        .build())
                .build();
    }

    private static boolean isMatching(final CourtOrderOffence courtOrderOffence, final Map<UUID, Integer> orderIndexByOffenceId) {
        return nonNull(courtOrderOffence) && nonNull(courtOrderOffence.getOffence())
                && orderIndexByOffenceId.containsKey(courtOrderOffence.getOffence().getId());
    }
}
