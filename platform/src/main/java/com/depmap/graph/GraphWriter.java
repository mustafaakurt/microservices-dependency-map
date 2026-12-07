package com.depmap.graph;

import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.MergeResult;
import java.time.Instant;
import java.util.Collection;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Birleştirme çıktısını Neo4j'ye idempotent yazar ve {@code DEPENDS_ON} kenarlarını depodaki tüm
 * temel kenarlardan yeniden türetir. Bir tur tek transaction'dır.
 */
public class GraphWriter {

    private final Neo4jClient client;
    private final PlatformTransactionManager transactionManager;
    private final ConfidenceScorer scorer;
    private final DependencyDeriver deriver;

    public GraphWriter(Neo4jClient client, PlatformTransactionManager transactionManager, ConfidenceScorer scorer,
            DependencyDeriver deriver) {
        this.client = client;
        this.transactionManager = transactionManager;
        this.scorer = scorer;
        this.deriver = deriver;
    }

    /**
     * @param result bu turun birleştirilmiş kenarları (bir kaynak başarısızsa eksik olabilir)
     * @param services katalog meta verisi
     * @param now bayatlığın ölçüldüğü an
     */
    public void write(MergeResult result, Collection<ServiceMeta> services, Instant now) {
        throw new UnsupportedOperationException("C5: henüz yazılmadı");
    }
}
