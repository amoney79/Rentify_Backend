package com.amoney.rentify_backend;

import com.amoney.rentify_backend.dto.IdentityExtractionResult;
import com.amoney.rentify_backend.dto.OwnershipExtractionResult;
import com.amoney.rentify_backend.service.OCRService;
import com.amoney.rentify_backend.service.OcrDocumentExtractionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OcrDocumentExtractionServiceTest {

    private OCRService ocrService;
    private OcrDocumentExtractionService extractionService;

    @BeforeEach
    void setUp() {
        ocrService = mock(OCRService.class);
        extractionService = new OcrDocumentExtractionService(ocrService);
    }

    @Test
    void extractsIdentityFieldsFromOcrText() {
        String text = """
                FULL NAME: JANE DOE
                ID NUMBER: 12345678
                DATE OF BIRTH: 12/05/1990
                DATE OF EXPIRY: 2030-10-25
                """;
        when(ocrService.extractText(any(byte[].class), eq("identity.jpg"))).thenReturn(text);

        IdentityExtractionResult result = extractionService.extractIdentityDocument(new byte[]{1}, "identity.jpg");

        assertEquals("JANE DOE", result.getFullName());
        assertEquals("12345678", result.getIdNumber());
        assertEquals("12345678", result.getDocumentNumber());
        assertEquals("1990-05-12", result.getDateOfBirth().toString());
        assertEquals("2030-10-25", result.getExpiryDate().toString());
    }

    @Test
    void leavesIdentityFieldsUnresolvedWhenOcrDoesNotFindThem() {
        when(ocrService.extractText(any(byte[].class), eq("unreadable.jpg"))).thenReturn("UNRECOGNIZED DOCUMENT");

        IdentityExtractionResult result = extractionService.extractIdentityDocument(new byte[]{1}, "unreadable.jpg");

        assertNull(result.getFullName());
        assertNull(result.getIdNumber());
        assertNull(result.getConfidence());
    }

    @Test
    void extractsPropertyFieldsFromOcrText() {
        String text = """
                REGISTERED OWNER: JANE DOE
                TITLE NO: NAIROBI/BLOCK82/4492
                PLOT NO: 142
                PARCEL NO: 82/4492
                COUNTY: NAIROBI
                PROPERTY ADDRESS: KILIMANI ROAD
                DATE OF REGISTRATION: 15/08/2018
                """;
        when(ocrService.extractText(any(byte[].class), eq("title.jpg"))).thenReturn(text);

        OwnershipExtractionResult result = extractionService.extractPropertyDocument(new byte[]{1}, "title.jpg");

        assertEquals("JANE DOE", result.getRegisteredOwnerName());
        assertEquals("NAIROBI/BLOCK82/4492", result.getTitleNumber());
        assertEquals("142", result.getPlotNumber());
        assertEquals("82/4492", result.getParcelNumber());
        assertEquals("NAIROBI", result.getCounty());
        assertEquals("KILIMANI ROAD", result.getPropertyAddress());
        assertEquals("2018-08-15", result.getRegistrationDate().toString());
    }
}
