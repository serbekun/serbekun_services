package com.serbekun.ss.service.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class PdfServiceTest {

    private final PdfService service = new PdfService();

    @Test
    void rotatesOnlySelectedPagesAndKeepsTheirContent() throws IOException {
        byte[] source = pdf("one", "two", "three");

        byte[] result = service.rotate(source, "1,3", "90");

        try (PDDocument document = Loader.loadPDF(result)) {
            assertThat(document.getNumberOfPages()).isEqualTo(3);
            assertThat(rotations(document)).containsExactly(90, 0, 90);
            assertThat(pageTexts(document)).containsExactly("one", "two", "three");
        }
    }

    @Test
    void rotateWithoutPagesSelectionRotatesEveryPage() throws IOException {
        byte[] source = pdf("one", "two");

        byte[] result = service.rotate(source, null, "180");

        try (PDDocument document = Loader.loadPDF(result)) {
            assertThat(rotations(document)).containsExactly(180, 180);
        }
    }

    @Test
    void rotateAddsToExistingRotationAndAcceptsNegativeAngles() throws IOException {
        byte[] source = pdf("one", "two", "three");
        try (PDDocument document = Loader.loadPDF(source)) {
            document.getPage(0).setRotation(270);
            document.getPage(1).setRotation(90);
            document.getPage(2).setRotation(0);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            source = output.toByteArray();
        }

        byte[] result = service.rotate(source, "1,2", "90");

        try (PDDocument document = Loader.loadPDF(result)) {
            assertThat(rotations(document)).containsExactly(0, 180, 0);
        }

        try (PDDocument document = Loader.loadPDF(service.rotate(source, "3", "-90"))) {
            assertThat(rotations(document)).containsExactly(270, 90, 270);
        }
    }

    @Test
    void rotateRejectsInvalidDegrees() throws IOException {
        byte[] source = pdf("one");

        for (String degrees : Arrays.asList(null, "", "0", "360", "45", "abc")) {
            assertThatThrownBy(() -> service.rotate(source, null, degrees))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("degrees");
        }
    }

    @Test
    void pageSelectionRejectsMalformedAndOutOfRangeEntries() throws IOException {
        byte[] source = pdf("one", "two", "three");

        for (String pages : Arrays.asList("0", "4", "3-1", "1,,2", "1-", "-2", "one", "1-2-3")) {
            assertThatThrownBy(() -> service.rotate(source, pages, "90"))
                .as("pages=%s", pages)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pages");
        }
    }

    @Test
    void rejectsEmptyGarbageAndPasswordProtectedFiles() throws IOException {
        assertThatThrownBy(() -> service.inspect(new byte[0], 0))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("empty");
        assertThatThrownBy(() -> service.inspect("not a pdf".getBytes(), 0))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("not a readable PDF");

        byte[] encrypted;
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            StandardProtectionPolicy policy = new StandardProtectionPolicy(
                "owner", "user", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            encrypted = output.toByteArray();
        }

        assertThatThrownBy(() -> service.rotate(encrypted, null, "90"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("password-protected");
    }

    @Test
    void mergeFollowsFileOrderAndPerFileSelections() throws IOException {
        byte[] first = pdf("a1", "a2", "a3");
        byte[] second = pdf("b1", "b2");

        byte[] merged = service.merge(List.of(first, second), List.of("3,1", "2"));

        try (PDDocument document = Loader.loadPDF(merged)) {
            assertThat(pageTexts(document)).containsExactly("a3", "a1", "b2");
        }
    }

    @Test
    void mergeWithoutRangesTakesEveryPageAndKeepsRotation() throws IOException {
        byte[] first = pdf("a1", "a2");
        byte[] second = pdf("b1");
        try (PDDocument document = Loader.loadPDF(second)) {
            document.getPage(0).setRotation(90);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            second = output.toByteArray();
        }

        byte[] merged = service.merge(List.of(first, second), null);

        try (PDDocument document = Loader.loadPDF(merged)) {
            assertThat(pageTexts(document)).containsExactly("a1", "a2", "b1");
            assertThat(rotations(document)).containsExactly(0, 0, 90);
        }

        try (PDDocument document = Loader.loadPDF(
                service.merge(List.of(first, second), Arrays.asList(null, "")))) {
            assertThat(pageTexts(document)).containsExactly("a1", "a2", "b1");
        }
    }

    @Test
    void mergeDuplicatesAndSkipsPagesWhenAsked() throws IOException {
        byte[] source = pdf("a1", "a2", "a3");

        byte[] merged = service.merge(List.of(source), List.of("2,2,1"));

        try (PDDocument document = Loader.loadPDF(merged)) {
            assertThat(pageTexts(document)).containsExactly("a2", "a2", "a1");
        }
    }

    @Test
    void mergeRejectsBadInputAndNamesTheOffendingFile() throws IOException {
        byte[] good = pdf("a1");
        byte[] bad = "broken".getBytes();

        assertThatThrownBy(() -> service.merge(List.of(), null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("at least one");
        assertThatThrownBy(() -> service.merge(List.of(good, good), List.of("1")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("one entry per file");
        assertThatThrownBy(() -> service.merge(List.of(good, bad), null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("file 2");
        assertThatThrownBy(() -> service.merge(List.of(good, good), Arrays.asList(null, "2")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("pageRanges[1]");
        assertThatThrownBy(() -> service.merge(
                Collections.nCopies(PdfService.MAX_MERGE_FILES + 1, good), null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("at most");
    }

    @Test
    void splitWithoutGroupsMakesOnePdfPerPage() throws IOException {
        byte[] source = pdf("one", "two", "three");

        List<PdfService.PdfPart> parts = service.split(source, null);

        assertThat(parts).extracting(PdfService.PdfPart::index).containsExactly(1, 2, 3);
        List<String> texts = new ArrayList<>();
        for (PdfService.PdfPart part : parts) {
            try (PDDocument document = Loader.loadPDF(part.bytes())) {
                assertThat(document.getNumberOfPages()).isEqualTo(1);
                texts.add(new PDFTextStripper().getText(document).strip());
            }
        }
        assertThat(texts).containsExactly("one", "two", "three");
    }

    @Test
    void splitFollowsGroupsAllowingOrderRepeatsAndOmissions() throws IOException {
        byte[] source = pdf("one", "two", "three");

        List<PdfService.PdfPart> parts = service.split(
            source, List.of("3", "1-2", "1,1"));

        assertThat(parts).hasSize(3);
        assertThat(textsOf(parts.get(0))).containsExactly("three");
        assertThat(textsOf(parts.get(1))).containsExactly("one", "two");
        assertThat(textsOf(parts.get(2))).containsExactly("one", "one");
    }

    @Test
    void splitRejectsEmptyAndMalformedGroups() throws IOException {
        byte[] source = pdf("one", "two");

        assertThatThrownBy(() -> service.split(source, List.of()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("at least one");
        assertThatThrownBy(() -> service.split(source, Arrays.asList("1", " ")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("groups[1]");
        assertThatThrownBy(() -> service.split(source, List.of("3")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("groups[0]");
    }

    @Test
    void splitRefusesResultsLargerThanThePageLimit() throws IOException {
        byte[] source = pdf("one");
        String manyPages = String.join(",", Collections.nCopies(PdfService.MAX_PAGES + 1, "1"));

        assertThatThrownBy(() -> service.split(source, List.of(manyPages)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("more than");
    }

    @Test
    void inspectReportsRotationsAndRendersOnlyTheRequestedPreviews() throws IOException {
        byte[] source = pdf("one", "two", "three");
        try (PDDocument document = Loader.loadPDF(source)) {
            document.getPage(0).setRotation(90);
            document.getPage(2).setRotation(270);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            source = output.toByteArray();
        }

        PdfService.DocumentInfo info = service.inspect(source, 2);

        assertThat(info.pageCount()).isEqualTo(3);
        assertThat(info.pages()).extracting(PdfService.PageInfo::number).containsExactly(1, 2, 3);
        assertThat(info.pages()).extracting(PdfService.PageInfo::rotation).containsExactly(90, 0, 270);
        assertThat(info.pages().get(0).thumbnailPng()).isNotNull();
        assertThat(info.pages().get(1).thumbnailPng()).isNotNull();
        assertThat(info.pages().get(2).thumbnailPng()).isNull();
        // PNG signature.
        assertThat(Arrays.copyOf(info.pages().get(0).thumbnailPng(), 4))
            .containsExactly(0x89, 0x50, 0x4E, 0x47);
    }

    @Test
    void inspectWithoutPreviewOmitsThumbnailsAndValidatesItsRange() throws IOException {
        byte[] source = pdf("one", "two");

        PdfService.DocumentInfo info = service.inspect(source, 0);

        assertThat(info.pages()).allSatisfy(page -> assertThat(page.thumbnailPng()).isNull());
        assertThatThrownBy(() -> service.inspect(source, -1))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("preview");
        assertThatThrownBy(() -> service.inspect(source, PdfService.MAX_PREVIEW_PAGES + 1))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("preview");
    }

    // region fixtures

    private static byte[] pdf(String... pageTexts) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (String text : pageTexts) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(50, 700);
                    content.showText(text);
                    content.endText();
                }
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private static List<Integer> rotations(PDDocument document) {
        List<Integer> rotations = new ArrayList<>();
        for (PDPage page : document.getPages()) {
            rotations.add(Math.floorMod(page.getRotation(), 360));
        }
        return rotations;
    }

    private static List<String> pageTexts(PDDocument document) throws IOException {
        List<String> texts = new ArrayList<>();
        PDFTextStripper stripper = new PDFTextStripper();
        for (int page = 1; page <= document.getNumberOfPages(); page++) {
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            texts.add(stripper.getText(document).strip());
        }
        return texts;
    }

    private static List<String> textsOf(PdfService.PdfPart part) throws IOException {
        try (PDDocument document = Loader.loadPDF(part.bytes())) {
            return pageTexts(document);
        }
    }

    // endregion
}
