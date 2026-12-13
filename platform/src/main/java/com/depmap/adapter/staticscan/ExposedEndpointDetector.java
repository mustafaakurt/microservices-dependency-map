package com.depmap.adapter.staticscan;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import java.util.ArrayList;
import java.util.List;

/**
 * Servisin sunduğu endpoint'ler (EXPOSES): {@code @RestController} veya {@code @Controller} sınıflarındaki
 * eşlemeler, sınıf seviyesindeki {@code @RequestMapping} önekiyle. Endpoint adı trace ile aynı biçimdedir
 * ({@code servis METOD /yol}); böylece statik ve dinamik kayıt aynı Endpoint düğümünde buluşur.
 */
public final class ExposedEndpointDetector implements Detector {

    @Override
    public List<RawRelation> detect(ServiceContext context) {
        List<RawRelation> result = new ArrayList<>();
        for (SourceFile file : context.sources()) {
            for (ClassOrInterfaceDeclaration type : file.unit().findAll(ClassOrInterfaceDeclaration.class)) {
                if (type.isInterface() || (JavaSyntax.annotation(type, "RestController").isEmpty()
                        && JavaSyntax.annotation(type, "Controller").isEmpty())) {
                    continue;
                }
                List<String> prefixes = JavaSyntax.typePrefixes(type, file, context);
                for (MethodDeclaration method : type.getMethods()) {
                    for (JavaSyntax.Mapping mapping : JavaSyntax.mappings(method, type, file, context)) {
                        for (String prefix : prefixes) {
                            String path = JavaSyntax.joinPaths(prefix, mapping.path());
                            result.add(context.relation(RelationType.EXPOSES, NodeRef.endpoint(
                                    context.serviceName() + " " + mapping.method() + " " + path)));
                        }
                    }
                }
            }
        }
        return result;
    }
}
