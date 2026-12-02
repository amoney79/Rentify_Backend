package com.amoney.rentify_backend.controller;

import com.amoney.rentify_backend.service.OCRService;

import java.io.File;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/ocr")
@RequiredArgsConstructor
public class OcrController {

    private final OCRService ocrService;

    @PostMapping
    public String upload( @RequestParam MultipartFile file) throws IOException {

        File temp = File.createTempFile("ocr", ".jpg");

        file.transferTo(temp);

        return ocrService.extractText(temp);
    }
}