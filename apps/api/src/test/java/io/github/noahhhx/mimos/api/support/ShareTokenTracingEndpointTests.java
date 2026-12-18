package io.github.noahhhx.mimos.api.support;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.web.client.RestClient;

/**
 * A share link's token is its whole credential, so the server span of a
 * request that carries one names the token to no trace backend (ADR-0043).
 * The handler sees the observation as the tracing handler does: after the
 * filters have run.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ShareTokenTracingEndpointTests extends ApiIntegrationTestSupport {

    private static final String TOKEN = "s3cr3t-share-token";
    private static final List<String> seen = new CopyOnWriteArrayList<>();

    @LocalServerPort
    int port;

    @Test
    void theServerSpanOfASharedRecipeRequestHasNoToken() {
        RestClient.create("http://localhost:" + port)
                .get()
                .uri("/api/v1/public/shared-recipes/" + TOKEN)
                .exchange((req, res) -> res.getStatusCode().value());

        assertThat(seen).as("the request was observed").isNotEmpty().anyMatch(text -> text.contains("{token}"));
        assertThat(seen).noneMatch(text -> text.contains(TOKEN));
    }

    @TestConfiguration
    static class Recorder {
        @Bean
        ObservationHandler<Observation.Context> recordServerObservations() {
            return new ObservationHandler<>() {
                @Override
                public boolean supportsContext(Observation.Context context) {
                    return context instanceof ServerRequestObservationContext;
                }

                @Override
                public void onStop(Observation.Context context) {
                    seen.add(context.getContextualName());
                    context.getLowCardinalityKeyValues().stream()
                            .map(KeyValue::getValue)
                            .forEach(seen::add);
                    context.getHighCardinalityKeyValues().stream()
                            .map(KeyValue::getValue)
                            .forEach(seen::add);
                }
            };
        }
    }
}
