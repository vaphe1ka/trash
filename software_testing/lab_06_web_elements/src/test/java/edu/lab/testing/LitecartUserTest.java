package edu.lab.testing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.PageLoadStrategy;
import org.openqa.selenium.UnexpectedAlertBehaviour;
import org.openqa.selenium.UsernameAndPassword;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.bidi.module.Network;
import org.openqa.selenium.bidi.network.AddInterceptParameters;
import org.openqa.selenium.bidi.network.InterceptPhase;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lab 06: Работа с элементами страниц. Litecart 1.3.6 admin UI.
 * Tests must run against a local educational installation, never a production store.
 */
class LitecartUserTest {
    private static final String ADMIN = System.getProperty(
            "adminUrl", "http://localhost:8080/litecart/admin/").replaceAll("/+$", "") + "/";
    private static final String USERS = ADMIN + "index.php?app=users&doc=users";
    private static final By LOGIN_FORM = By.cssSelector("#box-login form[name='login_form']");
    private static final By USER_LIST = By.cssSelector("form[name='users_form'] table.dataTable");
    private static final By LOGOUT = By.cssSelector("#sidebar a[href*='logout.php']");
    private static final By ERROR = By.cssSelector("#notices .errors");
    private static final By SUCCESS = By.cssSelector("#notices .success");
    private static final By CREATE = By.cssSelector("#content a[href*='doc=edit_user']:not([href*='user_id='])");

    private FirefoxDriver driver;
    private WebDriverWait wait;
    private Network network;
    private String adminName;
    private String adminPassword;
    // Only a name verified absent before a create attempt is eligible for cleanup.
    private String ownedUser;
    private final String userPassword = "Lab06-" + UUID.randomUUID();

    @BeforeEach
    void startBrowser() {
        URI base = URI.create(ADMIN);
        assertTrue("http".equals(base.getScheme()) || "https".equals(base.getScheme()),
                "Use an HTTP(S) URL");
        assertTrue("localhost".equalsIgnoreCase(base.getHost()) || "127.0.0.1".equals(base.getHost()),
                "Run only against the local training Litecart");
        assertNull(base.getUserInfo(), "Do not put passwords in URLs");
        adminName = System.getenv().getOrDefault("LITECART_ADMIN_USER", "admin");
        adminPassword = System.getenv("LITECART_ADMIN_PASSWORD");
        assertNotNull(adminPassword, "Set LITECART_ADMIN_PASSWORD (or run run_lab06.cmd)");
        assertFalse(adminPassword.isBlank(), "Enter the password of your installed Litecart admin");
        assertNotEquals("user", adminName, "The lab account must not be the administrator");

        FirefoxOptions options = new FirefoxOptions();
        options.setCapability("webSocketUrl", true);
        options.setPageLoadStrategy(PageLoadStrategy.EAGER);
        options.setUnhandledPromptBehaviour(UnexpectedAlertBehaviour.ACCEPT);
        if (Boolean.getBoolean("headless")) options.addArguments("-headless");
        long started = System.nanoTime();
        System.out.println("Starting Firefox (including driver resolution)...");
        driver = new FirefoxDriver(options);
        System.out.printf("Firefox started in %.1f s%n", (System.nanoTime() - started) / 1e9);
        driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(45));
        wait = new WebDriverWait(driver, Duration.ofSeconds(20));

        // Apache may protect admin/ with HTTP Basic authentication.
        // This is distinct from the Litecart HTML login form under test.
        // Use BiDi, not Chrome-specific CDP, and never send credentials to other sites.
        network = new Network(driver);
        network.addIntercept(new AddInterceptParameters(InterceptPhase.AUTH_REQUIRED));
        Set<String> answered = ConcurrentHashMap.newKeySet();
        network.onAuthRequired(event -> {
            if (!event.isBlocked()) return;
            String requestId = event.getRequest().getRequestId();
            URI url = URI.create(event.getRequest().getUrl());
            if (base.getScheme().equalsIgnoreCase(url.getScheme())
                    && base.getHost().equalsIgnoreCase(url.getHost())
                    && base.getPort() == url.getPort()
                    && url.getPath().startsWith(base.getPath())
                    && answered.add(requestId)) {
                network.continueWithAuth(requestId, new UsernameAndPassword(adminName, adminPassword));
            } else {
                network.cancelAuth(requestId);
            }
        });
    }

    @Test
    @DisplayName("01-07: создание, активация, вход, выход, вход admin, отключение, удаление")
    void userLifecycle() {
        final String username = "user";
        loginSuccessfully(adminName, adminPassword);
        assertNull(findUser(username), "User already exists; no existing account will be changed");
        ownedUser = username;

        // 1. Register a new disabled admin-panel user.
        openCreateForm();
        fillUserForm(username, userPassword, userPassword);
        setCheckbox(By.name("status"), false);
        click(By.name("save"));
        assertUserStatus(username, false);
        step("1. Создание отключенной учетной записи user");

        // Negative: disabled user cannot log in, even with correct password.
        logout();
        rejectLogin(username, userPassword);
        loginSuccessfully(adminName, adminPassword);

        // 2. Enable the account from the Users list.
        changeStatus(username, true);
        step("2. Активация user");

        // Negative: incorrect password of active user must be rejected.
        logout();
        rejectLogin(username, userPassword + "-wrong");

        // 3. Successful login under the new account.
        loginSuccessfully(username, userPassword);
        step("3. Авторизация user");

        // 4. Logout, then attempt to open a protected page.
        logout();
        assertProtectedPageRequiresLogin();
        step("4. Выход user и проверка защиты страницы");

        // 5. Log in as administrator again.
        loginSuccessfully(adminName, adminPassword);
        step("5. Авторизация admin");

        // 6. Disable only the account created by this test.
        changeStatus(username, false);
        step("6. Отключение user");
        logout();
        rejectLogin(username, userPassword);

        // 7. Delete the test account and verify it no longer exists.
        loginSuccessfully(adminName, adminPassword);
        deleteOwnedUser();
        ownedUser = null;
        step("7. Удаление user");

        // Negative: deleted user cannot log in.
        logout();
        rejectLogin(username, userPassword);
    }

    @Test
    @DisplayName("Негативный сценарий: разные пароли при регистрации")
    void mismatchedPasswordsRejected() {
        invalidRegistration(false);
    }

    @Test
    @DisplayName("Негативный сценарий: пустой пароль при регистрации")
    void missingPasswordRejected() {
        invalidRegistration(true);
    }

    private void invalidRegistration(boolean missing) {
        String username = "user_lab06_" + UUID.randomUUID().toString().substring(0, 8);
        loginSuccessfully(adminName, adminPassword);
        assertNull(findUser(username), "Test username already exists");
        ownedUser = username;
        openCreateForm();
        fillUserForm(username, missing ? "" : userPassword, missing ? "" : userPassword + "-wrong");
        click(By.name("save"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(ERROR));
        assertNull(findUser(username), "Invalid registration created an account");
        ownedUser = null;
        step(missing ? "Пустой пароль отклонен" : "Несовпадающие пароли отклонены");
    }

    private void loginSuccessfully(String username, String password) {
        submitLogin(username, password);
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGOUT));
        // Litecart 1.3.6 reports the authenticated username in its success notice.
        assertTrue(wait.until(ExpectedConditions.visibilityOfElementLocated(SUCCESS))
                .getText().contains(username), "Login did not confirm the requested username");
        wait.until(ExpectedConditions.visibilityOfElementLocated(USER_LIST));
    }

    private void submitLogin(String username, String password) {
        driver.get(USERS);
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGIN_FORM));
        enter(By.cssSelector("#box-login input[name='username']"), username);
        enter(By.cssSelector("#box-login input[name='password']"), password);
        setCheckbox(By.cssSelector("#box-login input[name='remember_me']"), false);
        click(By.cssSelector("#box-login button[name='login']"));
    }

    private void rejectLogin(String username, String password) {
        submitLogin(username, password);
        wait.until(ExpectedConditions.visibilityOfElementLocated(ERROR));
        assertTrue(driver.findElements(LOGOUT).isEmpty(), "Rejected login opened admin panel");
        assertProtectedPageRequiresLogin();
        step("Негативная авторизация отклонена: " + username);
    }

    private void logout() {
        click(LOGOUT);
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGIN_FORM));
    }

    private void assertProtectedPageRequiresLogin() {
        driver.get(USERS);
        wait.until(ExpectedConditions.visibilityOfElementLocated(LOGIN_FORM));
        assertTrue(driver.findElements(USER_LIST).isEmpty(), "Protected Users page is accessible");
    }

    private void openCreateForm() {
        driver.get(USERS);
        wait.until(ExpectedConditions.visibilityOfElementLocated(USER_LIST));
        click(CREATE);
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.name("confirmed_password")));
    }

    private void fillUserForm(String username, String password, String confirmed) {
        enter(By.name("username"), username);
        enter(By.name("password"), password);
        enter(By.name("confirmed_password"), confirmed);
    }

    // Traverse all pages rather than assuming the username is on the first page.
    private WebElement findUser(String username) {
        driver.get(USERS);
        Set<String> visited = new HashSet<>();
        while (true) {
            wait.until(ExpectedConditions.visibilityOfElementLocated(USER_LIST));
            assertTrue(visited.add(driver.getCurrentUrl()), "Pagination loop");
            for (WebElement row : driver.findElements(
                    By.cssSelector("form[name='users_form'] tr.row"))) {
                if (row.findElement(By.cssSelector("td:nth-child(3) a")).getText().equals(username)) {
                    return row;
                }
            }
            var next = driver.findElements(By.cssSelector("head link[rel='next']"));
            if (next.isEmpty()) return null;
            driver.get(next.get(0).getDomProperty("href"));
        }
    }

    private void assertUserStatus(String username, boolean enabled) {
        WebElement row = findUser(username);
        assertNotNull(row, "Account was not found: " + username);
        boolean disabled = row.getDomAttribute("class").contains("semi-transparent");
        assertEquals(enabled, !disabled, "Unexpected account status");
        row.findElement(By.cssSelector("td:nth-child(3) a")).click();
        WebElement status = wait.until(ExpectedConditions.visibilityOfElementLocated(By.name("status")));
        assertEquals(enabled, status.isSelected(), "Status checkbox did not persist");
    }

    private void changeStatus(String username, boolean enabled) {
        assertEquals(ownedUser, username, "Only the lab account may be changed");
        WebElement row = findUser(username);
        assertNotNull(row);
        WebElement checkbox = row.findElement(By.cssSelector("input[type='checkbox']"));
        if (!checkbox.isSelected()) checkbox.click();
        assertTrue(checkbox.isSelected());
        click(By.name(enabled ? "enable" : "disable"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(USER_LIST));
        assertUserStatus(username, enabled);
    }

    private void deleteOwnedUser() {
        assertNotNull(ownedUser);
        assertNotEquals(adminName, ownedUser);
        WebElement row = findUser(ownedUser);
        if (row == null) return;
        row.findElement(By.cssSelector("td:nth-child(3) a")).click();
        // Verify the exact account before using the destructive action.
        assertEquals(ownedUser, driver.findElement(By.name("username")).getDomProperty("value"));
        click(By.name("delete"));
        // Firefox may already have handled the native confirm under ACCEPT.
        // Accept it explicitly if still open; otherwise wait for the real list,
        // not for an alert that may no longer exist.
        wait.until(d -> {
            try {
                d.switchTo().alert().accept();
            } catch (NoAlertPresentException alreadyHandled) {
                // No outstanding prompt; deletion still has to be verified.
            }
            return d.findElements(USER_LIST).stream().anyMatch(WebElement::isDisplayed);
        });
        assertNull(findUser(ownedUser), "Delete did not remove the test account");
    }

    private void enter(By by, String value) {
        WebElement input = wait.until(ExpectedConditions.elementToBeClickable(by));
        input.clear();
        if (!value.isEmpty()) input.sendKeys(value);
        if ("password".equals(input.getDomAttribute("type"))) {
            assertTrue(value.equals(input.getDomProperty("value")), "Password input value mismatch");
        } else {
            assertEquals(value, input.getDomProperty("value"), "Input value mismatch");
        }
    }

    private void click(By by) {
        wait.until(ExpectedConditions.elementToBeClickable(by)).click();
    }

    private void setCheckbox(By by, boolean checked) {
        WebElement checkbox = wait.until(ExpectedConditions.elementToBeClickable(by));
        if (checkbox.isSelected() != checked) checkbox.click();
        assertEquals(checked, checkbox.isSelected());
    }

    private void step(String message) {
        System.out.println("OK: " + message);
    }

    @AfterEach
    void cleanup() {
        if (driver == null) return;
        try {
            // Recover from a failed step without leaving the temporary user behind.
            if (ownedUser != null) {
                driver.get(ADMIN + "logout.php");
                loginSuccessfully(adminName, adminPassword);
                deleteOwnedUser();
                ownedUser = null;
            }
        } finally {
            try {
                if (network != null) network.close();
            } finally {
                driver.quit();
            }
        }
    }
}
