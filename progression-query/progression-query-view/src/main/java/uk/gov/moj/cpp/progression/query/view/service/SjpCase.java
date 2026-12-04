package uk.gov.moj.cpp.progression.query.view.service;

import static java.util.Collections.emptyList;

import java.util.List;

/**
 * What CAAG needs from an SJP case ({@code sjp.query.case}): its decisions and its offences' current pleas and convictions.
 */
public record SjpCase(List<SjpCaseDecision> decisions, List<SjpOffence> offences) {

    public static SjpCase empty() {
        return new SjpCase(emptyList(), emptyList());
    }
}
