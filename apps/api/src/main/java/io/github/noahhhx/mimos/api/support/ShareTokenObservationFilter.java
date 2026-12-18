package io.github.noahhhx.mimos.api.support;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import org.springframework.stereotype.Component;

/**
 * Keeps a share link's token out of traces (ADR-0043). The server span's URL
 * and the span's name would otherwise carry the credential of the link to
 * whatever collects the traces, which the access log already hides.
 */
@Component
final class ShareTokenObservationFilter implements ObservationFilter {

    @Override
    public Observation.Context map(Observation.Context context) {
        String name = context.getContextualName();
        if (name != null) {
            context.setContextualName(RequestLoggingFilter.redactShareToken(name));
        }
        for (KeyValue keyValue : context.getHighCardinalityKeyValues().stream().toList()) {
            String redacted = RequestLoggingFilter.redactShareToken(keyValue.getValue());
            if (!redacted.equals(keyValue.getValue())) {
                context.addHighCardinalityKeyValue(KeyValue.of(keyValue.getKey(), redacted));
            }
        }
        for (KeyValue keyValue : context.getLowCardinalityKeyValues().stream().toList()) {
            String redacted = RequestLoggingFilter.redactShareToken(keyValue.getValue());
            if (!redacted.equals(keyValue.getValue())) {
                context.addLowCardinalityKeyValue(KeyValue.of(keyValue.getKey(), redacted));
            }
        }
        return context;
    }
}
