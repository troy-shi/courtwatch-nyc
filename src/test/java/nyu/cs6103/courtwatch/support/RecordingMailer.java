package nyu.cs6103.courtwatch.support;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Primary;

import nyu.cs6103.courtwatch.verification.VerificationMailer;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/** Test mailer: remembers the last code per address instead of sending email. */
@Primary
public class RecordingMailer implements VerificationMailer {

    private final Map<String, String> lastCode = new ConcurrentHashMap<>();
    private final AtomicInteger sends = new AtomicInteger();
    private final AtomicBoolean failNext = new AtomicBoolean();

    @Override
    public Delivery delivery() {
        return Delivery.EMAIL;
    }

    @Override
    public void send(String email, String code, int validMinutes) {
        if (failNext.getAndSet(false)) {
            throw new RetryLaterException("We could not send the email right now. Try again in a minute.", 60);
        }
        sends.incrementAndGet();
        lastCode.put(email, code);
    }

    public String codeFor(String email) {
        return lastCode.get(email.toLowerCase());
    }

    public int sendCount() {
        return sends.get();
    }

    public void failNextSend() {
        failNext.set(true);
    }

    public void reset() {
        lastCode.clear();
        sends.set(0);
        failNext.set(false);
    }
}
