package com.depmap.api.dto;

import java.util.List;

/** Etkilenen bir ekip, iletişim bilgisi ve ekibin etkilenen servisleri. */
public record TeamGroup(String team, String contact, List<String> services) {
}
