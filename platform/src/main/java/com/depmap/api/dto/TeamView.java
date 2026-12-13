package com.depmap.api.dto;

import java.util.List;

/** {@code GET /teams} elemanı; gruplama {@code /impact} {@code teams[]} ile aynıdır. */
public record TeamView(String team, String contact, List<String> domains, List<String> services) {
}
