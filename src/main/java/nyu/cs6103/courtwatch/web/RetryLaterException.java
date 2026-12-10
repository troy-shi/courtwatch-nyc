package nyu.cs6103.courtwatch.web;

import org.springframework.http.HttpStatus;

/**
 * Backpressure signal: the evidence queue is full, so the client should retry instead of
 * the server buffering unlimited uploads.
 */
public class RetryLaterException extends ApiException {

    private final int retryAfterSeconds;

    public RetryLaterException(String message, int retryAfterSeconds) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "RETRY_LATER", message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public int retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
