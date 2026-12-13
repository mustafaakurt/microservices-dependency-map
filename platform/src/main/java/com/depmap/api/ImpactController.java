package com.depmap.api;

import com.depmap.api.dto.ImpactResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Etki analizi ucu: projenin ana ucu. */
@RestController
@RequestMapping("/api/v1")
public class ImpactController {

    private final AnalysisService analysis;

    public ImpactController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    // Zorunluluk ve aralık denetimi AnalysisService'te: hata, sözleşmedeki INVALID_PARAMETER biçiminde dönsün.
    @GetMapping("/impact")
    public ImpactResponse impact(@RequestParam(required = false) String service,
            @RequestParam(required = false) String endpoint, @RequestParam(required = false) Integer depth) {
        return analysis.impact(service, endpoint, depth);
    }

    /** {@code depth=abc}: ipucu, aralık dışı derinlikle aynı olsun; aralık ayardan geldiği için burada kurulur. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e) {
        ApiException error = "depth".equals(e.getName())
                ? analysis.invalidDepth(String.valueOf(e.getValue()))
                : ApiExceptionHandler.invalidParameter(e);
        return ResponseEntity.status(error.status()).body(error.toError());
    }
}
