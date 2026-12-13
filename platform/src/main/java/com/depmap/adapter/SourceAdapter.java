package com.depmap.adapter;

import java.util.List;

/**
 * Her kaynak için tek sözleşme: kaynağı oku, ham ilişki kayıtları üret.
 *
 * <p>Yeni bir kaynak eklemek yalnızca bu arayüzü uygulayan yeni bir sınıf yazmaktır; çekirdek
 * değişmez. Kaynağa özgü ayarlar (adres, zaman penceresi, dosya yolu) uygulamanın kendi
 * sorumluluğundadır, bu yüzden {@link #collect()} parametre almaz.
 */
public interface SourceAdapter {

    /** Bu adapter'ın ürettiği kayıtların {@link RawRelation#source()} değeri. */
    Source source();

    /**
     * Kaynağı okur. Kaynak okunamazsa istisna fırlatır; hatayı yutmak ve boş liste dönmek
     * yasaktır, çünkü çağıran taraf durumu {@code FAILED} olarak raporlamalıdır.
     */
    List<RawRelation> collect();

    /**
     * Ayarı verilmemiş kaynak tura girmez; {@code sources} içinde görünmez, {@link #warnings()} ile
     * neden devre dışı olduğunu söyler. Ayar eksikliği hata değildir, açılışı durdurmaz.
     */
    default boolean enabled() {
        return true;
    }

    /**
     * Kaynağın son {@link #collect()} çağrısındaki (devre dışıysa yapılandırmayla ilgili) uyarıları.
     * Önceki turun uyarılarını taşımaz: her {@code collect()} listeyi baştan kurar.
     */
    default List<String> warnings() {
        return List.of();
    }
}
