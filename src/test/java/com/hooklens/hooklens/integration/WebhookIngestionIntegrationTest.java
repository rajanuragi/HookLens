package com.hooklens.hooklens.integration;

import org.springframework.transaction.annotation.Transactional;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import org.springframework.test.web.servlet.MvcResult;
import com.hooklens.hooklens.entity.ApiKey;
import com.hooklens.hooklens.repository.ApiKeyRepository;
import com.hooklens.hooklens.entity.User;
import com.hooklens.hooklens.entity.WebhookEndpoint;
import com.hooklens.hooklens.repository.UserRepository;
import com.hooklens.hooklens.repository.WebhookEndpointRepository;
import com.hooklens.hooklens.repository.WebhookEventRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Transactional

class WebhookIngestionIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WebhookEndpointRepository endpointRepository;

    @Autowired
    private WebhookEventRepository eventRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ApiKeyRepository apiKeyRepository;

    private static final String TEST_API_KEY =
            "hl_live_abcdef123456_abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ";

    private static final String TEST_API_KEY_PREFIX =
            "abcdef123456";


    private void createTestApiKey() {
        User user = new User();
        user.setName("Exception Test User");
        user.setEmail(
                "exception-" + java.util.UUID.randomUUID() + "@example.com"
        );
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        ApiKey apiKey = new ApiKey();
        apiKey.setUser(savedUser);
        apiKey.setName("Exception Test API Key");
        apiKey.setKeyPrefix(TEST_API_KEY_PREFIX);
        apiKey.setKeyHash(passwordEncoder.encode(TEST_API_KEY));

        apiKeyRepository.saveAndFlush(apiKey);
    }


    @Test
    void shouldReceiveWebhookAndSaveEventInDatabase() throws Exception {

        // 1. Create test user
        User user = new User();
        user.setName("Integration Test User");
        user.setEmail("integration-test@example.com");
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        // 2. Create webhook token
        String token =
                "hl_ep_a1b2c3d4e5f6_test-secret-value";

        // 3. Create webhook endpoint
        WebhookEndpoint endpoint = new WebhookEndpoint();

        endpoint.setUser(savedUser);
        endpoint.setName("Integration Test Endpoint");
        endpoint.setTokenPrefix("a1b2c3d4e5f6");
        endpoint.setTokenHash(
                passwordEncoder.encode(token)
        );

        WebhookEndpoint savedEndpoint =
                endpointRepository.save(endpoint);

        // 4. Prepare webhook payload
        String payload =
                "{\"orderId\":123,\"status\":\"PAID\"}";

        // 5. Send HTTP POST request
        mockMvc.perform(
                        post("/e/" + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.eventId").exists());

        // 6. Verify event was saved in PostgreSQL
        var events = eventRepository
                .findAllByEndpoint_IdOrderByReceivedAtDesc(
                        savedEndpoint.getId()
                );

        assertThat(events).hasSize(1);

        assertThat(events.get(0).getHttpMethod())
                .isEqualTo("POST");

        assertThat(new String(
                events.get(0).getRawBody(),
                java.nio.charset.StandardCharsets.UTF_8
        )).isEqualTo(payload);

        assertThat(events.get(0).getParsedJson())
                .isNotNull();

        // 7. Verify endpoint timestamp was updated
        WebhookEndpoint updatedEndpoint =
                endpointRepository.findById(
                        savedEndpoint.getId()
                ).orElseThrow();

        assertThat(updatedEndpoint.getLastReceivedAt())
                .isNotNull();
    }

    @Test
    void shouldRejectInvalidWebhookToken() throws Exception {

        // Create test user
        User user = new User();
        user.setName("Invalid Token Test User");
        user.setEmail(
                "invalid-token-" + java.util.UUID.randomUUID()
                        + "@example.com"
        );
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        // Generate a unique valid prefix
        String prefix = java.util.UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);

        String validToken =
                "hl_ep_" + prefix + "_correct-secret";

        // Create endpoint with valid token hash
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setUser(savedUser);
        endpoint.setName("Invalid Token Test Endpoint");
        endpoint.setTokenPrefix(prefix);
        endpoint.setTokenHash(
                passwordEncoder.encode(validToken)
        );

        WebhookEndpoint savedEndpoint =
                endpointRepository.save(endpoint);

        // Send request using an incorrect secret
        String invalidToken =
                "hl_ep_" + prefix + "_wrong-secret";

        mockMvc.perform(
                        post("/e/" + invalidToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"test\":\"data\"}")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid webhook token"));

        // Verify no event was saved
        assertThat(
                eventRepository.countByEndpoint_Id(
                        savedEndpoint.getId()
                )
        ).isZero();
    }

    @Test
    void shouldRejectRevokedWebhookEndpoint() throws Exception {

        // 1. Create test user
        User user = new User();
        user.setName("Revoked Endpoint Test User");
        user.setEmail(
                "revoked-" + java.util.UUID.randomUUID()
                        + "@example.com"
        );
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        // 2. Create webhook token
        String prefix = java.util.UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);

        String token =
                "hl_ep_" + prefix + "_revoked-test-secret";

        // 3. Create revoked endpoint
        WebhookEndpoint endpoint = new WebhookEndpoint();

        endpoint.setUser(savedUser);
        endpoint.setName("Revoked Test Endpoint");
        endpoint.setTokenPrefix(prefix);
        endpoint.setTokenHash(
                passwordEncoder.encode(token)
        );
        endpoint.setRevokedAt(
                java.time.LocalDateTime.now()
        );

        WebhookEndpoint savedEndpoint =
                endpointRepository.save(endpoint);

        // 4. Send request using revoked token
        mockMvc.perform(
                        post("/e/" + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"test\":\"revoked\"}")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid webhook token"));

        // 5. Verify no event was saved
        assertThat(
                eventRepository.countByEndpoint_Id(
                        savedEndpoint.getId()
                )
        ).isZero();
    }

    @Test
    void shouldRejectWebhookPayloadLargerThanOneMB() throws Exception {

        // Create a payload slightly larger than 1 MB
        byte[] oversizedBody = new byte[
                (1024 * 1024) + 1
                ];

        // Send oversized request
        mockMvc.perform(
                        post("/e/test-token")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(oversizedBody)
                )
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.message")
                        .value("Request body exceeds 1 MB limit"));
    }

    @Test
    void shouldAcceptMalformedJsonAndPreserveRawBody() throws Exception {

        // 1. Create test user
        User user = new User();
        user.setName("Malformed JSON Test User");
        user.setEmail(
                "malformed-" + java.util.UUID.randomUUID()
                        + "@example.com"
        );
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        // 2. Create valid webhook token
        String prefix = java.util.UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);

        String token =
                "hl_ep_" + prefix + "_malformed-test-secret";

        // 3. Create webhook endpoint
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setUser(savedUser);
        endpoint.setName("Malformed JSON Test Endpoint");
        endpoint.setTokenPrefix(prefix);
        endpoint.setTokenHash(
                passwordEncoder.encode(token)
        );

        WebhookEndpoint savedEndpoint =
                endpointRepository.save(endpoint);

        // 4. Prepare intentionally malformed JSON
        String malformedJson = "{\"orderId\":123,";

        // 5. Send webhook request
        mockMvc.perform(
                        post("/e/" + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(malformedJson)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));

        // 6. Verify event was saved
        var events = eventRepository
                .findAllByEndpoint_IdOrderByReceivedAtDesc(
                        savedEndpoint.getId()
                );

        assertThat(events).hasSize(1);

        // 7. Original payload must remain unchanged
        assertThat(
                new String(
                        events.get(0).getRawBody(),
                        java.nio.charset.StandardCharsets.UTF_8
                )
        ).isEqualTo(malformedJson);

        // 8. Invalid JSON must not be parsed
        assertThat(events.get(0).getParsedJson()).isNull();
    }


    @Test
    void shouldRedactSensitiveJsonInApiResponseButPreserveOriginalInDatabase()
            throws Exception {

        // 1. Create test user
        User user = new User();
        user.setName("Redaction Test User");
        user.setEmail("redaction-test@example.com");
        user.setPasswordHash(passwordEncoder.encode("test-password"));
        user = userRepository.save(user);

        // 2. Create API key
        ApiKey apiKey = new ApiKey();
        apiKey.setUser(user);
        apiKey.setName("Integration Test Key");
        apiKey.setKeyPrefix(TEST_API_KEY_PREFIX);
        apiKey.setKeyHash(passwordEncoder.encode(TEST_API_KEY));

        ApiKey savedApiKey = apiKeyRepository.saveAndFlush(apiKey);

        // Verify API key was saved
        assertThat(
                apiKeyRepository.findByKeyPrefix(TEST_API_KEY_PREFIX)
        ).isPresent();

        // Verify API key hash matches
        assertThat(
                passwordEncoder.matches(
                        TEST_API_KEY,
                        savedApiKey.getKeyHash()
                )
        ).isTrue();

        // Verify API key format
        assertThat(TEST_API_KEY).hasSize(64);

        // 3. Create webhook endpoint
        String webhookToken =
                "hl_ep_123456789abc_test-webhook-secret";

        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setUser(user);
        endpoint.setName("Redaction Test Endpoint");
        endpoint.setTokenPrefix("123456789abc");
        endpoint.setTokenHash(passwordEncoder.encode(webhookToken));
        endpoint = endpointRepository.save(endpoint);

        // 4. Send sensitive JSON payload
        String payload = """
            {
                "orderId": 123,
                "password": "original-password",
                "access_token": "original-access-token",
                "user": {
                    "email": "test@example.com",
                    "secret": "original-secret"
                }
            }
            """;

        mockMvc.perform(post("/e/" + webhookToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());

        // 5. Verify event saved in database
        var savedEvents =
                eventRepository.findAllByEndpoint_IdOrderByReceivedAtDesc(
                        endpoint.getId()
                );

        assertThat(savedEvents).hasSize(1);

        var savedEvent = savedEvents.get(0);

        // 6. Fetch event through developer API
        MvcResult result = mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/developer/events/" + savedEvent.getId())
                        .header("X-API-Key", TEST_API_KEY)
        ).andReturn();

        // Check whether API key filter processed the request
        ApiKey updatedApiKey = apiKeyRepository
                .findById(savedApiKey.getId())
                .orElseThrow();

        assertThat(updatedApiKey.getLastUsedAt())
                .as("API key filter should update lastUsedAt")
                .isNotNull();

        // Check HTTP response
        assertThat(result.getResponse().getStatus())
                .isEqualTo(200);

        String response = result.getResponse().getContentAsString();

        assertThat(response).doesNotContain("original-password");
        assertThat(response).doesNotContain("original-access-token");
        assertThat(response).doesNotContain("original-secret");

        // 7. Verify original JSON remains unchanged in database
        String databaseJson = savedEvent.getParsedJson();

        assertThat(databaseJson).contains("original-password");
        assertThat(databaseJson).contains("original-access-token");
        assertThat(databaseJson).contains("original-secret");
    }

    @Test
    void shouldRedactSensitiveHeadersAndQueryParameters() throws Exception {

        // 1. Create test user
        User user = new User();
        user.setName("Redaction Test User");
        user.setEmail(
                "redaction-" + java.util.UUID.randomUUID()
                        + "@example.com"
        );
        user.setPasswordHash(
                passwordEncoder.encode("test-password")
        );

        User savedUser = userRepository.save(user);

        // 2. Create webhook token
        String prefix = java.util.UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);

        String token =
                "hl_ep_" + prefix + "_redaction-test-secret";

        // 3. Create endpoint
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setUser(savedUser);
        endpoint.setName("Redaction Test Endpoint");
        endpoint.setTokenPrefix(prefix);
        endpoint.setTokenHash(
                passwordEncoder.encode(token)
        );

        WebhookEndpoint savedEndpoint =
                endpointRepository.save(endpoint);

        // 4. Send request containing sensitive data
        mockMvc.perform(
                        post("/e/" + token + "?api_key=query-secret&status=paid")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-API-Key", "my-secret-api-key")
                                .header("X-Auth-Token", "secret-token")
                                .content("{\"orderId\":123}")
                )
                .andExpect(status().isOk());

        // 5. Retrieve saved event
        var events = eventRepository
                .findAllByEndpoint_IdOrderByReceivedAtDesc(
                        savedEndpoint.getId()
                );

        assertThat(events).hasSize(1);

        var event = events.get(0);

        // 6. Verify sensitive headers are redacted
        assertThat(event.getRequestHeaders())
                .contains("[REDACTED]")
                .doesNotContain("my-secret-api-key")
                .doesNotContain("secret-token");

        // 7. Verify query parameters are redacted
        assertThat(event.getQueryParameters())
                .contains("[REDACTED]")
                .doesNotContain("query-secret");
    }

    @Test
    void shouldRejectRequestWhenApiKeyIsMissing() throws Exception {

        mockMvc.perform(
                        get("/api/v1/developer/events")
                )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectRequestWhenApiKeyIsInvalid() throws Exception {

        mockMvc.perform(
                        get("/api/v1/developer/events")
                                .header("X-API-Key", "invalid-api-key")
                )
                .andExpect(status().isUnauthorized());
    }
    @Test
    void shouldRejectRequestWhenApiKeyIsRevoked() throws Exception {

        User user = new User();
        user.setName("Revoked API Key Test User");
        user.setEmail("revoked-api-" + java.util.UUID.randomUUID() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode("test-password"));

        User savedUser = userRepository.save(user);

        ApiKey apiKey = new ApiKey();
        apiKey.setUser(savedUser);
        apiKey.setName("Revoked Test Key");
        apiKey.setKeyPrefix(TEST_API_KEY_PREFIX);
        apiKey.setKeyHash(passwordEncoder.encode(TEST_API_KEY));
        apiKey.setRevokedAt(java.time.LocalDateTime.now());

        apiKeyRepository.saveAndFlush(apiKey);

        mockMvc.perform(
                        get("/api/v1/developer/events")
                                .header("X-API-Key", TEST_API_KEY)
                )
                .andExpect(status().isUnauthorized());
    }
    @Test
    void shouldRejectRequestWhenRateLimitIsExceeded() throws Exception {

        User user = new User();
        user.setName("Rate Limit Test User");
        user.setEmail("rate-limit-" + java.util.UUID.randomUUID() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode("test-password"));
        User savedUser = userRepository.save(user);

        ApiKey apiKey = new ApiKey();
        apiKey.setUser(savedUser);
        apiKey.setName("Rate Limit Test Key");
        apiKey.setKeyPrefix(TEST_API_KEY_PREFIX);
        apiKey.setKeyHash(passwordEncoder.encode(TEST_API_KEY));
        apiKeyRepository.saveAndFlush(apiKey);

        // Send 100 requests; they should pass the rate limiter.
        for (int i = 0; i < 100; i++) {
            mockMvc.perform(
                    get("/api/v1/developer/events/" + java.util.UUID.randomUUID())
                            .header("X-API-Key", TEST_API_KEY)
            ).andExpect(status().isNotFound());
        }

        // The 101st request should be rate limited.
        mockMvc.perform(
                get("/api/v1/developer/events/" + java.util.UUID.randomUUID())
                        .header("X-API-Key", TEST_API_KEY)
        ).andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldReturnBadRequestForInvalidEventUuid() throws Exception {

        createTestApiKey();

        mockMvc.perform(
                        get("/api/v1/developer/events/invalid-uuid")
                                .header("X-API-Key", TEST_API_KEY)
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldReturnBadRequestForInvalidPaginationParameter() throws Exception {

        createTestApiKey();

        mockMvc.perform(
                        get("/api/v1/developer/endpoints/"
                                + java.util.UUID.randomUUID() + "/events")
                                .param("page", "invalid")
                                .header("X-API-Key", TEST_API_KEY)
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldReturnMethodNotAllowedForUnsupportedHttpMethod() throws Exception {

        createTestApiKey();

        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .patch("/api/v1/developer/events/" + java.util.UUID.randomUUID())
                                .header("X-API-Key", TEST_API_KEY)
                )
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void shouldReturnNotFoundForUnknownEndpoint() throws Exception {

        createTestApiKey();

        mockMvc.perform(
                        get("/api/v1/developer/unknown-resource")
                                .header("X-API-Key", TEST_API_KEY)
                )
                .andExpect(status().isNotFound());
    }
}