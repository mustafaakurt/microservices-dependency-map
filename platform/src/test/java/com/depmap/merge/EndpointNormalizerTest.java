package com.depmap.merge;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** Mimari bölüm 4.5: Feign yolu ile trace'teki http.route aynı şablona iner. */
class EndpointNormalizerTest {

    private static final Map<String, String> ALIASES = Map.of("account-service", "account");

    private static String normalize(String name) {
        return EndpointNormalizer.normalize(name, ALIASES);
    }

    @Test
    void pathVariablesBecomeId() {
        // Mimari ve API sözleşmesindeki örnek biçim: GET /accounts/{id}
        assertThat(normalize("account GET /accounts/{accountId}")).isEqualTo("account GET /accounts/{id}");
        assertThat(normalize("account GET /accounts/{id}")).isEqualTo("account GET /accounts/{id}");
    }

    @Test
    void feignPathAndHttpRouteMeet() {
        assertThat(normalize("account GET /accounts/{accountId}/"))
                .isEqualTo(normalize("account GET /accounts/{id}"));
    }

    @Test
    void everyVariableAndRegexVariableIsNormalized() {
        assertThat(normalize("account GET /customers/{customerId}/accounts/{no:\\d+}"))
                .isEqualTo("account GET /customers/{id}/accounts/{id}");
    }

    @Test
    void methodUppercased() {
        assertThat(normalize("account get /accounts")).isEqualTo("account GET /accounts");
    }

    @Test
    void queryFragmentDuplicateAndTrailingSlashesRemoved() {
        assertThat(normalize("account GET //accounts//{id}/?expand=true#x")).isEqualTo("account GET /accounts/{id}");
    }

    @Test
    void leadingSlashAdded() {
        assertThat(normalize("account POST accounts")).isEqualTo("account POST /accounts");
    }

    @Test
    void rootPathStays() {
        assertThat(normalize("account GET /")).isEqualTo("account GET /");
    }

    @Test
    void serviceAliasResolved() {
        assertThat(normalize("account-service GET /accounts/{accountId}")).isEqualTo("account GET /accounts/{id}");
    }

    @Test
    void extraWhitespaceCollapsed() {
        assertThat(normalize("  account   GET   /accounts ")).isEqualTo("account GET /accounts");
    }

    @Test
    void unparseableNameKeptTrimmed() {
        assertThat(normalize(" account-GET-accounts ")).isEqualTo("account-GET-accounts");
    }
}
