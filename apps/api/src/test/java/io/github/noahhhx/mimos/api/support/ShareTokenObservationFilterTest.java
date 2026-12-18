package io.github.noahhhx.mimos.api.support;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import org.junit.jupiter.api.Test;

class ShareTokenObservationFilterTest {

    private final ShareTokenObservationFilter filter = new ShareTokenObservationFilter();

    @Test
    void aTokenIsRedactedFromTheNameAndEveryKeyValue() {
        Observation.Context context = new Observation.Context();
        context.setContextualName("http get /api/v1/public/shared-recipes/s3cr3t");
        context.addHighCardinalityKeyValue(KeyValue.of("http.url", "/api/v1/public/shared-recipes/s3cr3t?x=1"));
        context.addLowCardinalityKeyValue(KeyValue.of("uri", "/api/v1/shared-recipes/s3cr3t/import"));
        context.addLowCardinalityKeyValue(KeyValue.of("method", "GET"));

        filter.map(context);

        assertThat(context.getContextualName()).isEqualTo("http get /api/v1/public/shared-recipes/{token}");
        assertThat(context.getHighCardinalityKeyValues())
                .containsExactly(KeyValue.of("http.url", "/api/v1/public/shared-recipes/{token}?x=1"));
        assertThat(context.getLowCardinalityKeyValues())
                .containsExactlyInAnyOrder(
                        KeyValue.of("uri", "/api/v1/shared-recipes/{token}/import"), KeyValue.of("method", "GET"));
    }

    @Test
    void anObservationWithoutATokenIsLeftAlone() {
        Observation.Context context = new Observation.Context();
        context.setContextualName("http get /api/v1/recipes");
        context.addHighCardinalityKeyValue(KeyValue.of("http.url", "/api/v1/recipes"));

        filter.map(context);

        assertThat(context.getContextualName()).isEqualTo("http get /api/v1/recipes");
        assertThat(context.getHighCardinalityKeyValues()).containsExactly(KeyValue.of("http.url", "/api/v1/recipes"));
    }
}
