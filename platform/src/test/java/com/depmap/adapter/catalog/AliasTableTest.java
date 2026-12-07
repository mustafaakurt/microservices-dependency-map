package com.depmap.adapter.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

class AliasTableTest {

    private final AliasTable table = new AliasTable(Map.of("account-service", "account"));

    @Test
    void resolvesAliasToCanonicalName() {
        assertThat(table.resolve("account-service")).isEqualTo("account");
        assertThat(table.target("account-service")).contains("account");
    }

    @Test
    void nonAliasResolvesToItself() {
        assertThat(table.resolve("ledger")).isEqualTo("ledger");
        assertThat(table.target("ledger")).isEmpty();
    }

    @Test
    void exposesImmutableCopy() {
        assertThat(table.asMap()).containsExactly(Map.entry("account-service", "account"));
    }
}
