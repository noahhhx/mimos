package io.github.noahhhx.mimos.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.ObjectMapper;

class ToolDispatcherTest {

    @Test
    void aCallThatGetsNoAnswerIsCountedAsAnError() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        // Nothing listens on port 1: the call fails as a read timeout or an exhausted pool would.
        ToolDispatcher dispatcher = new ToolDispatcher(
                new ObjectMapper(),
                new MockEnvironment().withProperty("local.server.port", "1"),
                meters,
                ObservationRegistry.NOOP);
        ToolOperation tool = new ToolOperation(
                "listLibraryRecipes",
                "",
                HttpMethod.GET,
                "/api/v1/recipes/library",
                List.of(),
                List.of(),
                false,
                new ObjectMapper().createObjectNode(),
                true,
                false,
                true);

        assertThatThrownBy(() -> dispatcher.call(tool, new ToolDispatcher.Caller("token", null), null))
                .isInstanceOf(RestClientException.class);

        assertThat(meters.counter("mimos.mcp.tool.calls", "tool", "listLibraryRecipes", "outcome", "error")
                        .count())
                .isEqualTo(1);
    }
}
