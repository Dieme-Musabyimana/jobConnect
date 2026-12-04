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

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void providerCanEditOwnPostAndProfileAndAlertsAreSeparate() {
        try (BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.addInitScript("""
                    localStorage.setItem('opportunityHub_currentUser', JSON.stringify({
                      id: 'company-1', name: 'Test Company', email: 'company@example.com',
                      role: 'HIRING_COMPANY', accountType: 'HIRING_COMPANY',
                      organizationName: 'Test Company', minimumMatchThreshold: 0,
                      skills: [], preferredCategories: [], notifyEmail: true
                    }));
                    localStorage.setItem('opportunityHub_communityJobs', JSON.stringify([{
                      id: 'community-existing', title: 'QA role', organization: 'Test Company',
                      createdByUserId: 'company-1', category: 'JOB', opportunityType: 'JOB',
                      domainCategory: 'IT', requiredSkills: ['Java'], location: 'Kigali',
                      applicationUrl: 'https://example.com/apply', minimumMatchThreshold: 0,
                      status: 'LIVE'
                    }]));
                    localStorage.setItem('opportunityHub_categories', JSON.stringify([
                      'IT', 'it', 'Data Science', ' Data Science '
                    ]));
                    """);
            page.route("**/data/jobs.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(200).setContentType("application/json").setBody("[]")));
            page.route("**/data/notifications.json", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(200).setContentType("application/json").setBody("[]")));
            page.navigate(APP_URL);

            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Workspace")).click();
            page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName("Review / edit job")).click();
            page.getByLabel("Role title").fill("Updated QA role");
            page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName("Save job changes")).click();
            page.getByRole(AriaRole.HEADING,
                    new Page.GetByRoleOptions().setName("Updated QA role")).waitFor();

            page.getByLabel("Role title").fill("Climate scholarship");
            Locator listingForm = page.locator("form.hub-form").first();
            listingForm.locator("select").nth(0).selectOption("SCHOLARSHIP");
            listingForm.locator("select").nth(1).selectOption("__ADD_NEW__");
            listingForm.getByPlaceholder("Enter a category not listed").fill("Climate Finance");
            page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName("Publish free job post")).click();
            page.locator("nav").getByText("Opportunities").click();
            List<String> categoryOptions = page.locator("[aria-label='Opportunity category filter']")
                    .locator("option").allTextContents();
            List<String> typeOptions = page.locator("[aria-label='Opportunity format filter']")
                    .locator("option").allTextContents();
            assertEquals(1, categoryOptions.stream().filter("Climate Finance"::equals).count());
            assertEquals(1, categoryOptions.stream().filter("Data Science"::equals).count());
            assertEquals(1, typeOptions.stream().filter("SCHOLARSHIP"::equals).count());

            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Profile")).click();
            page.getByRole(AriaRole.HEADING,
                    new Page.GetByRoleOptions().setName("Professional Profile")).waitFor();
            page.getByRole(AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName("Alerts").setExact(true)).click();
            page.getByRole(AriaRole.HEADING,
                    new Page.GetByRoleOptions().setName("Alert Preferences")).waitFor();
        }
    }
}
