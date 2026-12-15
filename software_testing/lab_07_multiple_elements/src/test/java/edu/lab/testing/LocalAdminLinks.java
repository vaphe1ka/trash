package edu.lab.testing;

import java.net.URI;

/** Normalizes links emitted by the legacy Litecart admin panel. */
final class LocalAdminLinks {
    private LocalAdminLinks() {}

    static boolean isAdminPath(URI base, URI target) {
        String root = base.getPath();
        String path = target.normalize().getPath();
        if (path == null || path.contains("\\") || path.contains("..")) return false;
        return path.equals(root.substring(0, root.length() - 1)) || path.startsWith(root);
    }

    static URI resolve(URI base, String href) {
        URI target = base.resolve(URI.create(href)).normalize();
        String host = target.getHost();
        boolean loopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
        boolean valid = loopback && base.getScheme().equalsIgnoreCase(target.getScheme())
                && target.getUserInfo() == null
                && (target.getPort() == base.getPort() || target.getPort() == -1)
                && isAdminPath(base, target);
        if (!valid) throw new IllegalArgumentException("Ссылка ведёт за пределы локальной админ-панели");

        // Litecart 1.3.6 strips /index.php, sometimes leaving /admin?app=...
        // Rebuild using the configured origin (including its port) and entry point.
        String path = target.getRawPath();
        if (target.getPath().equals(base.getPath().substring(0, base.getPath().length() - 1))
                || target.getPath().equals(base.getPath())) {
            path = base.getRawPath() + "index.php";
        }
        return URI.create(base.getScheme() + "://" + base.getRawAuthority() + path
                + (target.getRawQuery() == null ? "" : "?" + target.getRawQuery())
                + (target.getRawFragment() == null ? "" : "#" + target.getRawFragment()));
    }
}
