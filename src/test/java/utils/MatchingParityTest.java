package utils;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import models.JobEntry;
import models.User;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MatchingParityTest {
    private static final Gson GSON = new Gson();

    @Test
    void sharedCasesMatchExpectedJavaScriptScores() {
        Type type = new TypeToken<List<MatchingCase>>() { }.getType();
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/matching-cases.json"), StandardCharsets.UTF_8)) {
            List<MatchingCase> cases = GSON.fromJson(reader, type);
            for (MatchingCase testCase : cases) {
                double actual = MatchingEngine.calculateMatch(testCase.user, testCase.job).score;
                assertEquals(testCase.expectedScore, actual, 0.001, testCase.name);
            }
        } catch (Exception e) {
            throw new AssertionError("Could not run shared matching test cases.", e);
        }
    }

    private static final class MatchingCase {
        private String name;
        private User user;
        private JobEntry job;
        private double expectedScore;
    }
}
