package nyu.cs6103.courtwatch.notification;

/** Sends one plain-text email. Implementations: SMTP, or the server log when no mail server is set up. */
public interface Mailer {

    /** True when a message to this address really leaves the server (SMTP), false when it is only logged. */
    boolean delivers(String to);

    /**
     * @throws nyu.cs6103.courtwatch.web.RetryLaterException when the mail server cannot take the message now
     */
    void send(String to, String subject, String text);
}
