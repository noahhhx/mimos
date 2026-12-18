package io.github.noahhhx.mimos.api.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * With {@code SENTRY_DSN} set, an unhandled exception reaches the tracker as
 * an event, stripped of the request that caused it (ADR-0043). The tracker is
 * a local stand-in that keeps what it is sent.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorReportingEndpointTests extends ApiIntegrationTestSupport {

    private static final HttpServer tracker;
    private static final List<String> envelopes = new CopyOnWriteArrayList<>();

    static {
        try {
            tracker = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        tracker.createContext("/", exchange -> {
            InputStream body = exchange.getRequestBody();
            if ("gzip".equals(exchange.getRequestHeaders().getFirst("Content-Encoding"))) {
                body = new GZIPInputStream(body);
            }
            envelopes.add(new String(body.readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        tracker.start();
    }

    @DynamicPropertySource
    static void sentry(DynamicPropertyRegistry registry) {
        registry.add(
                "sentry.dsn",
                () -> "http://public@localhost:" + tracker.getAddress().getPort() + "/1");
    }

    @LocalServerPort
    int port;

    @Test
    void anUnhandledExceptionIsReportedWithoutItsRequest() {
        RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestFactory(new JdkClientHttpRequestFactory())
                .build()
                .get()
                .uri("/api/v1/test/report-me?share=secret-token")
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .exchange((req, res) -> res.getStatusCode().value());

        // One failure is one event: the access line of the request is dropped.
        Awaitility.await()
                .atMost(10, TimeUnit.SECONDS)
                .during(1, TimeUnit.SECONDS)
                .untilAsserted(() -> assertThat(envelopes)
                        .singleElement()
                        .satisfies(envelope -> assertThat(envelope)
                                .contains("tracker test failure")
                                .doesNotContain("secret-token")
                                .doesNotContain("/api/v1/test")));
    }

    @TestConfiguration
    static class FailingConfiguration {
        @Bean
        Failing failing() {
            return new Failing();
        }
    }

    @RestController
    static class Failing {
        @GetMapping("/api/v1/test/report-me")
        String fail() {
            throw new IllegalStateException("tracker test failure");
        }
    }
}
