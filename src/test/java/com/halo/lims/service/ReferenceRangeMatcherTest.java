package com.halo.lims.service;

import com.halo.lims.model.Patient;
import com.halo.lims.model.ReferenceRange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReferenceRangeMatcherTest {

    private final ReferenceRangeMatcher matcher = new ReferenceRangeMatcher();

    @Test
    void matchesGenderAndAgeSpecifically() {
        ReferenceRange pediatric = ReferenceRange.builder()
                .id(1)
                .minAgeYears(0)
                .maxAgeYears(12)
                .lowValue(new BigDecimal("11.0"))
                .highValue(new BigDecimal("14.0"))
                .build();
        ReferenceRange adultMale = ReferenceRange.builder()
                .id(2)
                .gender("male")
                .minAgeYears(13)
                .maxAgeYears(120)
                .lowValue(new BigDecimal("13.5"))
                .highValue(new BigDecimal("17.5"))
                .build();
        ReferenceRange adultFemale = ReferenceRange.builder()
                .id(3)
                .gender("female")
                .minAgeYears(13)
                .maxAgeYears(120)
                .lowValue(new BigDecimal("12.0"))
                .highValue(new BigDecimal("15.5"))
                .build();

        Patient femalePatient = new Patient();
        femalePatient.setGender("female");
        femalePatient.setDateOfBirth(LocalDate.now().minusYears(30));

        ReferenceRange result = matcher.resolveBestMatch(List.of(pediatric, adultMale, adultFemale), femalePatient);
        assertNotNull(result);
        assertEquals(3, result.getId());

        Patient childPatient = new Patient();
        childPatient.setGender("male");
        childPatient.setDateOfBirth(LocalDate.now().minusYears(6));

        ReferenceRange childResult = matcher.resolveBestMatch(List.of(pediatric, adultMale, adultFemale), childPatient);
        assertNotNull(childResult);
        assertEquals(1, childResult.getId());
    }
}
