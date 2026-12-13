package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import java.util.List;

/**
 * Bir istemci teknolojisini (Feign, Kafka, sunulan endpoint'ler...) tanıyan dedektör. Tarayıcı her servis
 * için kayıtlı tüm dedektörleri aynı {@link ServiceContext} ile çalıştırır; yeni bir teknoloji eklemek
 * yalnızca bu arayüzü uygulayan yeni bir sınıf yazmaktır.
 *
 * <p>Ayrıştırılamayan yapı istisna değildir: dedektör {@link ServiceContext#warn(String)} ile bildirir ve
 * devam eder.
 */
public interface Detector {

    List<RawRelation> detect(ServiceContext context);
}
