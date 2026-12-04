package ui;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PrototypeBaselineTest {
    private static final String APP_URL = "http://127.0.0.1:4175";
    private static final List<String> DEMO_LISTINGS = List.of(
            "Public Health Epidemiologist",
            "Clean Cooking Energy Transition Fellow",
            "Youth Tech Apprenticeship in FinTech"
    );
    private static Process vite;
    private static java.nio.file.Path viteLog;
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowserAndApp() throws Exception {
        viteLog = Files.createTempFile("opportunity-hub-vite-", ".log");
        vite = new ProcessBuilder("node", "node_modules/vite/bin/vite.js",
                "--host", "127.0.0.1", "--port", "4175", "--strictPort")
                .directory(Paths.get("").toAbsolutePath().toFile())
                .redirectErrorStream(true)
                .redirectOutput(viteLog.toFile())
                .start();

        Instant deadline = Instant.now().plusSeconds(15);
        boolean ready = false;
        while (Instant.now().isBefore(deadline)) {
            if (!vite.isAlive()) {
                throw new IllegalStateException("Vite stopped before the test server became ready:\n"
                        + Files.readString(viteLog));
            }
            if (Files.readString(viteLog).contains("4175")) {
                ready = true;
                break;
            }
            Thread.sleep(200);
        }
        if (!ready) throw new IllegalStateException("Vite did not become ready:\n" + Files.readString(viteLog));

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void stopBrowserAndApp() throws Exception {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
        if (vite != null && vite.isAlive()) {
            vite.destroy();
            if (!vite.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) vite.destroyForcibly();
        }
        if (viteLog != null) Files.deleteIfExists(viteLog);
    }

    @Test
    void adminDemoScrapeAddsThreeFixedListings() {
        try (BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.route("**/data/jobs.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(200).setContentType("application/json").setBody("[]")));
            page.route("**/data/notifications.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(200).setContentType("application/json").setBody("[]")));
            page.navigate(APP_URL);

            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign In")).click();
            page.getByPlaceholder("e.g. candidate@example.com or admin").fill("superadmin");
            page.locator("form button[type='submit']").click();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Admin & Health")).click();
            page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName("Run Simulated Scraper & Log Matching Alerts")).click();

            page.locator("nav").getByText("Opportunities").click();
            for (String title : DEMO_LISTINGS) {
                page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(title)).waitFor();
            }
            assertTrue(page.getByText("Public Health Epidemiologist", new Page.GetByTextOptions().setExact(true)).isVisible());
        }
    }

    @Test
    void loadErrorShowsAllFourFallbackListings() {
        try (BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.route("**/data/jobs.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(500).setContentType("application/json").setBody("{}")));
            page.route("**/data/notifications.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(200).setContentType("application/json").setBody("[]")));
            page.navigate(APP_URL);

            for (String title : List.of(
                    "Junior Full-Stack Software Developer",
                    "Forest Extension Officer",
                    "Solar Energy Systems Installation Apprenticeship",
                    "Senior Accountant & Financial Auditor")) {
                page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(title)).waitFor();
            }
        }
    }
}
