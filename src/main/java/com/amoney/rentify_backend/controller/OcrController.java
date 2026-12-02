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