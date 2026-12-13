package com.depmap.adapter.staticscan;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code @FeignClient(name|value, url, path)} arayüzleri: servis seviyesinde CALLS, metot eşlemelerinden
 * CALLS_ENDPOINT. Hedef, Feign adıdır; kanonik servis adına alias tablosuyla birleştirmede çevrilir. Endpoint
 * yolu url'in yol kısmı + {@code path} + metot eşlemesidir; url çözülemezse yol bilinemeyeceği için yalnızca
 * CALLS yazılır.
 */
public final class FeignDetector implements Detector {

    @Override
    public List<RawRelation> detect(ServiceContext context) {
        List<RawRelation> result = new ArrayList<>();
        for (SourceFile file : context.sources()) {
            for (TypeDeclaration<?> type : file.unit().findAll(TypeDeclaration.class)) {
                JavaSyntax.annotation(type, "FeignClient")
                        .ifPresent(feign -> result.addAll(client(type, feign, file, context)));
            }
        }
        return result;
    }

    private static List<RawRelation> client(TypeDeclaration<?> type, AnnotationExpr feign, SourceFile file,
            ServiceContext context) {
        Optional<Expression> nameExpr = JavaSyntax.attribute(feign, "name", "value");
        if (nameExpr.isEmpty()) {
            context.warn(file, feign, type.getNameAsString() + ": @FeignClient name/value yok, istemci atlandı");
            return List.of();
        }
        Optional<String> name = JavaSyntax.text(nameExpr.get(), type, context).map(String::trim)
                .filter(s -> !s.isEmpty());
        if (name.isEmpty()) {
            context.warn(file, feign, type.getNameAsString() + ": @FeignClient name '" + nameExpr.get()
                    + "' çözülemedi, istemci atlandı");
            return List.of();
        }

        List<RawRelation> result = new ArrayList<>();
        result.add(context.relation(RelationType.CALLS, NodeRef.service(name.get())));

        Optional<String> base = basePath(type, feign, file, context);
        if (base.isEmpty()) {
            return result;
        }
        for (MethodDeclaration method : type.getMethods()) {
            for (JavaSyntax.Mapping mapping : JavaSyntax.mappings(method, type, file, context)) {
                String path = JavaSyntax.joinPaths(base.get(), mapping.path());
                result.add(context.relation(RelationType.CALLS_ENDPOINT,
                        NodeRef.endpoint(name.get() + " " + mapping.method() + " " + path)));
            }
        }
        return result;
    }

    /** url'in yol kısmı ile {@code path}; çözülemezse uyarı ve boş. */
    private static Optional<String> basePath(TypeDeclaration<?> type, AnnotationExpr feign, SourceFile file,
            ServiceContext context) {
        String urlPath = "";
        Optional<Expression> urlExpr = JavaSyntax.attribute(feign, "url");
        if (urlExpr.isPresent()) {
            Optional<String> url = JavaSyntax.text(urlExpr.get(), type, context);
            if (url.isEmpty()) {
                context.warn(file, feign, type.getNameAsString() + ": url '" + urlExpr.get()
                        + "' çözülemedi, endpoint'ler atlandı");
                return Optional.empty();
            }
            Optional<String> parsed = pathOf(url.get().trim());
            if (parsed.isEmpty()) {
                context.warn(file, feign, type.getNameAsString() + ": url '" + url.get()
                        + "' ayrıştırılamadı, endpoint'ler atlandı");
                return Optional.empty();
            }
            urlPath = parsed.get();
        }
        String path = "";
        Optional<Expression> pathExpr = JavaSyntax.attribute(feign, "path");
        if (pathExpr.isPresent()) {
            Optional<String> resolved = JavaSyntax.text(pathExpr.get(), type, context);
            if (resolved.isEmpty()) {
                context.warn(file, feign, type.getNameAsString() + ": path '" + pathExpr.get()
                        + "' çözülemedi, endpoint'ler atlandı");
                return Optional.empty();
            }
            path = resolved.get();
        }
        return Optional.of(JavaSyntax.joinPaths(urlPath, path));
    }

    /** Şemasız adres de kabul edilir (Feign {@code host:port/yol} biçimini http sayar). */
    private static Optional<String> pathOf(String url) {
        if (url.isEmpty()) {
            return Optional.of("");
        }
        try {
            URI uri = new URI(url.contains("://") ? url : "http://" + url);
            return Optional.of(uri.getPath() == null ? "" : uri.getPath());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
