package nyu.cs6103.courtwatch.notification;

/** Sends one plain-text email. Implementations: SMTP, or the server log when no mail server is set up. */
public interface Mailer {

    /** True when messages really leave the server (SMTP), false when they are only logged. */
    boolean delivers();

    /**
     * @throws nyu.cs6103.courtwatch.web.RetryLaterException when the mail server cannot take the message now
     */
    void send(String to, String subject, String text);
}
