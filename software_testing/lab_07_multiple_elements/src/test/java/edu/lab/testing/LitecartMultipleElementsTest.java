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
                "Используйте только локальную учебную установку Litecart");
        assertNull(base.getUserInfo(), "Не указывайте логин и пароль в URL");
        String username = System.getenv().getOrDefault("LITECART_ADMIN_USER", "admin");
        String password = System.getenv("LITECART_ADMIN_PASSWORD");
        assertNotNull(password, "Укажите LITECART_ADMIN_PASSWORD или запустите run_lab07.cmd");
        assertFalse(password.isBlank(), "Введите пароль администратора Litecart");

        FirefoxOptions options = new FirefoxOptions();
        options.setCapability("webSocketUrl", true);
        options.setPageLoadStrategy(PageLoadStrategy.EAGER);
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
            if (sameOrigin(base, url) && LocalAdminLinks.isAdminPath(base, url)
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
    @DisplayName("1. Пользователи: подсчёт всех и активных, выделение и снятие выделения")
    void usersCountAndSelectAll() {
        final Set<String> ids = new LinkedHashSet<>();
        final int[] active = {0};
        final int[] expectedTotal = {-1};

        eachPage(USERS, USER_TABLE, page -> {
            WebElement table = driver.findElement(USER_TABLE);
            int footer = footerCount(table);
            if (expectedTotal[0] == -1) expectedTotal[0] = footer;
            assertEquals(expectedTotal[0], footer, "Количество пользователей изменилось при переходе между страницами");

            List<WebElement> rows = table.findElements(ROWS);
            for (WebElement row : rows) {
                WebElement checkbox = row.findElement(By.cssSelector("input[type='checkbox']"));
                String id = checkbox.getDomProperty("value");
                assertTrue(ids.add(id), "Пользователь повторяется на нескольких страницах: " + id);
                // Litecart marks disabled accounts with class semi-transparent.
                if (!row.getDomAttribute("class").contains("semi-transparent")) active[0]++;
            }

            List<WebElement> boxes = table.findElements(ROW_CHECKBOXES);
            assertEquals(rows.size(), boxes.size(), "У каждой записи должен быть один чекбокс");
            verifyMaster(table, boxes);
            System.out.printf("Пользователи, страница %d: %d записей; выделение и снятие выделения работают%n", page, rows.size());
        });

        assertEquals(expectedTotal[0], ids.size(), "Количество пользователей не совпадает с итогом таблицы");
        assertTrue(active[0] <= ids.size());
        assertTrue(active[0] >= 1, "Администратор должен быть активен");
        System.out.printf("Пользователи: всего=%d, активных=%d, неактивных=%d%n",
                ids.size(), active[0], ids.size() - active[0]);
    }

    @Test
    @Order(2)
    @DisplayName("2. Переводы: подсчёт чекбоксов на всех страницах и проверка общего переключателя")
    void translationsCountAndSelectAll() {
        final Set<String> ids = new LinkedHashSet<>();
        final int[] rowBoxes = {0};
        final int[] filterBoxes = {0};
        final int[] allBoxes = {0};
        final List<Integer> missingMaster = new ArrayList<>();
        final List<String> failedMaster = new ArrayList<>();
        final int[] pages = {0};

        eachPage(TRANSLATIONS, TRANSLATION_TABLE, page -> {
            pages[0]++;
            WebElement table = driver.findElement(TRANSLATION_TABLE);
            List<WebElement> boxes = table.findElements(ROW_CHECKBOXES);
            assertEquals(table.findElements(ROWS).size(), boxes.size(),
                    "Ожидается один чекбокс HTML enabled на перевод");
            for (WebElement box : boxes) {
                String name = box.getDomAttribute("name");
                assertTrue(ids.add(name), "Повторяющийся чекбокс перевода: " + name);
            }
            rowBoxes[0] += boxes.size();

            // Filters repeat on each page. Count separately from record checkboxes.
            int filters = driver.findElements(
                    By.cssSelector("form[name='search_form'] input[type='checkbox']")).size();
            filterBoxes[0] += filters;
            int all = driver.findElements(By.cssSelector("#content input[type='checkbox']")).size();
            allBoxes[0] += all;
            System.out.printf("Переводы, страница %d: записей=%d, чекбоксов фильтра=%d, всего чекбоксов=%d%n",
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
                    failedMaster.add("страница " + page + ": " + e.getMessage());
                }
            }
        });

        assertTrue(pages[0] > 0);
        assertTrue(rowBoxes[0] > 0, "Записи переводов не найдены");
        assertEquals(ids.size(), rowBoxes[0], "Некоторые переводы подсчитаны дважды");
        System.out.printf("Переводы: страниц=%d, чекбоксов записей=%d, повторяющихся чекбоксов фильтра=%d, всего чекбоксов=%d%n",
                pages[0], rowBoxes[0], filterBoxes[0], allBoxes[0]);
        System.out.println("Страницы без общего переключателя: " + missingMaster);
        // Do not simulate a missing UI control with JavaScript or report a false pass.
        assertTrue(missingMaster.isEmpty() && failedMaster.isEmpty(),
                "Требование общего выделения не выполнено. Переключатель отсутствует на страницах " + missingMaster
                        + "; ошибки переключения: " + failedMaster
                        + ". В исходной версии Litecart 1.3.6 в разделе Search Translations нет общего переключателя.");
    }

    @Test
    @Order(3)
    @DisplayName("3. Страны: добавление всех областей Швеции и проверка сохранения")
    void addAllCountryZones() {
        driver.get(COUNTRIES);
        wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        WebElement country = swedenRow();
        String editUrl = country.findElement(By.cssSelector("td:nth-child(5) a")).getDomProperty("href");
        int listedBefore = Integer.parseInt(country.findElement(By.cssSelector("td:nth-child(6)")).getText().trim());

        goLocal(editUrl);
        wait.until(ExpectedConditions.visibilityOfElementLocated(ZONE_TABLE));
        Map<String, String> before = zones();
        assertEquals(listedBefore, before.size(), "Число областей в списке и редакторе различается");
        // Preserve existing data; do not overwrite or delete unexpected zones.
        for (Map.Entry<String, String> entry : before.entrySet()) {
            assertEquals(SWEDISH_COUNTIES.get(entry.getKey()), entry.getValue(),
                    "Найдена существующая область с неожиданными данными; проверьте вручную: " + entry.getKey());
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
            assertEquals(entry.getValue(), zones().get(entry.getKey()), "Новая область не добавлена");
        }
        assertEquals(before.size() + added, zones().size());
        assertEquals(SWEDISH_COUNTIES, zones());

        if (added > 0) {
            click(By.name("save"));
            wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        } else {
            System.out.println("Все области Швеции уже есть; дубликаты не добавлены.");
            driver.get(COUNTRIES);
            wait.until(ExpectedConditions.visibilityOfElementLocated(COUNTRY_TABLE));
        }

        int listedAfter = Integer.parseInt(swedenRow().findElement(By.cssSelector("td:nth-child(6)")).getText().trim());
        assertEquals(before.size() + added, listedAfter, "Количество сохранённых областей не соответствует числу добавленных");
        assertEquals(21, listedAfter, "Ожидается 21 область");
        goLocal(editUrl);
        wait.until(ExpectedConditions.visibilityOfElementLocated(ZONE_TABLE));
        assertEquals(SWEDISH_COUNTIES, zones(), "Области не сохранились");
        System.out.printf("Швеция: было областей=%d, добавлено=%d, сохранено=%d%n", before.size(), added, listedAfter);
    }

    @Test
    @Order(4)
    @DisplayName("4. Страницы: заполнение заголовка Head Title и описания Meta Description")
    void fillAllPageMetadata() {
        Map<String, String> pages = new LinkedHashMap<>();
        final int[] footer = {-1};
        eachPage(PAGES, PAGE_TABLE, page -> {
            WebElement table = driver.findElement(PAGE_TABLE);
            int total = footerCount(table);
            if (footer[0] == -1) footer[0] = total;
            assertEquals(footer[0], total, "Количество страниц изменилось");
            for (WebElement row : table.findElements(ROWS)) {
                WebElement link = row.findElement(By.cssSelector("td:nth-child(4) a"));
                assertNull(pages.put(link.getDomProperty("href"), link.getText()), "Повторяющаяся ссылка на страницу");
            }
        });
        assertFalse(pages.isEmpty(), "Информационные страницы не найдены");
        assertEquals(footer[0], pages.size(), "Собраны не все страницы");

        int updated = 0;
        for (Map.Entry<String, String> page : pages.entrySet()) {
            goLocal(page.getKey());
            wait.until(ExpectedConditions.visibilityOfElementLocated(META_FIELDS));
            List<WebElement> fields = driver.findElements(META_FIELDS);
            assertFalse(fields.isEmpty(), "Поля метаданных отсутствуют");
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
                assertFalse(title.isBlank(), "Название страницы пустое");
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
            assertEquals(headLanguages, descriptionLanguages, "Для одного из языков отсутствуют поля метаданных");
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
                assertFalse(persisted.isBlank(), "Пустое поле метаданных: " + field.getKey());
                assertEquals(field.getValue(), persisted, "Метаданные не сохранились: " + page.getValue());
            }
            System.out.printf("Страница «%s»: проверено полей метаданных — %d%n", page.getValue(), expected.size());
        }
        System.out.printf("Страниц проверено=%d, обновлено=%d%n", pages.size(), updated);
    }

    private WebElement swedenRow() {
        List<WebElement> rows = driver.findElement(COUNTRY_TABLE).findElements(ROWS);
        List<WebElement> matches = new ArrayList<>();
        for (WebElement row : rows) {
            if ("SE".equals(row.findElement(By.cssSelector("td:nth-child(4)")).getText().trim())) matches.add(row);
        }
        assertEquals(1, matches.size(), "Ожидается одна запись о Швеции");
        return matches.get(0);
    }

    private Map<String, String> zones() {
        List<WebElement> rows = driver.findElements(ZONE_ROWS);
        Map<String, String> values = new LinkedHashMap<>();
        for (WebElement row : rows) {
            String code = row.findElement(By.cssSelector("input[name$='[code]']")).getDomProperty("value");
            String name = row.findElement(By.cssSelector("input[name$='[name]']")).getDomProperty("value");
            assertNull(values.put(code, name), "Повторяющийся код области: " + code);
        }
        return values;
    }

    private void verifyMaster(WebElement table, List<WebElement> boxes) {
        List<WebElement> masters = table.findElements(MASTER);
        assertEquals(1, masters.size(), "Ожидается один общий переключатель выделения");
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
            assertTrue(visited.add(driver.getCurrentUrl()), "Обнаружен цикл переходов между страницами");
            action.accept(page++);
            List<WebElement> next = driver.findElements(NEXT);
            if (next.isEmpty()) return;
            goLocal(next.get(0).getDomProperty("href"));
        }
    }

    private int footerCount(WebElement table) {
        String text = table.findElement(By.cssSelector("tr.footer")).getText();
        Matcher matcher = Pattern.compile("([0-9]+)\\s*$").matcher(text);
        assertTrue(matcher.find(), "Не удалось прочитать итоговое количество: " + text);
        return Integer.parseInt(matcher.group(1));
    }

    private static boolean sameOrigin(URI a, URI b) {
        return a.getScheme().equalsIgnoreCase(b.getScheme())
                && a.getHost().equalsIgnoreCase(b.getHost()) && a.getPort() == b.getPort();
    }

    private void goLocal(String url) {
        URI target = LocalAdminLinks.resolve(URI.create(ADMIN), url);
        driver.get(target.toString());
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
