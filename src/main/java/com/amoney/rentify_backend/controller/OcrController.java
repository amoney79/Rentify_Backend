package com.amoney.rentify_backend.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ocr")
@RequiredArgsContructor
public class OcrController {

     private final OcrController ocrController;

     @PostMapping
     public String upload(RequestParam MultipartFile file) throw IOException {

     }
}