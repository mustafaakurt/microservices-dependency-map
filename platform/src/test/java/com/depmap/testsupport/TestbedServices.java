package com.depmap.testsupport;

import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.manual.ManualAdapter;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Test ortamının servis klasörleri. Testbed'de klasör adı servis adıyla aynıdır; bu yalnızca test
 * ortamının bir özelliğidir, tarayıcı servis adını klasörden değil {@code spring.application.name}'den alır.
 * Liste katalogdaki dış olmayan servislerden türetilir (core-banking dış sistemdir, kodu yoktur).
 */
public final class TestbedServices {

    public static final Path DIR = Path.of("..", "testbed").toAbsolutePath().normalize();
    public static final Path CONFIG = Path.of("..", "config").toAbsolutePath().normalize();

    private TestbedServices() {
    }

    public static List<String> names() {
        return new CatalogAdapter(CONFIG.resolve("services.yaml")).services().stream()
                .filter(s -> !s.external()).map(ServiceInfo::name).toList();
    }

    /** Her servis klasörü ayrı bir kök; compose ve .env.example'daki STATIC_SCAN_ROOTS ile aynı liste. */
    public static List<Path> roots() {
        return names().stream().map(DIR::resolve).toList();
    }

    /** STATIC_SCAN_ROOTS biçiminde (virgülle ayrılmış mutlak yollar). */
    public static String scanRootsProperty() {
        return String.join(",", roots().stream().map(Path::toString).toList());
    }

    /** config/dependencies.yaml alias tablosu. */
    public static Map<String, String> aliases() {
        return new ManualAdapter(CONFIG.resolve("dependencies.yaml"),
                new CatalogAdapter(CONFIG.resolve("services.yaml")).services(),
                Clock.systemUTC()).aliases().asMap();
    }
}
