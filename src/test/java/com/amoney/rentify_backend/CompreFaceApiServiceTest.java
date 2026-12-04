package com.amoney.rentify_backend;

import com.amoney.rentify_backend.dto.FaceAnalysisResult;
import com.amoney.rentify_backend.config.RestClientConfiguration;
import com.amoney.rentify_backend.service.CompreFaceApiService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CompreFaceApiServiceTest {

    @Test
    void applicationContextCanCreateCompreFaceService() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(RestClientConfiguration.class, CompreFaceApiService.class);
            context.refresh();

            org.junit.jupiter.api.Assertions.assertNotNull(context.getBean(CompreFaceApiService.class));
        }
    }

    @Test
    void comparesUploadedImagesAndReturnsBestSimilarityWithoutInventingLiveness() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CompreFaceApiService service = new CompreFaceApiService(builder);
        ReflectionTestUtils.setField(service, "apiUrl", "http://localhost:8000");
        ReflectionTestUtils.setField(service, "apiKey", "test-key");

        server.expect(requestTo("http://localhost:8000/api/v1/verification/verify"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andRespond(withSuccess(
                        "{\"result\":[{\"face_matches\":[{\"similarity\":0.91}]},{\"face_matches\":[{\"similarity\":0.94}]}]}",
                        MediaType.APPLICATION_JSON
                ));

        FaceAnalysisResult result = service.compareFaces(new byte[]{1, 2}, new byte[]{3, 4});

        assertEquals(0.94, result.getFaceMatchScore());
        assertNull(result.getLivenessScore());
        assertNull(result.getIsLive());
        assertNull(result.getSpoofDetected());
        server.verify();
    }

    @Test
    void returnsZeroWhenCompreFaceFindsNoFaces() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CompreFaceApiService service = new CompreFaceApiService(builder);
        ReflectionTestUtils.setField(service, "apiUrl", "http://localhost:8000");
        ReflectionTestUtils.setField(service, "apiKey", "test-key");

        server.expect(requestTo("http://localhost:8000/api/v1/verification/verify"))
                .andRespond(withSuccess("{\"result\":[]}", MediaType.APPLICATION_JSON));

        FaceAnalysisResult result = service.compareFaces(new byte[]{1}, new byte[]{2});

        assertEquals(0.0, result.getFaceMatchScore());
        assertNull(result.getIsLive());
        server.verify();
    }
}
