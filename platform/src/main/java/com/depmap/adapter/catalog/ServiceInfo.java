package com.depmap.adapter.catalog;

/** services.yaml'daki bir servisin meta verisi (Mimari bölüm 7). team, domain ve contact boş olabilir. */
public record ServiceInfo(String name, String team, String domain, String contact, int tier, boolean external) {
}
