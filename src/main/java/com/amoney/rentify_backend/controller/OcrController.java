import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ocr")
@RequiredArgsContructor
public class OcrController {

     private final OcrController ocrController;

     @PostMappig
     public String upload(RequestParam MultipartFile file) throw IOException {
          
     }
}