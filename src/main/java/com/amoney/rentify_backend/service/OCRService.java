package com.amoney.rentify_backend.service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;

@Service
public class OCRService {

    @Value("${rentify.verification.ocr.tessdata-path:}")
    private String tessdataPath;

    public String extractText(File file) {
        try {
            Tesseract tesseract = createTesseract();
            if (file.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                return extractPdfText(file, tesseract);
            }
            return tesseract.doOCR(file);
        } catch (Exception e) {
            throw new IllegalStateException("Could not extract text from uploaded document", e);
        }
    }

    public String extractText(byte[] content, String filename) {
        String suffix = ".jpg";
        if (filename != null && filename.lastIndexOf('.') >= 0) {
            String candidate = filename.substring(filename.lastIndexOf('.')).toLowerCase(Locale.ROOT);
            if (candidate.matches("\\.(jpg|jpeg|png|webp|tif|tiff|bmp|pdf)")) {
                suffix = candidate;
            }
        }

        File temporaryFile = null;
        try {
            temporaryFile = File.createTempFile("rentify-ocr-", suffix);
            Files.write(temporaryFile.toPath(), content);
            return extractText(temporaryFile);
        } catch (IOException e) {
            throw new IllegalStateException("Could not prepare document for OCR", e);
        } finally {
            if (temporaryFile != null && !temporaryFile.delete()) {
                temporaryFile.deleteOnExit();
            }
        }
    }

    private Tesseract createTesseract() {
        Tesseract tesseract = new Tesseract();
        if (tessdataPath != null && !tessdataPath.isBlank()) {
            tesseract.setDatapath("C:\\Users\\macke\\Rentify_Backend\\data\\tessdata");
        }
        tesseract.setLanguage("eng");
        return tesseract;
    }

    private String extractPdfText(File file, Tesseract tesseract) throws IOException, TesseractException {
        StringBuilder text = new StringBuilder();
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int page = 0; page < document.getNumberOfPages(); page++) {
                text.append(tesseract.doOCR(renderer.renderImageWithDPI(page, 200, ImageType.RGB)))
                        .append(System.lineSeparator());
            }
        }
        return text.toString();
    }
}
