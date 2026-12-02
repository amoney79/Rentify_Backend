package com.amoney.rentify_backend.service;

import java.io.File;
import org.springframework.stereotype.Service;
import net.sourceforge.tess4j.Tesseract;

@Service
public class OCRService {
    
    public String extractText(File file){

        try{
            Tesseract  tesseract = new Tesseract();
            tesseract.setDatapath("C:/Program Files/Tesseract-OCR/tessdata");
            tesseract.setLanguage("eng");
            return tesseract.doOCR(file);
        }catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
