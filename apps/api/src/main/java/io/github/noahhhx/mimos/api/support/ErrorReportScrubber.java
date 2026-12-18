package io.github.noahhhx.mimos.api.support;

import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps requests and people out of error reports (ADR-0043). The stack trace
 * and message say what broke; the request's URL, a shared recipe's token and
 * the access lines leading up to it would say more than the operator needs.
 * The access line of a failed request is dropped too: the exception it names
 * is already reported by {@code ApiExceptionHandler}.
 */
@Component
final class ErrorReportScrubber implements SentryOptions.BeforeSendCallback {

    @Override
    public @Nullable SentryEvent execute(SentryEvent event, Hint hint) {
        if (RequestLoggingFilter.class.getName().equals(event.getLogger())) {
            return null;
        }
        event.setRequest(null);
        event.setUser(null);
        event.setTransaction(null);
        event.setBreadcrumbs(null);
        return event;
    }
}
