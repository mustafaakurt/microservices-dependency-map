package com.depmap.adapter.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ServiceCatalogTest {

    private static final ServiceInfo ACCOUNT = new ServiceInfo("account", "Hesap Ekibi", "Hesaplar", "#hesap-ekibi", 1, false);

    private final ServiceCatalog catalog =
            new ServiceCatalog(List.of(ACCOUNT), new AliasTable(Map.of("account-service", "account")), 2);

    @Test
    void findsServiceByCanonicalNameOrAlias() {
        assertThat(catalog.find("account")).contains(ACCOUNT);
        assertThat(catalog.find("account-service")).contains(ACCOUNT);
        assertThat(catalog.tierOf("account-service")).isEqualTo(1);
        assertThat(catalog.unknownServices()).isEmpty();
    }

    @Test
    void unknownServiceGetsDefaultTierAndIsReported() {
        assertThat(catalog.find("payment")).isEmpty();
        assertThat(catalog.tierOf("payment")).isEqualTo(2);
        assertThat(catalog.unknownServices()).containsExactly("payment");
    }

    @Test
    void defaultTierComesFromConstructor() {
        ServiceCatalog other = new ServiceCatalog(List.of(ACCOUNT), new AliasTable(Map.of()), 3);
        assertThat(other.tierOf("payment")).isEqualTo(3);
    }

    @Test
    void unknownServiceIsWarnedOncePerService(CapturedOutput output) {
        catalog.tierOf("payment");
        catalog.tierOf("payment");
        catalog.tierOf("payment");
        catalog.tierOf("billing");

        String warning = "'payment' services.yaml'da yok";
        assertThat(countOccurrences(output.getAll(), warning)).isEqualTo(1);
        assertThat(output.getAll()).contains("'billing' services.yaml'da yok").contains("tier 2");
        assertThat(catalog.unknownServices()).containsExactlyInAnyOrder("payment", "billing");
    }

    @Test
    void defaultTierOutsideRangeIsRejected() {
        assertThatThrownBy(() -> new ServiceCatalog(List.of(), new AliasTable(Map.of()), 4))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CATALOG_DEFAULT_TIER");
    }

    private static int countOccurrences(String text, String fragment) {
        int count = 0;
        for (int i = text.indexOf(fragment); i >= 0; i = text.indexOf(fragment, i + 1)) {
            count++;
        }
        return count;
    }
}
