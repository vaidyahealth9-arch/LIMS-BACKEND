package com.halo.lims.service;

import com.halo.lims.dto.report.AnalyteResult;
import com.halo.lims.dto.report.BrandingDTO;
import com.halo.lims.dto.report.DiagnosticReportDTO;
import com.halo.lims.dto.report.DoctorSignature;
import com.halo.lims.dto.report.PatientDetails;
import com.halo.lims.dto.report.ReportMetadataDTO;
import com.halo.lims.dto.report.TestGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportRendererTest {

    private ReportRenderer reportRenderer;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());

        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(resolver);
        reportRenderer = new ReportRenderer(templateEngine);
    }

    @Test
    void smartReport_rendersUnifiedTwoColumnAnalyticsAcrossTestsAndKeepsLabResultsPageBreaks() {
        AnalyteResult ada = AnalyteResult.builder()
                .analyteName("ADA - ADENOSINE DEAMINASE, PLEURAL FLUID")
                .value("25")
                .unit("U/L")
                .referenceRange("0 - 30")
                .refLowDisplay("0")
                .refHighDisplay("30")
                .status("N")
                .statusClass("status-normal")
                .abnormal(false)
                .markerPercent(50)
                .pointCount(1)
                .method("Colorimetric")
                .build();

        AnalyteResult vitD = AnalyteResult.builder()
                .analyteName("1,25 DIHYDROXY VITAMIN D")
                .value("26.0")
                .unit("pg/mL")
                .referenceRange("19.9 - 79.3")
                .refLowDisplay("19.9")
                .refHighDisplay("79.3")
                .status("N")
                .statusClass("status-normal")
                .abnormal(false)
                .markerPercent(25)
                .pointCount(1)
                .interpretation("Within physiological range.")
                .method("CLIA")
                .build();

        AnalyteResult tsh = AnalyteResult.builder()
                .analyteName("TSH")
                .value("3.2")
                .unit("mIU/L")
                .referenceRange("0.4 - 4.5")
                .refLowDisplay("0.4")
                .refHighDisplay("4.5")
                .status("N")
                .statusClass("status-normal")
                .abnormal(false)
                .markerPercent(65)
                .pointCount(1)
                .method("ECLIA")
                .build();

        DiagnosticReportDTO dto = DiagnosticReportDTO.builder()
                .reportType("smart")
                .reportTitle("Smart Diagnostic Report")
                .withHeader(true)
                .branding(new BrandingDTO())
                .metadata(new ReportMetadataDTO(null, null, null, null, null, "01 Dec 2026 16:56"))
                .patient(new PatientDetails("user qw", "1 yrs", "male", "QWR-BLR-01", "SMP-01", "Dr. Priya Sharma", "01 Dec 2026", "01 Dec 2026", "SR-001", "Blood"))
                .insights(List.of("All tested parameters are within physiological reference ranges."))
                .testGroups(List.of(
                        TestGroup.builder().testName("[PACK ABC] ADA").analyteCount(1).analytes(List.of(ada)).build(),
                        TestGroup.builder().testName("[PACK ABC] 1,25 DIHYDROXY VITAMIN D").analyteCount(1).analytes(List.of(vitD)).build(),
                        TestGroup.builder().testName("[PACK ABC] THYROID").analyteCount(1).analytes(List.of(tsh)).build()
                ))
                .signature(new DoctorSignature("Dr. Test", "MD Pathology", null, "01 Dec 2026"))
                .build();

        String html = reportRenderer.renderReportHtml(dto);

        // Unified 2-column grid should render 2 rows for 3 analytes (row 1: ADA + Vit D, row 2: TSH + empty filler)
        assertTrue(html.contains("class=\"analytics-grid-table\""));
        assertEquals(2, countOccurrences(html, "class=\"analytics-grid-row\""));
        assertEquals(3, countOccurrences(html, "class=\"analytics-card\""));
        assertEquals(1, countOccurrences(html, "class=\"analytics-card-empty\""));

        // Each card includes its parent test/panel name
        assertTrue(html.contains("[PACK ABC] ADA"));
        assertTrue(html.contains("[PACK ABC] 1,25 DIHYDROXY VITAMIN D"));
        assertTrue(html.contains("[PACK ABC] THYROID"));

        // Lab results section still forces page-break-before: always for each test group
        assertEquals(3, countOccurrences(html, "class=\"test-group\" style=\"page-break-before: always;\""));

        // Verify OpenHTMLToPDF renders cleanly without errors
        byte[] pdf = reportRenderer.renderReportPdf(dto);
        assertNotNull(pdf);
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    @Test
    void prePrintedPadReport_omitsHeaderAndAppliesTopBottomPageMargins() {
        AnalyteResult tsh = AnalyteResult.builder()
                .analyteName("TSH")
                .value("3.2")
                .unit("mIU/L")
                .referenceRange("0.4 - 4.5")
                .status("N")
                .statusClass("status-normal")
                .build();

        BrandingDTO branding = new BrandingDTO("", "", 35, 24, 34, 24, 35, 24);
        DiagnosticReportDTO dto = DiagnosticReportDTO.builder()
                .reportType("regular")
                .reportTitle("Diagnostic Report")
                .withHeader(false)
                .branding(branding)
                .metadata(new ReportMetadataDTO(null, null, null, null, null, "01 Dec 2026 16:56"))
                .patient(new PatientDetails("Test Patient", "30 yrs", "female", "MRN-01", "SMP-01", "Dr. Rao", "01 Dec 2026", "01 Dec 2026", "SR-002", "Serum"))
                .testGroups(List.of(TestGroup.builder().testName("THYROID").analyteCount(1).analytes(List.of(tsh)).build()))
                .signature(new DoctorSignature("Dr. Test", "MD Pathology", null, "01 Dec 2026"))
                .build();

        String html = reportRenderer.renderReportHtml(dto);
        assertTrue(html.contains("margin-top: 35mm; margin-bottom: 24mm;"));
        assertFalse(html.contains("class=\"page-header\""));
        assertFalse(html.contains("class=\"page-footer\""));

        byte[] pdf = reportRenderer.renderReportPdf(dto);
        assertNotNull(pdf);
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    private int countOccurrences(String text, String sub) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) != -1) {
            count++;
            idx += sub.length();
        }
        return count;
    }
}
