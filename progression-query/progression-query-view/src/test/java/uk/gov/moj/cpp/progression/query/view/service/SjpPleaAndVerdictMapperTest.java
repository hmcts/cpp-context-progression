package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.moj.cpp.progression.query.view.service.SjpPleaAndVerdictMapper.MAGISTRATES;

import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpOffence;
import uk.gov.moj.cpp.progression.query.view.service.SjpModels.SjpPleaAndVerdict;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SjpPleaAndVerdictMapperTest {

    private static final UUID OFFENCE_ID = UUID.randomUUID();
    private static final ZonedDateTime PLEA_DATE = ZonedDateTime.parse("2026-12-02T10:15:00Z");
    private static final LocalDate CONVICTION_DATE = LocalDate.of(2026, 12, 3);
    private static final UUID PROVED_SJP_ID = UUID.randomUUID();

    @Mock
    private ReferenceDataService referenceDataService;

    @InjectMocks
    private SjpPleaAndVerdictMapper sjpPleaAndVerdictMapper;

    @Test
    void shouldMapThePleaAndTheConvictionToItsReferenceDataVerdictType() {
        when(referenceDataService.getVerdictTypes(MAGISTRATES)).thenReturn(asList(
                verdictType(UUID.randomUUID(), "G", "Guilty"),
                verdictType(PROVED_SJP_ID, "PSJ", "Proved SJP")));

        final Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts = sjpPleaAndVerdictMapper.getPleasAndVerdicts(singletonList(
                new SjpOffence(OFFENCE_ID, "GUILTY", PLEA_DATE, "PROVED_SJP", CONVICTION_DATE)));

        assertThat(pleasAndVerdicts, is(Map.of(OFFENCE_ID, new SjpPleaAndVerdict(
                Plea.plea().withOffenceId(OFFENCE_ID).withPleaValue("GUILTY").withPleaDate(LocalDate.of(2026, 12, 2)).build(),
                Verdict.verdict()
                        .withOffenceId(OFFENCE_ID)
                        .withVerdictDate(CONVICTION_DATE)
                        .withVerdictType(VerdictType.verdictType()
                                .withId(PROVED_SJP_ID)
                                .withCategory("Proved SJP")
                                .withCategoryType("GUILTY_CONVICTED")
                                .withVerdictCode("PSJ")
                                .withCjsVerdictCode("G")
                                .withDescription("Proved SJP description")
                                .build())
                        .build()))));
    }

    @Test
    void shouldGiveNoPleaOrVerdictWhenSjpHasNoneWithoutAskingReferenceData() {
        final Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts = sjpPleaAndVerdictMapper.getPleasAndVerdicts(asList(
                new SjpOffence(OFFENCE_ID, null, null, null, null),
                new SjpOffence(UUID.randomUUID(), null, null, "NO_VERDICT", null)));

        assertThat(pleasAndVerdicts.get(OFFENCE_ID), is(new SjpPleaAndVerdict(null, null)));
        assertThat(pleasAndVerdicts.size(), is(2));
        verifyNoInteractions(referenceDataService);
    }

    @Test
    void shouldGiveNoVerdictWhenReferenceDataHasNoVerdictTypeForTheConviction() {
        when(referenceDataService.getVerdictTypes(MAGISTRATES)).thenReturn(emptyList());

        final Map<UUID, SjpPleaAndVerdict> pleasAndVerdicts = sjpPleaAndVerdictMapper.getPleasAndVerdicts(singletonList(
                new SjpOffence(OFFENCE_ID, null, null, "FOUND_GUILTY", CONVICTION_DATE)));

        assertThat(pleasAndVerdicts.get(OFFENCE_ID).verdict(), is(nullValue()));
    }

    @Test
    void shouldReturnNothingWhenSjpHasNoOffences() {
        assertThat(sjpPleaAndVerdictMapper.getPleasAndVerdicts(emptyList()), is(emptyMap()));
        verifyNoInteractions(referenceDataService);
    }

    private static JsonObject verdictType(final UUID id, final String verdictCode, final String category) {
        return createObjectBuilder()
                .add("id", id.toString())
                .add("verdictCode", verdictCode)
                .add("category", category)
                .add("categoryType", "GUILTY_CONVICTED")
                .add("cjsVerdictCode", "G")
                .add("description", category + " description")
                .build();
    }
}
