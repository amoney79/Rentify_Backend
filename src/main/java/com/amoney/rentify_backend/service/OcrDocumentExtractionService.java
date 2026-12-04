package com.amoney.rentify_backend.service;

import com.amoney.rentify_backend.dto.IdentityExtractionResult;
import com.amoney.rentify_backend.dto.OwnershipExtractionResult;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class OcrDocumentExtractionService {

    private static final Pattern ID_NUMBER = Pattern.compile(
            "(?im)^\\s*(?:ID\\s*(?:NO\\.?|NUMBER)?|IDENTITY\\s*(?:NO\\.?|NUMBER)?|PASSPORT\\s*(?:NO\\.?|NUMBER)?)\\s*[:#-]?\\s*([A-Z0-9/-]{5,})\\s*$");
    private static final Pattern TITLE_NUMBER = Pattern.compile(
            "(?i)(?:TITLE\\s+(?:NO\\.?|NUMBER)|L\\.?R\\.?\\s+NO\\.?)\\s*[:#-]?\\s*([A-Z0-9/-]+)");

    private final OCRService ocrService;

    public OcrDocumentExtractionService(OCRService ocrService) {
        this.ocrService = ocrService;
    }

    public IdentityExtractionResult extractIdentityDocument(byte[] document, String filename) {
        String text = ocrService.extractText(document, filename);
        String fullName = labeledValue(text, "FULL\\s+NAMES?", "NAME\\s+OF\\s+(?:HOLDER|BEARER)", "NAME");
        String idNumber = firstGroup(ID_NUMBER, text);
        LocalDate dateOfBirth = dateAfterLabel(text, "DATE\\s+OF\\s+BIRTH|D\\.O\\.B\\.?|DOB");
        LocalDate expiryDate = dateAfterLabel(text, "DATE\\s+OF\\s+EXPIRY|EXPIRY\\s+DATE|VALID\\s+UNTIL");

        return IdentityExtractionResult.builder()
                .fullName(fullName)
                .idNumber(idNumber)
                .documentNumber(idNumber)
                .dateOfBirth(dateOfBirth)
                .expiryDate(expiryDate)
                .documentType("IDENTITY_DOCUMENT")
                .rawText(text)
                .build();
    }

    public OwnershipExtractionResult extractPropertyDocument(byte[] document, String filename) {
        String text = ocrService.extractText(document, filename);
        String owner = labeledValue(text, "REGISTERED\\s+OWNER", "OWNER(?:\\s+NAME)?");
        String titleNumber = firstGroup(TITLE_NUMBER, text);
        String plotNumber = labeledValue(text, "PLOT\\s+(?:NO\\.?|NUMBER)", "PLOT");
        String parcelNumber = labeledValue(text, "PARCEL\\s+(?:NO\\.?|NUMBER)", "PARCEL");
        String county = labeledValue(text, "COUNTY");
        String address = labeledValue(text, "PROPERTY\\s+ADDRESS", "ADDRESS");
        LocalDate registrationDate = dateAfterLabel(text, "DATE\\s+OF\\s+REGISTRATION|REGISTRATION\\s+DATE");

        return OwnershipExtractionResult.builder()
                .registeredOwnerName(owner)
                .titleNumber(titleNumber)
                .plotNumber(plotNumber)
                .parcelNumber(parcelNumber)
                .county(county)
                .propertyAddress(address)
                .registrationDate(registrationDate)
                .rawText(text.length() > 2000 ? text.substring(0, 2000) : text)
                .build();
    }

    private String labeledValue(String text, String... labels) {
        for (String label : labels) {
            Pattern pattern = Pattern.compile("(?im)^\\s*(?:" + label + ")\\s*[:#-]?\\s*(.+?)\\s*$");
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                return matcher.group(1).trim();
            }
        }
        return null;
    }

    private String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private LocalDate dateAfterLabel(String text, String labels) {
        Pattern pattern = Pattern.compile(
                "(?im)(?:" + labels + ")\\s*[:#-]?\\s*([0-9]{1,4}[./ -][A-Z0-9]{1,9}[./ -][0-9]{1,4})");
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? parseDate(matcher.group(1)) : null;
    }

    private LocalDate parseDate(String value) {
        String normalized = value.trim().replace('.', '/').replace('-', '/').toUpperCase(Locale.ROOT);
        List<DateTimeFormatter> formats = List.of(
                DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT),
                DateTimeFormatter.ofPattern("M/d/uuuu", Locale.ROOT),
                DateTimeFormatter.ofPattern("uuuu/M/d", Locale.ROOT),
                DateTimeFormatter.ofPattern("d/MMM/uuuu", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)
        );
        for (DateTimeFormatter format : formats) {
            try {
                return LocalDate.parse(normalized, format);
            } catch (DateTimeParseException ignored) {
                // Try the next common OCR date layout.
            }
        }
        return null;
    }

}
