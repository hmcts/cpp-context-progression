package uk.gov.moj.cpp.progression.query.view.service;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

/**
 * An offence's current plea and conviction in SJP ({@code sjp.query.case}), as the SJP case page shows them.
 *
 * <p>SJP clears both when it grants a reopening or statutory declaration, and sets them again when a plea is entered or a
 * decision convicts. So, unlike the plea and verdict published with an earlier SJP decision, they are always up to date.
 *
 * @param plea           SJP's plea type, for example {@code GUILTY}; {@code null} if the offence has no plea
 * @param conviction     SJP's verdict type, for example {@code PROVED_SJP}; {@code null} if the offence has no conviction
 */
public record SjpOffence(UUID id, String plea, ZonedDateTime pleaDate, String conviction, LocalDate convictionDate) {
}
