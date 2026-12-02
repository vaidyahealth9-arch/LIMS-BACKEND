package com.halo.lims.service;

import com.halo.lims.dto.report.AnalyteResult;
import com.halo.lims.dto.report.DiagnosticReportDTO;
import com.halo.lims.dto.report.TestGroup;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.svgsupport.BatikSVGDrawer;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class ReportRenderer {

    /**
     * Flattened analyte card model pairing each analyte with its parent test/panel name
     * for continuous 2-column Result Analytics layout.
     */
    public static class AnalyticsCard {
        private final String testName;
        private final AnalyteResult analyte;

        public AnalyticsCard(String testName, AnalyteResult analyte) {
            this.testName = testName;
            this.analyte = analyte;
        }

        public String getTestName() {
            return testName;
        }

        public AnalyteResult getAnalyte() {
            return analyte;
        }
    }

    private final TemplateEngine templateEngine;

    public ReportRenderer(TemplateEngine templateEngine) {
        this.templateEngine = templateEngine;
    }

    public String renderReportHtml(DiagnosticReportDTO reportDto) {
        try {
            Context context = new Context(Locale.ENGLISH);
            context.setVariable("report", reportDto);
            context.setVariable("analyticsCards", buildAnalyticsCards(reportDto));
            return templateEngine.process("report-template", context);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render report HTML", ex);
        }
    }

    private List<AnalyticsCard> buildAnalyticsCards(DiagnosticReportDTO reportDto) {
        List<AnalyticsCard> cards = new ArrayList<>();
        if (reportDto == null || reportDto.getTestGroups() == null) {
            return cards;
        }
        for (TestGroup group : reportDto.getTestGroups()) {
            if (group.getAnalytes() == null) {
                continue;
            }
            for (AnalyteResult analyte : group.getAnalytes()) {
                cards.add(new AnalyticsCard(group.getTestName(), analyte));
            }
        }
        return cards;
    }

    public byte[] renderReportPdf(DiagnosticReportDTO reportDto) {
        try {
            String html = renderReportHtml(reportDto);
            try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
                PdfRendererBuilder builder = new PdfRendererBuilder();
                builder.useFastMode();
                builder.useSVGDrawer(new BatikSVGDrawer());
                builder.useDefaultPageSize(210, 297, BaseRendererBuilder.PageSizeUnits.MM);
                builder.withHtmlContent(html, null);
                builder.toStream(outputStream);
                builder.run();
                return outputStream.toByteArray();
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render report PDF", ex);
        }
    }
}
