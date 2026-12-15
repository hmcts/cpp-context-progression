package uk.gov.moj.cpp.progression.helper;

import static java.lang.String.join;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.Objects.isNull;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toCollection;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static org.apache.commons.lang3.StringUtils.stripEnd;
import static org.slf4j.LoggerFactory.getLogger;
import static uk.gov.moj.cpp.progression.domain.constant.DateTimeFormats.DATE_SLASHED_DD_MM_YYYY;

import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;

/**
 * Composes the particulars of a commission / conviction of a further offence breach application
 * raised against an active court order (CHD-3220), e.g.
 * <pre>
 * Commission of a further offence during the operational period of a suspended sentence order made
 * by Bristol Magistrates' Court on 12/01/2026 for the offences of 20/02/2026 - Theft from a shop,
 * 05/04/2026 - Theft from a shop (Original URN: 52SB000002, 52SB000005). In accordance with Part 2
 * of Schedule 16 to the Sentencing Act 2020.
 * </pre>
 * Each clause is left out when its data is missing, so the text never carries a "null".
 */
public final class BreachApplicationParticularsBuilder {

    /**
     * maxLength of the SPI-OUT OffenceWordingType the particulars are sent to the police in.
     */
    static final int SPI_OUT_OFFENCE_WORDING_MAX_LENGTH = 2500;

    private static final Logger LOGGER = getLogger(BreachApplicationParticularsBuilder.class);
    private static final DateTimeFormatter DATE_FORMATTER = ofPattern(DATE_SLASHED_DD_MM_YYYY.getValue());
    private static final String LIST_SEPARATOR = ", ";
    private static final String FULL_STOP = ".";

    private BreachApplicationParticularsBuilder() {
    }

    public static Optional<String> buildBreachApplicationParticulars(final CourtApplicationType applicationType, final CourtOrder courtOrder) {
        if (isNull(applicationType) || isBlank(applicationType.getType())) {
            return empty();
        }

        final String particulars = applicationType.getType().trim()
                + madeByClause(courtOrder)
                + orderDateClause(courtOrder)
                + offencesClause(courtOrder)
                + originalUrnClause(courtOrder)
                + FULL_STOP
                + legislationSentence(applicationType);

        if (particulars.length() > SPI_OUT_OFFENCE_WORDING_MAX_LENGTH) {
            LOGGER.warn("Breach application particulars for application type {} are {} characters long, over the SPI-OUT offence wording limit of {}",
                    applicationType.getCode(), particulars.length(), SPI_OUT_OFFENCE_WORDING_MAX_LENGTH);
        }

        return of(particulars);
    }

    private static String madeByClause(final CourtOrder courtOrder) {
        return ofNullable(courtOrder)
                .map(CourtOrder::getOrderingCourt)
                .map(CourtCentre::getName)
                .filter(StringUtils::isNotBlank)
                .map(name -> " made by " + name.trim())
                .orElse("");
    }

    private static String orderDateClause(final CourtOrder courtOrder) {
        return ofNullable(courtOrder)
                .map(CourtOrder::getOrderDate)
                .map(orderDate -> " on " + orderDate.format(DATE_FORMATTER))
                .orElse("");
    }

    private static String offencesClause(final CourtOrder courtOrder) {
        final String offences = courtOrderOffences(courtOrder)
                .map(CourtOrderOffence::getOffence)
                .filter(Objects::nonNull)
                .map(BreachApplicationParticularsBuilder::offenceEntry)
                .filter(StringUtils::isNotBlank)
                .collect(joining(LIST_SEPARATOR));

        return isBlank(offences) ? "" : " for the offences of " + offences;
    }

    private static String offenceEntry(final Offence offence) {
        return Stream.of(
                        ofNullable(offence.getStartDate()).map(startDate -> startDate.format(DATE_FORMATTER)).orElse(null),
                        isNotBlank(offence.getOffenceTitle()) ? offence.getOffenceTitle().trim() : null)
                .filter(Objects::nonNull)
                .collect(joining(" - "));
    }

    private static String originalUrnClause(final CourtOrder courtOrder) {
        final LinkedHashSet<String> urns = courtOrderOffences(courtOrder)
                .map(CourtOrderOffence::getProsecutionCaseIdentifier)
                .filter(Objects::nonNull)
                .map(BreachApplicationParticularsBuilder::caseReference)
                .flatMap(Optional::stream)
                .collect(toCollection(LinkedHashSet::new));

        return urns.isEmpty() ? "" : " (Original URN: " + join(LIST_SEPARATOR, urns) + ")";
    }

    private static Optional<String> caseReference(final ProsecutionCaseIdentifier prosecutionCaseIdentifier) {
        if (isNotBlank(prosecutionCaseIdentifier.getCaseURN())) {
            return of(prosecutionCaseIdentifier.getCaseURN().trim());
        }
        if (isNotBlank(prosecutionCaseIdentifier.getProsecutionAuthorityReference())) {
            return of(prosecutionCaseIdentifier.getProsecutionAuthorityReference().trim());
        }
        return empty();
    }

    private static String legislationSentence(final CourtApplicationType applicationType) {
        final String legislation = stripEnd(ofNullable(applicationType.getLegislation()).map(String::trim).orElse(""), ". ");
        return isBlank(legislation) ? "" : " " + legislation + FULL_STOP;
    }

    private static Stream<CourtOrderOffence> courtOrderOffences(final CourtOrder courtOrder) {
        return ofNullable(courtOrder)
                .map(CourtOrder::getCourtOrderOffences)
                .map(List::stream)
                .orElseGet(Stream::empty)
                .filter(Objects::nonNull);
    }
}
