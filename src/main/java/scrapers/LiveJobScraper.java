package scrapers;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import models.JobEntry;
import models.User;
import utils.DataHandler;
import utils.EmailNotifier;
import utils.MatchingEngine;
import utils.SmsNotifier;
import utils.WhatsAppNotifier;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class LiveJobScraper {
    private static final String PORTAL_URL = "https://recruitment.mifotra.gov.rw";
    private static final String JOB_CARD_SELECTOR = "section[aria-labelledby^='advertisement-title-']";

    public static void main(String[] args) {
        DataHandler.initializeNotificationsFile();

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(
                     new BrowserType.LaunchOptions()
                             .setHeadless(false)
                             .setTimeout(60000))) {
            scrape(browser);
        } catch (Exception e) {
            System.err.println("Live scraping failed: " + e.getMessage());
            throw e instanceof RuntimeException
                    ? (RuntimeException) e
                    : new RuntimeException(e);
        }
    }

    private static void scrape(Browser browser) {
        Page page = browser.newPage();
        page.navigate(PORTAL_URL,
                new Page.NavigateOptions().setTimeout(60000).setWaitUntil(
                        com.microsoft.playwright.options.WaitUntilState.NETWORKIDLE));
        page.waitForSelector(JOB_CARD_SELECTOR,
                new Page.WaitForSelectorOptions().setTimeout(60000));

        Locator cards = page.locator(JOB_CARD_SELECTOR);
        int totalFound = cards.count();
        Map<String, JobEntry> database = DataHandler.loadJobDatabase();
        Set<String> currentTitles = new HashSet<>();
        List<JobEntry> newlyDiscovered = new ArrayList<>();

        for (int i = 0; i < totalFound; i++) {
            Locator card = cards.nth(i);
            String title = card.locator("h3").innerText().trim();
            currentTitles.add(title);

            if (database.containsKey(title)) continue;

            JobEntry job = new JobEntry(title, "LIVE", "", "");
            job.id = "mifotra-" + UUID.randomUUID().toString().substring(0, 8);
            job.organization = "MIFOTRA / Public Service Rwanda";
            job.category = "JOB";
            job.opportunityType = "JOB";
            job.sourceName = "MIFOTRA e-Recruitment";
            job.applicationUrl = PORTAL_URL;
            job.location = "Rwanda";
            job.eligibilitySummary = "Official Rwandan Public Service vacancy. Apply directly through the MIFOTRA e-recruitment portal.";
            job.createdAt = LocalDateTime.now().toString();

            Locator dateLines = card.locator("p.MuiTypography-body2");
            if (dateLines.count() > 0) job.postedDate = dateLines.nth(0).innerText();
            if (dateLines.count() > 1) job.deadline = dateLines.nth(1).innerText();

            database.put(title, job);
            newlyDiscovered.add(job);
        }

        for (JobEntry job : database.values()) {
            if (!currentTitles.contains(job.title) && "LIVE".equals(job.status)) {
                job.status = "EXPIRED";
                job.expiredAt = LocalDateTime.now().toString();
            }
        }

        NotificationTotals notificationTotals = dispatchDigests(newlyDiscovered);
        DataHandler.runCleanup(database);
        DataHandler.saveJobDatabase(database);

        System.out.println("Jobs found on live portal: " + totalFound);
        System.out.println("New jobs added: " + newlyDiscovered.size());
        System.out.println("Active opted-in subscribers checked: " + notificationTotals.activeSubscribers
                + "; users with 60%+ matches: " + notificationTotals.matchedUsers
                + "; matching user-job pairs: " + notificationTotals.matchedPairs
                + "; channel digests recorded: " + notificationTotals.digestsRecorded
                + "; opportunities included in digests: " + notificationTotals.includedOpportunities);
        System.out.println("Live jobs JSON: " + DataHandler.getNotificationsPath()
                .getParent().resolve("jobs.json"));
        System.out.println("Scraping and alert processing completed. Closing the browser.");
    }

    private static NotificationTotals dispatchDigests(List<JobEntry> newlyDiscovered) {
        NotificationTotals totals = new NotificationTotals();
        if (newlyDiscovered.isEmpty()) return totals;

        WhatsAppNotifier.beginScraperRun();
        SmsNotifier.beginScraperRun();
        EmailNotifier.beginScraperRun();
        List<User> subscribers = DataHandler.loadSubscribers();
        totals.activeSubscribers = (int) subscribers.stream()
                .filter(Objects::nonNull).filter(user -> user.active).count();
        Map<User, List<WhatsAppNotifier.OpportunityMatch>> matchesByUser = new IdentityHashMap<>();

        for (User user : subscribers) {
            if (user == null || !user.active || !user.optInCategoryAlerts) continue;
            for (JobEntry job : newlyDiscovered) {
                MatchingEngine.MatchResult match = MatchingEngine.calculateMatch(user, job);
                if (match.score >= 60.0) {
                    totals.matchedPairs++;
                    matchesByUser.computeIfAbsent(user, ignored -> new ArrayList<>())
                            .add(new WhatsAppNotifier.OpportunityMatch(job, match));
                }
            }
        }

        totals.matchedUsers = matchesByUser.size();
        WhatsAppNotifier whatsappNotifier = new WhatsAppNotifier();
        SmsNotifier smsNotifier = new SmsNotifier();
        EmailNotifier emailNotifier = new EmailNotifier();
        for (Map.Entry<User, List<WhatsAppNotifier.OpportunityMatch>> entry : matchesByUser.entrySet()) {
            User user = entry.getKey();
            List<WhatsAppNotifier.OpportunityMatch> matches = entry.getValue();
            if (user.notifyWhatsApp) {
                recordDigest(whatsappNotifier.notifyUserWithDigest(user, matches), totals);
            }
            if (user.notifySms) {
                recordDigest(smsNotifier.notifyUserWithDigest(user, matches), totals);
            }
            if (user.notifyEmail) {
                recordDigest(emailNotifier.notifyUserWithDigest(user, matches), totals);
            }
        }
        return totals;
    }

    private static void recordDigest(int includedOpportunities, NotificationTotals totals) {
        if (includedOpportunities <= 0) return;
        totals.digestsRecorded++;
        totals.includedOpportunities += includedOpportunities;
    }

    private static final class NotificationTotals {
        private int activeSubscribers;
        private int matchedUsers;
        private int matchedPairs;
        private int digestsRecorded;
        private int includedOpportunities;
    }
}
