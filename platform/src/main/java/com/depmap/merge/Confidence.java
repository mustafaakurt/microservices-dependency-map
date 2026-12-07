package com.depmap.merge;

/** Bir kenarın güven skoru (1-10) ve ondan çıkan sınıfı. */
public record Confidence(int value, EdgeClass edgeClass) {
}
