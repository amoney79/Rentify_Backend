package com.amoney.rentify_backend.service;

import com.amoney.rentify_backend.dto.FaceAnalysisResult;
import com.azure.core.http.netty.implementation.ReadTimeoutHandler;

import io.netty.channel.ChannelOption;
import reactor.netty.http.client.HttpClient;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

@Service
public class CompreFaceApiService {

    private static final String VERIFY_PATH = "/api/v1/verification/verify";

    private final RestClient restClient;

    @Value("${compreFace.api.url:}")
    private String apiUrl;

    @Value("${compreFace.api.key:}")
    private String apiKey;

    public CompreFaceApiService(RestClient.Builder restClientBuilder) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 15000)
                .responseTimeout(Duration.ofSeconds(60))
                .doOnConnect(conn -> conn.addHandlerLast(
                    new ReadTimeoutHandler(60, TimeUnit.SECONDS)));

        this.restClient = restClientBuilder
        .requestFactory((ClientHttpRequestFactory) new ReactorClientHttpConnector(httpClient))
        .build();
    }

    public FaceAnalysisResult compareFaces(byte[] idDocument, byte[] selfie) {
        if (idDocument == null || idDocument.length == 0 || selfie == null || selfie.length == 0) {
            throw new IllegalArgumentException("Both the ID document image and selfie are required for face verification");
        }
        if (apiUrl == null || apiUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("CompreFace URL and API key must be configured before face verification");
        }

        URI targetUri = verificationUri();

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("source_image", imageResource(toFaceImage(idDocument), "id-document"));
        form.add("target_image", imageResource(selfie, "selfie"));

        JsonNode response = restClient.post()
                .uri(verificationUri())
                .header("x-api-key", apiKey)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve()
                .body(JsonNode.class);
        if (response == null) {
            throw new IllegalStateException("CompreFace returned an empty verification response");
        }
        if (!response.path("result").isArray()) {
            throw new IllegalStateException("CompreFace returned a verification response with no result list");
        }

        double score = maximumSimilarity(response.path("result"));
        String details = score > 0
                ? String.format("CompreFace face-match score: %.1f%%. Liveness was not assessed.", score * 100)
                : "CompreFace did not find a matching face in the submitted images. Liveness was not assessed.";

        return FaceAnalysisResult.builder()
                .faceMatchScore(score)
                .livenessScore(null)
                .isLive(null)
                .spoofDetected(null)
                .spoofType("NOT_ASSESSED")
                .details(details)
                .rawApiResponse(response.toString())
                .build();
    }

    private URI verificationUri() {
        String baseUrl = apiUrl.replaceAll("/+$", "");
        String fullUrl = baseUrl.endsWith(VERIFY_PATH) ? baseUrl : baseUrl + VERIFY_PATH;
        URI uri = URI.create(fullUrl);
        if(uri.getScheme() == null || uri.getHost() == null ) {
            throw new IllegalStateException("Invalid coprreFace.api.url: '" + apiUrl + "'. Include scheme and host, e.g. http://localhost:8080");
        }
        return uri;
    }

    private ByteArrayResource imageResource(byte[] bytes, String name) {
        return new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return name + imageExtension(bytes);
            }
        };
    }

    private String imageExtension(byte[] bytes) {
        if (bytes.length >= 8
                && bytes[0] == (byte) 0x89
                && bytes[1] == 'P'
                && bytes[2] == 'N'
                && bytes[3] == 'G') {
            return ".png";
        }
        if (bytes.length >= 3
                && bytes[0] == (byte) 0xff
                && bytes[1] == (byte) 0xd8
                && bytes[2] == (byte) 0xff) {
            return ".jpg";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return ".webp";
        }
        return ".jpg";
    }

    private byte[] toFaceImage(byte[] document) {
        if (document.length < 5
                || document[0] != '%'
                || document[1] != 'P'
                || document[2] != 'D'
                || document[3] != 'F'
                || document[4] != '-') {
            return document;
        }

        try (PDDocument pdf = Loader.loadPDF(document)) {
            if (pdf.getNumberOfPages() == 0) {
                throw new IllegalArgumentException("The uploaded ID document PDF contains no pages");
            }
            BufferedImage firstPage = new PDFRenderer(pdf).renderImageWithDPI(0, 200, ImageType.RGB);
            ByteArrayOutputStream image = new ByteArrayOutputStream();
            if (!ImageIO.write(firstPage, "jpg", image)) {
                throw new IllegalStateException("Could not convert the ID document PDF page to an image");
            }
            return image.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not render the ID document PDF for face verification", e);
        }
    }

    private double maximumSimilarity(JsonNode result) {
        double maximum = 0.0;
        Iterator<JsonNode> faceResults = result.iterator();
        while (faceResults.hasNext()) {
            Iterator<JsonNode> matches = faceResults.next().path("face_matches").iterator();
            while (matches.hasNext()) {
                JsonNode similarity = matches.next().path("similarity");
                if (!similarity.isNumber()) {
                    throw new IllegalStateException("CompreFace response contained a face match without a numeric similarity");
                }
                double candidate = similarity.doubleValue();
                if (candidate < 0.0 || candidate > 1.0) {
                    throw new IllegalStateException("CompreFace returned a similarity outside the expected 0.0-1.0 range");
                }
                maximum = Math.max(maximum, candidate);
            }
        }
        return maximum;
    }
}
