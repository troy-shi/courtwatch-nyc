package nyu.cs6103.courtwatch.verification;

/** Delivers the code that confirms a new email address. Implementations: real SMTP, or the server log in the demo profile. */
public interface VerificationMailer {

    enum Delivery {
        EMAIL, SERVER_LOG
    }

    Delivery delivery(String email);

    /**
     * @throws nyu.cs6103.courtwatch.web.ApiException when the code cannot be delivered
     */
    void send(String email, String code, int validMinutes);
}
