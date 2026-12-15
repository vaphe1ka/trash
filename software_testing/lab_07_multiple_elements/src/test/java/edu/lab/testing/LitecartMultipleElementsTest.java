package edu.lab.testing;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.bidi.module.Network;
import org.openqa.selenium.bidi.network.AddInterceptParameters;
import org.openqa.selenium.bidi.network.InterceptPhase;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LitecartMultipleElementsTest {
    private static final String ADMIN = System.getProperty(
            "adminUrl", "http://localhost:8080/litecart/admin/").replaceAll("/+$", "") + "/";
    private static final String USERS = ADMIN + "index.php?app=users&doc=users";
    private static final String TRANSLATIONS = ADMIN + "index.php?app=translations&doc=search";
    private static final String COUNTRIES = ADMIN + "index.php?app=countries&doc=countries";
    private static final String PAGES = ADMIN + "index.php?app=pages&doc=pages";

    private static final By LOGIN_FORM = By.cssSelector("#box-login form[name='login_form']");
    private static final By LOGOUT = By.cssSelector("#sidebar a[href*='logout.php']");
    private static final By NEXT = By.cssSelector("head link[rel='next']");
    private static final By ROWS = By.cssSelector("tr.row");
    private static final By ROW_CHECKBOXES = By.cssSelector("tr.row input[type='checkbox']");
    private static final By MASTER = By.cssSelector(".checkbox-toggle, tr.header input[type='checkbox']");
    private static final By USER_TABLE = By.cssSelector("form[name='users_form'] table.dataTable");
    private static final By TRANSLATION_TABLE = By.cssSelector("form[name='translation_form'] table.dataTable");
    private static final By COUNTRY_TABLE = By.cssSelector("form[name='countries_form'] table.dataTable");
    private static final By PAGE_TABLE = By.cssSelector("form[name='pages_form'] table.dataTable");
    private static final By ZONE_TABLE = By.id("table-zones");
    private static final By ZONE_ROWS = By.xpath("//table[@id='table-zones']//tr[.//input[starts-with(@name,'zones[') and substring(@name,string-length(@name)-5)='[code]']]");
    private static final By META_FIELDS = By.cssSelector("form[name='pages_form'] input[name^='head_title['], form[name='pages_form'] input[name^='meta_description[']");

    // Complete list of Sweden's 21 counties, with Statistics Sweden's numerical codes.
    // https://www.scb.se/hitta-statistik/regional-statistik-och-kartor/regionala-indelningar/lan-och-kommuner/lan-och-kommuner-i-kodnummerordning/
    private static final Map<String, String> SWEDISH_COUNTIES = Map.ofEntries(
            Map.entry("01", "Stockholms län"), Map.entry("03", "Uppsala län"),
            Map.entry("04", "Södermanlands län"), Map.entry("05", "Östergötlands län"),
            Map.entry("06", "Jönköpings län"), Map.entry("07", "Kronobergs län"),
            Map.entry("08", "Kalmar län"), Map.entry("09", "Gotlands län"),
            Map.entry("10", "Blekinge län"), Map.entry("12", "Skåne län"),
            Map.entry("13", "Hallands län"), Map.entry("14", "Västra Götalands län"),
            Map.entry("17", "Värmlands län"), Map.entry("18", "Örebro län"),
            Map.entry("19", "Västmanlands län"), Map.entry("20", "Dalarnas län"),
            Map.entry("21", "Gävleborgs län"), Map.entry("22", "Västernorrlands län"),
            Map.entry("23", "Jämtlands län"), Map.entry("24", "Västerbottens län"),
            Map.entry("25", "Norrbottens län"));

    private FirefoxDriver driver;
    private WebDriverWait wait;
    private Network network;

    @BeforeEach
    void startBrowserAndLogin() {
        URI base = URI.create(ADMIN);
        assertTrue("http".equals(base.getScheme()) || "https".equals(base.getScheme()));
        assertTrue("localhost".equalsIgnoreCase(base.getHost()) || "127.0.0.1".equals(base.getHost()),
                "Use only a local training installation");
        assertNull(base.getUserInfo(), "Do not put credentials in the URL");
        String username = System.getenv().getOrDefault("LITECART_ADMIN_USER", "admin");
        String password = System.getenv("LITECART_ADMIN_PASSWORD");
        assertNotNull(password, "Set LITECART_ADMIN_PASSWORD or run run_lab07.cmd");
        assertFalse(password.isBlank(), "Enter your local administrator password");

        FirefoxOptions options = new FirefoxOptions();
        options.setCapability("webSocketUrl", true);
        if (Boolean.getBoolean("headless")) options.addArguments("-headless");
        driver = new FirefoxDriver(options);
        driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(60));
        wait = new WebDriverWait(driver, Duration.ofSeconds(30));

        // Optional HTTP Basic authentication in front of the Litecart login form.
        network = new Network(driver);
        network.addIntercept(new AddInterceptParameters(InterceptPhase.AUTH_REQUIRED));
        Set<String> answered = ConcurrentHashMap.newKeySet();
        network.onAuthRequired(event -> {
            if (!event.isBlocked()) return;
            String requestId = event.getRequest().getRequestId();
            URI url = URI.create(event.getRequest().getUrl());
            if (sameOrigin(base, url) && url.getPath().startsWith(base.getPath())
                    && answered.add(requestId)) {
                network.continueWithAuth(requestId, new UsernameAndPassword(username, password));
            } else {
                network.cancelAuth(requestId);
            }
        });

        driver.get(USERS);
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGIN_FORM));
        enter(By.cssSelector("#box-login input[name='username']"), username);
        // Never assert or log the actual password value.
        WebElement passwordInput = driver.findElement(By.cssSelector("#box-login input[name='password']"));
        passwordInput.clear();
        passwordInput.sendKeys(password);
        click(By.cssSelector("#box-login button[name='login']"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGOUT));
        wait.until(ExpectedConditions.visibilityOfElementLocated(USER_TABLE));
    }

    @Test
    @Order(1)
    @DisplayName("1. Users: all and active users; select all / clear all")
    void usersCountAndSelectAll() {
        final Set<String> ids = new LinkedHashSet<>();
        final int[] active = {0};
        final int[] expectedTotal = {-1};

        eachPage(USERS, USER_TABLE, page -> {
            WebElement table = driver.findElement(USER_TABLE);
            int footer = footerCount(table);
            if (expectedTotal[0] == -1) expectedTotal[0] = footer;
            assertEquals(expectedTotal[0], footer, "Users total changed during pagination");

            List<WebElement> rows = table.findElements(ROWS);
            for (WebElement row : rows) {
                WebElement checkbox = row.findElement(By.cssSelector("input[type='checkbox']"));
                String id = checkbox.getDomProperty("value");
                assertTrue(ids.add(id), "Duplicate user across pages: " + id);
                // Litecart marks disabled accounts with class semi-transparent.
                if (!row.getDomAttribute("class").contains("semi-transparent")) active[0]++;
            }

            List<WebElement> boxes = table.findElements(ROW_CHECKBOXES);
            assertEquals(rows.size(), boxes.size(), "One checkbox per user expected");
            verifyMaster(table, boxes);
            System.out.printf("Users page %d: %d rows; select/clear all OK%n", page, rows.size());
        });

        assertEquals(expectedTotal[0], ids.size(), "User list count differs from footer");
        assertTrue(active[0] <= ids.size());
        assertTrue(active[0] >= 1, "At least the administrator must be enabled");
        System.out.printf("Users: total=%d, active=%d, inactive=%d%n",
                ids.size(), active[0], ids.size() - active[0]);
    }

    @Test
    @Order(2)
    @DisplayName("2. Search Translations: count checkboxes on every page and check master toggle")
    void translationsCountAndSelectAll() {
        final Set<String> ids = new LinkedHashSet<>();
        final int[] rowBoxes = {0};
        final int[] filterBoxes = {0};
        final List<Integer> missingMaster = new ArrayList<>();
        final List<String> failedMaster = new ArrayList<>();
        final int[] pages = {0};

        eachPage(TRANSLATIONS, TRANSLATION_TABLE, page -> {
            pages[0]++;
            WebElement table = driver.findElement(TRANSLATION_TABLE);
            List<WebElement> boxes = table.findElements(ROW_CHECKBOXES);
            assertEquals(table.findElements(ROWS).size(), boxes.size(),
                    "Expected one HTML enabled checkbox per translation");
            for (WebElement box : boxes) {
                String name = box.getDomAttribute("name");
                assertTrue(ids.add(name), "Repeated translation checkbox: " + name);
            }
            rowBoxes[0] += boxes.size();

            // Filters repeat on each page. Count separately from record checkboxes.
            int filters = driver.findElements(
                    By.cssSelector("form[name='search_form'] input[type='checkbox']")).size();
            filterBoxes[0] += filters;
            int all = driver.findElements(By.cssSelector("#content input[type='checkbox']")).size();
            System.out.printf("Translations page %d: records=%d, filters=%d, all checkboxes=%d%n",
                    page, boxes.size(), filters, all);

            if (table.findElements(MASTER).isEmpty()) {
                missingMaster.add(page);
                // Stock Litecart 1.3.6 lacks this control. Check a row checkbox
                // without submitting or modifying any saved translation.
                if (!boxes.isEmpty()) {
                    WebElement box = boxes.get(0);
                    boolean before = box.isSelected();
                    box.click();
                    assertEquals(!before, box.isSelected());
                    box.click();
                    assertEquals(before, box.isSelected());
                }
            } else {
                try {
                    verifyMaster(table, boxes);
                } catch (AssertionError | WebDriverException e) {
                    failedMaster.add("page " + page + ": " + e.getMessage());
                }
            }
        });

        assertTrue(pages[0] > 0);
        assertTrue(rowBoxes[0] > 0, "No translation records found");
        assertEquals(ids.size(), rowBoxes[0], "Translations counted twice");
        System.out.printf("Translations: pages=%d, record checkboxes=%d, repeated filter checkboxes=%d%n",
                pages[0], rowBoxes[0], filterBoxes[0]);
        System.out.println("Pages without select-all control: " + missingMaster);
        // Do not simulate a missing UI control with JavaScript or report a false pass.
        assertTrue(missingMaster.isEmpty() && failedMaster.isEmpty(),
                "Select-all requirement not met. Missing on pages " + missingMaster
                        + "; failed toggles: " + failedMaster
                        + ". The original Litecart 1.3.6 Search Translations page has no master toggle.");
    }

    @Test
    @Order(3)
    @DisplayName("3. Countries: add all Swedish counties and verify saved zones")
    void addAllCountryZones() {
        driver.get(COUNTRIES);
        wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        WebElement country = swedenRow();
        String editUrl = country.findElement(By.cssSelector("td:nth-child(5) a")).getDomProperty("href");
        int listedBefore = Integer.parseInt(country.findElement(By.cssSelector("td:nth-child(6)")).getText().trim());

        goLocal(editUrl);
        wait.until(ExpectedConditions.visibilityOfElementLocated(ZONE_TABLE));
        Map<String, String> before = zones();
        assertEquals(listedBefore, before.size(), "Country list and editor disagree");
        // Preserve existing data; do not overwrite or delete unexpected zones.
        for (Map.Entry<String, String> entry : before.entrySet()) {
            assertEquals(SWEDISH_COUNTIES.get(entry.getKey()), entry.getValue(),
                    "Unexpected existing Swedish zone; inspect manually: " + entry.getKey());
        }

        int added = 0;
        for (Map.Entry<String, String> entry : new TreeMap<>(SWEDISH_COUNTIES).entrySet()) {
            if (before.containsKey(entry.getKey())) continue;
            enter(By.name("zone[code]"), entry.getKey());
            enter(By.name("zone[name]"), entry.getValue());
            click(By.name("add_zone"));
            added++;
            int expected = before.size() + added;
            wait.until(d -> d.findElements(ZONE_ROWS).size() == expected);
            assertEquals(entry.getValue(), zones().get(entry.getKey()), "New zone was not added");
        }
        assertEquals(before.size() + added, zones().size());
        assertEquals(SWEDISH_COUNTIES, zones());

        if (added > 0) {
            click(By.name("save"));
            wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        } else {
            System.out.println("Swedish counties are already present; no duplicate records added.");
            driver.get(COUNTRIES);
            wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        }

        int listedAfter = Integer.parseInt(swedenRow().findElement(By.cssSelector("td:nth-child(6)")).getText().trim());
        assertEquals(before.size() + added, listedAfter, "Number of stored zones differs from added count");
        assertEquals(21, listedAfter, "Expected all 21 counties");
        goLocal(editUrl);
        wait.until(ExpectedConditions.visibilityOfElementLocated(ZONE_TABLE));
        assertEquals(SWEDISH_COUNTIES, zones(), "Zones were not persisted");
        System.out.printf("Sweden: before=%d, added=%d, saved=%d%n", before.size(), added, listedAfter);
    }

    @Test
    @Order(4)
    @DisplayName("4. Pages: fill Head Title and Meta Description for every page")
    void fillAllPageMetadata() {
        Map<String, String> pages = new LinkedHashMap<>();
        final int[] footer = {-1};
        eachPage(PAGES, PAGE_TABLE, page -> {
            WebElement table = driver.findElement(PAGE_TABLE);
            int total = footerCount(table);
            if (footer[0] == -1) footer[0] = total;
            assertEquals(footer[0], total, "Pages total changed");
            for (WebElement row : table.findElements(ROWS)) {
                WebElement link = row.findElement(By.cssSelector("td:nth-child(4) a"));
                assertNull(pages.put(link.getDomProperty("href"), link.getText()), "Duplicate page link");
            }
        });
        assertFalse(pages.isEmpty(), "No information pages found");
        assertEquals(footer[0], pages.size(), "Not all pages collected");

        int updated = 0;
        for (Map.Entry<String, String> page : pages.entrySet()) {
            goLocal(page.getKey());
            wait.until(ExpectedConditions.visibilityOfElementLocated(META_FIELDS));
            List<WebElement> fields = driver.findElements(META_FIELDS);
            assertFalse(fields.isEmpty(), "Metadata fields absent");
            Map<String, String> expected = new LinkedHashMap<>();
            Set<String> headLanguages = new HashSet<>();
            Set<String> descriptionLanguages = new HashSet<>();
            boolean changed = false;
            for (WebElement field : fields) {
                String name = field.getDomAttribute("name");
                boolean titleField = name.startsWith("head_title[");
                String language = name.substring(name.indexOf('[') + 1, name.lastIndexOf(']'));
                (titleField ? headLanguages : descriptionLanguages).add(language);
                String title = driver.findElement(By.name("title[" + language + "]")).getDomProperty("value");
                if (title.isBlank()) title = page.getValue();
                assertFalse(title.isBlank(), "Page title is empty");
                String value = field.getDomProperty("value");
                // Fill blank fields for each configured language. Preserve existing metadata.
                if (value.isBlank()) {
                    value = titleField ? title + " | My Store" : "My Store - " + title;
                    field.clear();
                    field.sendKeys(value);
                    assertEquals(value, field.getDomProperty("value"));
                    changed = true;
                }
                expected.put(name, value);
            }
            assertFalse(headLanguages.isEmpty());
            assertEquals(headLanguages, descriptionLanguages, "Metadata fields missing for a language");
            if (changed) {
                click(By.name("save"));
                wait.until(ExpectedConditions.visibilityOfElementLocated(PAGE_TABLE));
                updated++;
            }

            goLocal(page.getKey());
            wait.until(ExpectedConditions.visibilityOfElementLocated(META_FIELDS));
            assertEquals(expected.size(), driver.findElements(META_FIELDS).size());
            for (Map.Entry<String, String> field : expected.entrySet()) {
                String persisted = driver.findElement(By.name(field.getKey())).getDomProperty("value");
                assertFalse(persisted.isBlank(), "Empty metadata: " + field.getKey());
                assertEquals(field.getValue(), persisted, "Metadata was not saved: " + page.getValue());
            }
            System.out.printf("Page '%s': %d metadata fields verified%n", page.getValue(), expected.size());
        }
        System.out.printf("Pages verified=%d, updated=%d%n", pages.size(), updated);
    }

    private WebElement swedenRow() {
        List<WebElement> rows = driver.findElement(COUNTRY_TABLE).findElements(ROWS);
        List<WebElement> matches = new ArrayList<>();
        for (WebElement row : rows) {
            if ("SE".equals(row.findElement(By.cssSelector("td:nth-child(4)")).getText().trim())) matches.add(row);
        }
        assertEquals(1, matches.size(), "Expected exactly one Sweden entry");
        return matches.get(0);
    }

    private Map<String, String> zones() {
        List<WebElement> rows = driver.findElements(ZONE_ROWS);
        Map<String, String> values = new LinkedHashMap<>();
        for (WebElement row : rows) {
            String code = row.findElement(By.cssSelector("input[name$='[code]']")).getDomProperty("value");
            String name = row.findElement(By.cssSelector("input[name$='[name]']")).getDomProperty("value");
            assertNull(values.put(code, name), "Duplicate zone code: " + code);
        }
        return values;
    }

    private void verifyMaster(WebElement table, List<WebElement> boxes) {
        List<WebElement> masters = table.findElements(MASTER);
        assertEquals(1, masters.size(), "Expected a single select-all control");
        WebElement master = masters.get(0);
        List<Boolean> initial = boxes.stream().map(WebElement::isSelected).toList();
        try {
            for (WebElement box : boxes) if (box.isSelected()) box.click();
            master.click();
            wait.until(d -> boxes.stream().allMatch(WebElement::isSelected));
            assertTrue(boxes.stream().allMatch(WebElement::isSelected));
            master.click();
            wait.until(d -> boxes.stream().noneMatch(WebElement::isSelected));
            assertTrue(boxes.stream().noneMatch(WebElement::isSelected));
        } finally {
            // Restore initial client-side selection without submitting the form.
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).isSelected() != initial.get(i)) boxes.get(i).click();
            }
        }
    }

    private void eachPage(String start, By table, IntConsumer action) {
        goLocal(start);
        Set<String> visited = new HashSet<>();
        int page = 1;
        while (true) {
            wait.until(ExpectedConditions.visibilityOfElementLocated(table));
            assertTrue(visited.add(driver.getCurrentUrl()), "Pagination loop");
            action.accept(page++);
            List<WebElement> next = driver.findElements(NEXT);
            if (next.isEmpty()) return;
            goLocal(next.get(0).getDomProperty("href"));
        }
    }

    private int footerCount(WebElement table) {
        String text = table.findElement(By.cssSelector("tr.footer")).getText();
        Matcher matcher = Pattern.compile("([0-9]+)\\s*$").matcher(text);
        assertTrue(matcher.find(), "Cannot read total: " + text);
        return Integer.parseInt(matcher.group(1));
    }

    private static boolean sameOrigin(URI a, URI b) {
        return a.getScheme().equalsIgnoreCase(b.getScheme())
                && a.getHost().equalsIgnoreCase(b.getHost()) && a.getPort() == b.getPort();
    }

    private void goLocal(String url) {
        URI target = URI.create(url);
        URI base = URI.create(ADMIN);
        assertTrue(sameOrigin(base, target) && target.getPath().startsWith(base.getPath()),
                "Refusing to navigate outside the local admin panel");
        driver.get(url);
    }

    private void enter(By by, String value) {
        WebElement element = wait.until(ExpectedConditions.elementToBeClickable(by));
        element.clear();
        if (!value.isEmpty()) element.sendKeys(value);
        assertEquals(value, element.getDomProperty("value"));
    }

    private void click(By by) {
        wait.until(ExpectedConditions.elementToBeClickable(by)).click();
    }

    @AfterEach
    void stopBrowser() {
        if (driver == null) return;
        try {
            if (network != null) network.close();
        } finally {
            driver.quit();
        }
    }
}
