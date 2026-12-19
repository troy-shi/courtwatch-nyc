package nyu.cs6103.courtwatch.schedule;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.web.ApiException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Finds where a US mailing address is, with OpenStreetMap's free address search (Nominatim). Only a match down to the
 * house number, in the same ZIP code, counts: a street, a borough, or a ZIP code alone is too vague to put a court on.
 * The search is plain lookup, like a dictionary: the same address gives the same answer.
 */
@Component
public class AddressLookup {

    /** An address as typed on a checkout form; the apartment or suite is kept but not searched. */
    public record UsAddress(String street, String unit, String city, String state, String zip) {

        /** "370 Jay St, Brooklyn, NY 11201": what is searched. */
        public String searchLine() {
            return clean(street) + ", " + clean(city) + ", " + state + " " + zip;
        }

        /** The address saved with the court, with the apartment or suite when there is one. */
        public String fullLine() {
            String unitPart = unit == null || unit.isBlank() ? "" : ", " + clean(unit);
            return clean(street) + unitPart + ", " + clean(city) + ", " + state + " " + zip;
        }

        private static String clean(String text) {
            return text.trim().replaceAll("\\s+", " ");
        }
    }

    public record Place(double latitude, double longitude, String foundAddress) {
    }

    private static final String SEARCH = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1"
            + "&limit=1&countrycodes=us&q=";
    /** OpenStreetMap asks every caller to name itself; this names the site, never a person. */
    private static final String USER_AGENT = "CourtWatchNYC/1.0 (course project)";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json;

    public AddressLookup(JsonMapper json) {
        this.json = json;
    }

    public Place find(UsAddress address) {
        JsonNode match = json.readTree(fetch(address.searchLine())).path(0);
        JsonNode parts = match.path("address");
        boolean exact = !parts.path("house_number").asString("").isBlank() && !parts.path("road").asString("").isBlank()
                && parts.path("postcode").asString("").startsWith(address.zip());
        if (!exact) {
            throw ApiException.badRequest("We couldn't find this exact address. Check the house number, street, "
                    + "and ZIP code, as you would for a delivery.");
        }
        return new Place(Double.parseDouble(match.path("lat").asString()), Double.parseDouble(match.path("lon").asString()),
                match.path("display_name").asString());
    }

    /** One search request; its reply is JSON, an empty list when nothing matches. */
    protected String fetch(String query) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(SEARCH + URLEncoder.encode(query, StandardCharsets.UTF_8)))
                .timeout(Duration.ofSeconds(8)).header("User-Agent", USER_AGENT).header("Accept-Language", "en").build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw unavailable();
            }
            return response.body();
        } catch (IOException exception) {
            throw unavailable();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    protected static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ADDRESS_LOOKUP_UNAVAILABLE",
                "The map service did not answer. Try again in a minute.");
    }
}
