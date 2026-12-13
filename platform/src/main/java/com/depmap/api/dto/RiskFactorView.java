package com.depmap.api.dto;

/** Risk skorunun bir faktörü; {@code raw} iki, {@code points} bir ondalığa yuvarlanmış. */
public record RiskFactorView(String factor, String name, double raw, int weight, double points) {
}
