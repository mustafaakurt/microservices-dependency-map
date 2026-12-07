/**
 * Adapter sözleşmesi (Mimari bölüm 5): {@link com.depmap.adapter.SourceAdapter} ve
 * {@link com.depmap.adapter.RawRelation}.
 *
 * <p>Bu paketin kökü yalnızca sözleşmeyi taşır ve çekirdeğin görebileceği tek adapter yüzeyidir.
 * Somut adapter'lar (Tempo, Feign/yml taraması, YAML) alt paketlerde yaşar
 * (örn. {@code com.depmap.adapter.trace}); çekirdek onları import etmez.
 */
package com.depmap.adapter;
