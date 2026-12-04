package scrapers;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

public class BaseTest {
    private static final String FIXTURE_JOB_TITLE = "QA Baseline MIFOTRA Listing";
    private static final Map<Path, byte[]> FILE_BACKUPS = new LinkedHashMap<>();
    private static final Path[] SCRAPER_OUTPUTS = {
            Paths.get("src/test/resources/jobs.json"),
            Paths.get("public/data/jobs.json"),
            Paths.get("public/data/users.json"),
            Paths.get("public/data/notifications.json")
    };
    protected static Playwright playwright;
    protected static Browser browser;
    protected BrowserContext context;
    protected Page page;

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeEach
    void createContext() throws IOException {
        FILE_BACKUPS.clear();
        for (Path path : SCRAPER_OUTPUTS) {
            if (Files.exists(path)) FILE_BACKUPS.put(path, Files.readAllBytes(path));
        }
        context = browser.newContext();
        page = context.newPage();
        page.route("https://recruitment.mifotra.gov.rw/**", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(200)
                        .setContentType("text/html; charset=utf-8")
                        .setBody("""
                                <!doctype html>
                                <html><body>
                                  <section aria-labelledby="advertisement-title-qa">
                                    <h3>QA Baseline MIFOTRA Listing</h3>
                                    <p class="MuiTypography-body2">Posted: Dec 3, 2026</p>
                                    <p class="MuiTypography-body2">Deadline: Dec 31, 2026</p>
                                  </section>
                                </body></html>
                                """)));
    }

    @AfterEach
    void closeContext() throws IOException {
        try {
            if (this instanceof JobScraper) {
                String database = Files.readString(SCRAPER_OUTPUTS[0]);
                String publicJobs = Files.readString(SCRAPER_OUTPUTS[1]);
                Assertions.assertTrue(database.contains(FIXTURE_JOB_TITLE),
                        "The MIFOTRA scraper should save the newly found job to src/test/resources/jobs.json.");
                Assertions.assertTrue(publicJobs.contains(FIXTURE_JOB_TITLE),
                        "The MIFOTRA scraper should mirror the newly found job to public/data/jobs.json.");
            }
        } finally {
            if (context != null) context.close();
            for (Path path : SCRAPER_OUTPUTS) {
                if (FILE_BACKUPS.containsKey(path)) {
                    Files.createDirectories(path.getParent());
                    Files.write(path, FILE_BACKUPS.get(path));
                } else {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }
}