package nyu.cs6103.courtwatch.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.context.annotation.Primary;

import nyu.cs6103.courtwatch.schedule.AddressLookup;
import tools.jackson.databind.json.JsonMapper;

/** Test address lookup: answers from saved map-service replies instead of the network. */
@Primary
public class SavedAddressAnswers extends AddressLookup {

    private final Map<String, String> answers = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private volatile boolean down;

    public SavedAddressAnswers(JsonMapper json) {
        super(json);
    }

    /** The reply the map service gives for this one-line address. */
    public void answer(String query, String reply) {
        answers.put(query, reply);
    }

    /** Every later lookup fails as if the map service did not answer. */
    public void down(boolean value) {
        down = value;
    }

    public List<String> asked() {
        return asked;
    }

    @Override
    protected String fetch(String query) {
        asked.add(query);
        if (down) {
            throw unavailable();
        }
        return answers.getOrDefault(query, "[]");
    }
}
