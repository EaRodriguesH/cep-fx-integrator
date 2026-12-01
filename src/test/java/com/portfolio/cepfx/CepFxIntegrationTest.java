package com.portfolio.cepfx;

import com.sun.net.httpserver.HttpServer;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CepFxIntegrationTest {

    private static HttpServer stubServer;
    private static final AtomicInteger cepOkCalls = new AtomicInteger();
    private static final AtomicInteger cepRetryCalls = new AtomicInteger();
    private static final AtomicInteger cepTimeoutCalls = new AtomicInteger();
    private static final AtomicInteger cepRateLimitCalls = new AtomicInteger();
    private static final AtomicInteger cepBadRequestCalls = new AtomicInteger();
    private static final AtomicInteger fxCalls = new AtomicInteger();

    @LocalServerPort
    private int port;

    @Autowired
    private CacheManager cacheManager;

    @BeforeAll
    static void startStubServer() throws IOException {
        stubServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stubServer.setExecutor(Executors.newCachedThreadPool());

        // ViaCEP stub
        stubServer.createContext("/ws/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.contains("01001000")) {
                cepOkCalls.incrementAndGet();
                respond(exchange, 200, """
                        {"cep":"01001-000","logradouro":"Praca da Se","bairro":"Se","localidade":"Sao Paulo","uf":"SP"}
                        """);
            } else if (path.contains("99999999")) {
                respond(exchange, 200, "{\"erro\":true}");
            } else if (path.contains("20040020")) {
                int attempt = cepRetryCalls.incrementAndGet();
                if (attempt < 3) {
                    respond(exchange, 503, "{\"error\":\"temporary unavailable\"}");
                } else {
                    respond(exchange, 200, """
                            {"cep":"20040-020","logradouro":"Rua Demo","bairro":"Centro","localidade":"Rio de Janeiro","uf":"RJ"}
                            """);
                }
            } else if (path.contains("30130010")) {
                cepTimeoutCalls.incrementAndGet();
                try {
                    Thread.sleep(800);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                respond(exchange, 200, "{\"cep\":\"30130-010\"}");
            } else if (path.contains("40010000")) {
                respondHtml(exchange, 200, "<html><body>Maintenance</body></html>");
            } else if (path.contains("50010000")) {
                cepRateLimitCalls.incrementAndGet();
                respond(exchange, 429, "{\"error\":\"too many requests\"}");
            } else if (path.contains("60010000")) {
                cepBadRequestCalls.incrementAndGet();
                respond(exchange, 400, "{\"error\":\"bad request\"}");
            } else if (path.contains("70010000")) {
                respond(exchange, 200, "{}");
            } else {
                respond(exchange, 404, "{}");
            }
        });

        // Frankfurter FX stub
        stubServer.createContext("/latest", exchange -> {
            fxCalls.incrementAndGet();
            String query = exchange.getRequestURI().getQuery();
            if (query != null && query.contains("from=USD") && query.contains("to=BRL")) {
                respond(exchange, 200, """
                        {"amount":1.0,"base":"USD","date":"2026-12-01","rates":{"BRL":5.50}}
                        """);
            } else {
                respond(exchange, 404, "{\"message\":\"not found\"}");
            }
        });

        stubServer.start();
    }

    @AfterAll
    static void stopStubServer() {
        if (stubServer != null) {
            stubServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void overrideIntegrationProperties(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + stubServer.getAddress().getPort();
        registry.add("integrations.cep.base-url", () -> baseUrl);
        registry.add("integrations.fx.base-url", () -> baseUrl);
        registry.add("integrations.http.connect-timeout-ms", () -> 500);
        registry.add("integrations.http.read-timeout-ms", () -> 250);
        registry.add("integrations.retry.max-attempts", () -> 3);
        registry.add("integrations.retry.backoff-ms", () -> 20);
    }

    @BeforeEach
    void setUp() {
        RestAssured.baseURI = "http://localhost";
        RestAssured.port = port;
        cepOkCalls.set(0);
        cepRetryCalls.set(0);
        cepTimeoutCalls.set(0);
        cepRateLimitCalls.set(0);
        cepBadRequestCalls.set(0);
        fxCalls.set(0);
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
    }

    @Test
    void shouldLookupCepAndServeSecondRequestFromCache() {
        given()
                .when()
                .get("/api/v1/cep/01001-000")
                .then()
                .statusCode(200)
                .body("city", equalTo("Sao Paulo"))
                .body("state", equalTo("SP"));

        // Second call with different formatting (no hyphen) hits same normalized cache key
        given()
                .when()
                .get("/api/v1/cep/01001000")
                .then()
                .statusCode(200)
                .body("city", equalTo("Sao Paulo"));

        assertThat(cepOkCalls.get()).isEqualTo(1);
    }

    @Test
    void shouldRetryTransientFailuresAndSucceedOnThirdAttempt() {
        given()
                .when()
                .get("/api/v1/cep/20040020")
                .then()
                .statusCode(200)
                .body("city", equalTo("Rio de Janeiro"));

        assertThat(cepRetryCalls.get()).isEqualTo(3);
    }

    @Test
    void shouldReturn504WhenUpstreamExceedsReadTimeoutAfterRetries() {
        given()
                .when()
                .get("/api/v1/cep/30130010")
                .then()
                .statusCode(504)
                .body("title", equalTo("Upstream Timeout"));

        assertThat(cepTimeoutCalls.get()).isEqualTo(3);
    }

    @Test
    void shouldReturn404WhenCepDoesNotExistAnd400WhenFormatIsInvalid() {
        given()
                .when()
                .get("/api/v1/cep/99999999")
                .then()
                .statusCode(404)
                .body("title", equalTo("Resource Not Found"));

        given()
                .when()
                .get("/api/v1/cep/abc")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));
    }

    @Test
    void shouldFetchAndCacheFxRateAcrossRateAndConvertEndpoints() {
        given()
                .queryParam("from", "usd")
                .queryParam("to", "brl")
                .when()
                .get("/api/v1/fx/rate")
                .then()
                .statusCode(200)
                .body("from", equalTo("USD"))
                .body("to", equalTo("BRL"))
                .body("rate", equalTo(5.50f));

        given()
                .queryParam("from", "USD")
                .queryParam("to", "BRL")
                .queryParam("amount", "100.00")
                .when()
                .get("/api/v1/fx/convert")
                .then()
                .statusCode(200)
                .body("convertedAmount", equalTo(550.00f));

        assertThat(fxCalls.get()).isEqualTo(1);
    }

    @Test
    void shouldReturn502WhenUpstreamReturnsMalformedHtmlOn200() {
        given()
                .when()
                .get("/api/v1/cep/40010000")
                .then()
                .statusCode(502)
                .body("title", equalTo("Upstream Service Error"));
    }

    @Test
    void shouldRetry429AndReturn502WhileNotRetrying400() {
        given()
                .when()
                .get("/api/v1/cep/50010000")
                .then()
                .statusCode(502)
                .body("title", equalTo("Upstream Service Error"));
        assertThat(cepRateLimitCalls.get()).isEqualTo(3);

        given()
                .when()
                .get("/api/v1/cep/60010000")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));
        assertThat(cepBadRequestCalls.get()).isEqualTo(1);
    }

    @Test
    void shouldRejectJunkCharactersInCepAndHugeConversionAmountAndUnknownCurrency() {
        given()
                .when()
                .get("/api/v1/cep/abc01001000xyz")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));

        given()
                .queryParam("from", "USD")
                .queryParam("to", "BRL")
                .queryParam("amount", "1e1000000")
                .when()
                .get("/api/v1/fx/convert")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));

        given()
                .queryParam("from", "ZZZ")
                .queryParam("to", "ZZZ")
                .when()
                .get("/api/v1/fx/rate")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));

        given()
                .queryParam("from", "USD")
                .queryParam("to", "EUR")
                .when()
                .get("/api/v1/fx/rate")
                .then()
                .statusCode(404)
                .body("title", equalTo("Resource Not Found"));
    }

    @Test
    void shouldCoalesceConcurrentTimeoutFailuresWithoutSerializingOrBlockingOtherKeys() throws Exception {
        int threads = 8;
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        long startNanos = System.nanoTime();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    gate.await();
                    return given()
                            .when()
                            .get("/api/v1/cep/30130010")
                            .then()
                            .extract()
                            .statusCode();
                }));
            }
            gate.countDown();

            for (Future<Integer> future : futures) {
                assertThat(future.get()).isEqualTo(504);
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        assertThat(cepTimeoutCalls.get()).isEqualTo(3);
        assertThat(elapsedMs).isLessThan(4000L);
    }

    @Test
    void shouldRejectEmptyViaCepPayloadSubCentAmountAndFormat404And405AsProblemDetail() {
        given()
                .when()
                .get("/api/v1/cep/70010000")
                .then()
                .statusCode(502)
                .body("title", equalTo("Upstream Service Error"));

        given()
                .queryParam("from", "USD")
                .queryParam("to", "BRL")
                .queryParam("amount", "0.004")
                .when()
                .get("/api/v1/fx/convert")
                .then()
                .statusCode(400)
                .body("title", equalTo("Invalid Input"));

        given()
                .when()
                .get("/api/v1/unknown-endpoint")
                .then()
                .statusCode(404)
                .body("status", equalTo(404))
                .body("title", equalTo("Not Found"));

        given()
                .when()
                .post("/api/v1/cep/01001000")
                .then()
                .statusCode(405)
                .body("status", equalTo(405))
                .body("title", equalTo("Method Not Allowed"));
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void respondHtml(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/html");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
