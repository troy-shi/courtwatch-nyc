package nyu.cs6103.courtwatch.verification;

/** Delivers a registration code. Implementations: real SMTP, or the server log in the demo profile. */
public interface VerificationMailer {

    enum Delivery {
        EMAIL, SERVER_LOG
    }

    Delivery delivery();

    /**
     * @throws nyu.cs6103.courtwatch.web.ApiException when the code cannot be delivered
     */
    void send(String email, String code, int validMinutes);
}
