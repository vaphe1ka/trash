package edu.lab.testing;

import org.junit.jupiter.api.Test;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;

class LocalAdminLinksCheck {
    private final URI base = URI.create("http://localhost:8080/litecart/admin/");
    @Test
    void legacyLinks() {
        String query = "?app=translations&doc=search&page=2";
        String expected = base + "index.php" + query;
        assertEquals(expected, LocalAdminLinks.resolve(base, "http://localhost:8080/litecart/admin" + query).toString());
        assertEquals(expected, LocalAdminLinks.resolve(base, "http://localhost/litecart/admin/" + query).toString());
        assertEquals(expected, LocalAdminLinks.resolve(base, "http://127.0.0.1:8080/litecart/admin/index.php" + query).toString());
        assertEquals(expected, LocalAdminLinks.resolve(base, query).toString());
        assertThrows(IllegalArgumentException.class, () -> LocalAdminLinks.resolve(base, "http://example.org/litecart/admin/"));
        assertThrows(IllegalArgumentException.class, () -> LocalAdminLinks.resolve(base, "http://localhost:8080/litecart/admin-other/"));
        assertThrows(IllegalArgumentException.class, () -> LocalAdminLinks.resolve(base, "http://localhost:8081/litecart/admin/"));
    }
}
