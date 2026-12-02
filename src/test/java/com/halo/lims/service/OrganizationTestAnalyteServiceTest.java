package com.halo.lims.service;

import com.halo.lims.model.Organization;
import com.halo.lims.model.OrganizationTestAnalyteMapping;
import com.halo.lims.model.Test;
import com.halo.lims.model.TestAnalyte;
import com.halo.lims.repository.OrganizationRepository;
import com.halo.lims.repository.OrganizationTestAnalyteMappingRepository;
import com.halo.lims.repository.OrganizationTestAnalyteRepository;
import com.halo.lims.repository.TestAnalyteRepository;
import com.halo.lims.repository.TestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationTestAnalyteServiceTest {

    @Mock
    private OrganizationTestAnalyteRepository organizationTestAnalyteRepository;

    @Mock
    private OrganizationTestAnalyteMappingRepository organizationTestAnalyteMappingRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private TestRepository testRepository;

    @Mock
    private TestAnalyteRepository testAnalyteRepository;

    @InjectMocks
    private OrganizationTestAnalyteService organizationTestAnalyteService;

    private Organization organization;
    private Test customTest;
    private TestAnalyte analyte1;
    private TestAnalyte analyte2;

    @BeforeEach
    void setUp() {
        organization = new Organization();
        organization.setId(10);

        customTest = new Test();
        customTest.setId(200);
        customTest.setTestName("Thyroid Profile");

        analyte1 = new TestAnalyte();
        analyte1.setId(11);
        analyte1.setAnalyteName("T3");

        analyte2 = new TestAnalyte();
        analyte2.setId(12);
        analyte2.setAnalyteName("TSH");
    }

    @org.junit.jupiter.api.Test
    void bulkUpdateOrganizationTestAnalytes_replacesMappingsAndDeduplicatesOrder() {
        when(organizationRepository.findById(10)).thenReturn(Optional.of(organization));
        when(testRepository.findById(200)).thenReturn(Optional.of(customTest));
        when(testAnalyteRepository.findById(11)).thenReturn(Optional.of(analyte1));
        when(testAnalyteRepository.findById(12)).thenReturn(Optional.of(analyte2));

        organizationTestAnalyteService.bulkUpdateOrganizationTestAnalytes(10, 200, Arrays.asList(11, 12, 11));

        verify(organizationTestAnalyteMappingRepository).deleteByOrganizationIdAndTestId(10, 200);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrganizationTestAnalyteMapping>> captor = ArgumentCaptor.forClass(List.class);
        verify(organizationTestAnalyteMappingRepository).saveAll(captor.capture());

        List<OrganizationTestAnalyteMapping> saved = captor.getValue();
        assertEquals(2, saved.size());
        assertEquals(11, saved.get(0).getTestAnalyte().getId());
        assertEquals(0, saved.get(0).getDisplayOrder());
        assertEquals(200, saved.get(0).getTest().getId());
        assertEquals(12, saved.get(1).getTestAnalyte().getId());
        assertEquals(1, saved.get(1).getDisplayOrder());
    }
}
