package com.depmap.analysis;

import java.util.Objects;

/**
 * Bir servisin yapısal ölçümleri (Analiz Kuralları bölüm 4 ve 6).
 *
 * @param fanIn bu servise yalnızca kesin kenarla doğrudan bağımlı servis sayısı
 * @param fanOut bu servisin yalnızca kesin kenarla doğrudan bağımlı olduğu servis sayısı
 * @param betweenness yalnızca kesin kenarlardan kurulan grafta yönlü, ağırlıksız, normalize edilmemiş ham değer
 * @param callVolume servise gelen CALLS kenarlarının callCount toplamı; veri yoksa 0
 * @param certainImpact etki analizinde KESIN sınıfla etkilenen servis sayısı
 * @param potentialImpact etki analizinde POTANSIYEL sınıfla etkilenen servis sayısı
 * @param inCycle boyutu 1'den büyük bir SCC'nin (tüm kenarlarla) üyesiyse true
 * @param spofCandidate kesin etki, kendisi hariç servis sayısına oranla SPOF eşiğine ulaşıyorsa true
 */
public record ServiceMetrics(String service, int fanIn, int fanOut, double betweenness, long callVolume,
        int certainImpact, int potentialImpact, boolean inCycle, boolean spofCandidate) {

    public ServiceMetrics {
        Objects.requireNonNull(service, "service");
    }
}
