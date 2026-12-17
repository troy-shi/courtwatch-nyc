package nyu.cs6103.courtwatch.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Primary;

import nyu.cs6103.courtwatch.notification.Mailer;
import nyu.cs6103.courtwatch.verification.VerificationMailer;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/** Test mailer: remembers codes and messages instead of sending email. */
@Primary
public class RecordingMailer implements VerificationMailer, Mailer {

    public record Message(String to, String subject, String text) {
    }

    private final List<Message> messages = new CopyOnWriteArrayList<>();

    private final Map<String, String> lastCode = new ConcurrentHashMap<>();
    private final AtomicInteger sends = new AtomicInteger();
    private final AtomicBoolean failNext = new AtomicBoolean();
    private final Map<String, Boolean> failOnceFor = new ConcurrentHashMap<>();

    @Override
    public Delivery delivery(String email) {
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

    @Override
    public boolean delivers(String to) {
        return true;
    }

    @Override
    public void send(String to, String subject, String text) {
        if (failOnceFor.remove(to) != null) {
            throw new IllegalStateException("simulated mail failure for " + to);
        }
        messages.add(new Message(to, subject, text));
    }

    /** The next notification to this address fails once, like a temporary SMTP error. */
    public void failOnceFor(String to) {
        failOnceFor.put(to, true);
    }

    public List<Message> messages() {
        return List.copyOf(messages);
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
        messages.clear();
        sends.set(0);
        failNext.set(false);
        failOnceFor.clear();
    }
}
