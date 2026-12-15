package uk.gov.moj.cpp.progression.helper;

import static java.time.LocalDate.of;
import static java.util.Arrays.asList;
import static java.util.Collections.nCopies;
import static java.util.Collections.singletonList;
import static java.util.Optional.empty;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static uk.gov.justice.core.courts.CourtApplicationType.courtApplicationType;
import static uk.gov.justice.core.courts.CourtCentre.courtCentre;
import static uk.gov.justice.core.courts.CourtOrder.courtOrder;
import static uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence;
import static uk.gov.justice.core.courts.Offence.offence;
import static uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier;
import static uk.gov.moj.cpp.progression.helper.BreachApplicationParticularsBuilder.SPI_OUT_OFFENCE_WORDING_MAX_LENGTH;
import static uk.gov.moj.cpp.progression.helper.BreachApplicationParticularsBuilder.buildBreachApplicationParticulars;

import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class BreachApplicationParticularsBuilderTest {

    private static final String SSO_BREACH = "Commission of a further offence during the operational period of a suspended sentence order";
    private static final String SENTENCING_ACT_2020 = "In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020.";
    private static final String CRIMINAL_JUSTICE_ACT_2003 = "In accordance with Part 2 Schedule 12 to the Criminal Justice Act 2003.";
    private static final String BRISTOL = "Bristol Magistrates' Court";
    private static final String THEFT_FROM_A_SHOP = "Theft from a shop";

    @Test
    public void shouldBuildParticularsInTheAgreedFormat() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), asList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002"),
                courtOrderOffenceOf(of(2026, 4, 5), THEFT_FROM_A_SHOP, "52SB000005")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                is(SSO_BREACH + " made by Bristol Magistrates' Court on 12/01/2026 for the offences of 20/02/2026 - Theft from a shop, "
                        + "05/04/2026 - Theft from a shop (Original URN: 52SB000002, 52SB000005). "
                        + "In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @Test
    public void shouldBuildParticularsForASingleOffenceOnASingleCase() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                is(SSO_BREACH + " made by Bristol Magistrates' Court on 12/01/2026 for the offences of 20/02/2026 - Theft from a shop "
                        + "(Original URN: 52SB000002). In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @Test
    public void shouldListOffencesInTheOrderTheCourtOrderHoldsThem() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), asList(
                courtOrderOffenceOf(of(2026, 4, 5), "Criminal damage", "52SB000002"),
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                is(SSO_BREACH + " made by Bristol Magistrates' Court on 12/01/2026 for the offences of 05/04/2026 - Criminal damage, "
                        + "20/02/2026 - Theft from a shop (Original URN: 52SB000002). "
                        + "In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @Test
    public void shouldListEachUrnOnceInTheOrderFirstSeen() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), asList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000005"),
                courtOrderOffenceOf(of(2026, 3, 1), THEFT_FROM_A_SHOP, "52SB000002"),
                courtOrderOffenceOf(of(2026, 4, 5), THEFT_FROM_A_SHOP, "52SB000005")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                endsWith("(Original URN: 52SB000005, 52SB000002). In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @Test
    public void shouldFallBackToTheProsecutionAuthorityReferenceWhenTheCaseHasNoUrn() {
        final CourtOrderOffence nonPoliceCaseOffence = courtOrderOffence()
                .withOffence(offence().withStartDate(of(2026, 2, 20)).withOffenceTitle(THEFT_FROM_A_SHOP).build())
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withProsecutionAuthorityReference("TFL123456").build())
                .build();
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(nonPoliceCaseOffence));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                endsWith("(Original URN: TFL123456). In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @ParameterizedTest
    @MethodSource("legislationVariants")
    public void shouldEndTheLegislationSentenceWithExactlyOneFullStop(final String legislation, final String expectedEnding) {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, legislation), courtOrder).orElseThrow(),
                endsWith(expectedEnding));
    }

    public static Stream<Arguments> legislationVariants() {
        return Stream.of(
                arguments(SENTENCING_ACT_2020, "(Original URN: 52SB000002). In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."),
                arguments("In accordance with Part 5 of Schedule 8 to the Criminal Justice Act 2003", "(Original URN: 52SB000002). In accordance with Part 5 of Schedule 8 to the Criminal Justice Act 2003."),
                arguments(" In accordance with Part 5 of Schedule 8 to the Criminal Justice Act 2003.. ", "(Original URN: 52SB000002). In accordance with Part 5 of Schedule 8 to the Criminal Justice Act 2003."),
                arguments(null, "Theft from a shop (Original URN: 52SB000002)."),
                arguments("  ", "Theft from a shop (Original URN: 52SB000002).")
        );
    }

    @Test
    public void shouldUseTheLegislationOfTheSelectedVariantOfADualLegislationBreachType() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, CRIMINAL_JUSTICE_ACT_2003), courtOrder).orElseThrow(),
                endsWith("(Original URN: 52SB000002). " + CRIMINAL_JUSTICE_ACT_2003));
        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                endsWith("(Original URN: 52SB000002). " + SENTENCING_ACT_2020));
    }

    @Test
    public void shouldLeaveOutTheClausesWhoseDataIsMissing() {
        final CourtOrder courtOrderWithoutDetail = courtOrder().build();

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrderWithoutDetail).orElseThrow(),
                is(SSO_BREACH + ". " + SENTENCING_ACT_2020));
        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), null).orElseThrow(),
                is(SSO_BREACH + ". " + SENTENCING_ACT_2020));
    }

    @Test
    public void shouldLeaveOutTheOffenceDateWhenTheOffenceHasNone() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(
                courtOrderOffenceOf(null, THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow(),
                is(SSO_BREACH + " made by Bristol Magistrates' Court on 12/01/2026 for the offences of Theft from a shop "
                        + "(Original URN: 52SB000002). In accordance with Part 2 of Schedule 16 to the Sentencing Act 2020."));
    }

    @Test
    public void shouldReturnNothingWhenTheBreachTypeHasNoName() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), singletonList(
                courtOrderOffenceOf(of(2026, 2, 20), THEFT_FROM_A_SHOP, "52SB000002")));

        assertThat(buildBreachApplicationParticulars(applicationTypeOf(" ", SENTENCING_ACT_2020), courtOrder), is(empty()));
        assertThat(buildBreachApplicationParticulars(null, courtOrder), is(empty()));
    }

    @Test
    public void shouldNotTruncateParticularsLongerThanTheSpiOutOffenceWordingLimit() {
        final CourtOrder courtOrder = courtOrderOf(BRISTOL, of(2026, 1, 12), nCopies(60,
                courtOrderOffenceOf(of(2026, 2, 20), "Possess controlled drug of Class A with intent to supply it to another", "52SB000002")));

        final String particulars = buildBreachApplicationParticulars(applicationTypeOf(SSO_BREACH, SENTENCING_ACT_2020), courtOrder).orElseThrow();

        assertThat(particulars.length(), greaterThan(SPI_OUT_OFFENCE_WORDING_MAX_LENGTH));
        assertThat(particulars, endsWith("(Original URN: 52SB000002). " + SENTENCING_ACT_2020));
    }

    private static CourtApplicationType applicationTypeOf(final String type, final String legislation) {
        return courtApplicationType()
                .withCode("SE20511")
                .withType(type)
                .withLegislation(legislation)
                .build();
    }

    private static CourtOrder courtOrderOf(final String orderingCourtName, final LocalDate orderDate, final List<CourtOrderOffence> courtOrderOffences) {
        return courtOrder()
                .withOrderingCourt(courtCentre().withName(orderingCourtName).build())
                .withOrderDate(orderDate)
                .withCourtOrderOffences(courtOrderOffences)
                .build();
    }

    private static CourtOrderOffence courtOrderOffenceOf(final LocalDate startDate, final String offenceTitle, final String caseUrn) {
        return courtOrderOffence()
                .withOffence(offence().withStartDate(startDate).withOffenceTitle(offenceTitle).build())
                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier().withCaseURN(caseUrn).build())
                .build();
    }
}
