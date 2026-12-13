package com.depmap.api;

import com.depmap.ingest.IngestService;
import com.depmap.ingest.IngestStatus;
import com.depmap.ingest.TriggerResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Toplamayı istek üzerine başlatır ve son turun durumunu verir. Grafa bağlı değildir: Neo4j boşken ya da
 * erişilemezken de durum okunabilir, çünkü sorunun nedeni tam olarak burada görünür.
 */
@RestController
@RequestMapping("/api/v1/ingest")
public class IngestController {

    private final IngestService ingest;

    public IngestController(IngestService ingest) {
        this.ingest = ingest;
    }

    /** Turu arka planda başlatır; cevap turun bitmesini beklemez. */
    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh() {
        if (ingest.trigger() == TriggerResult.ALREADY_RUNNING) {
            throw ApiException.ingestRunning("Toplama zaten calisiyor",
                    "Turun bitmesini GET /api/v1/ingest/status ile izleyin, sonra yeniden deneyin");
        }
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/status")
    public IngestStatus status() {
        return ingest.status();
    }
}
