package com.depmap.adapter.staticscan;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.ArrayInitializerExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Dedektörlerin ortak sözdizimi işleri. Tip çözümü yapılmaz: anotasyonlar basit adlarıyla tanınır, metin
 * değerleri yalnızca literal, aynı tipte tanımlı {@code static final} sabit veya bunların birleşimiyse çözülür.
 */
final class JavaSyntax {

    /** Spring eşleme anotasyonu → HTTP metodu; {@code RequestMapping} metodu kendi özelliğinden okur. */
    private static final Map<String, String> MAPPINGS = Map.of(
            "GetMapping", "GET", "PostMapping", "POST", "PutMapping", "PUT",
            "DeleteMapping", "DELETE", "PatchMapping", "PATCH");
    private static final String REQUEST_MAPPING = "RequestMapping";

    /** Bir eşleme: HTTP metodu ve (henüz birleştirilmemiş) yol. */
    record Mapping(String method, String path) {
    }

    private JavaSyntax() {
    }

    static Optional<AnnotationExpr> annotation(NodeWithAnnotations<?> node, String simpleName) {
        return node.getAnnotations().stream().filter(a -> a.getName().getIdentifier().equals(simpleName)).findFirst();
    }

    /** Anotasyon özelliği; tek değerli biçim ({@code @X("a")}) {@code value} sayılır. */
    static Optional<Expression> attribute(AnnotationExpr annotation, String name) {
        if (annotation instanceof SingleMemberAnnotationExpr single) {
            return "value".equals(name) ? Optional.of(single.getMemberValue()) : Optional.empty();
        }
        if (annotation instanceof NormalAnnotationExpr normal) {
            return normal.getPairs().stream().filter(p -> p.getNameAsString().equals(name))
                    .map(MemberValuePair::getValue).findFirst();
        }
        return Optional.empty();
    }

    /** İlk bulunan özellik (ör. {@code name} yoksa {@code value}). */
    static Optional<Expression> attribute(AnnotationExpr annotation, String first, String second) {
        Optional<Expression> found = attribute(annotation, first);
        return found.isPresent() ? found : attribute(annotation, second);
    }

    /** Dizi başlatıcıysa öğeleri, değilse tek öğe. */
    static List<Expression> elements(Expression expression) {
        if (expression instanceof ArrayInitializerExpr array) {
            return new ArrayList<>(array.getValues());
        }
        return List.of(expression);
    }

    /**
     * İfadenin derleme anında bilinen metin değeri ve ardından yer tutucu çözümü. Çözülemezse boş; çağıran
     * taraf uyarı üretir.
     */
    static Optional<String> text(Expression expression, Node scope, ServiceContext context) {
        return constant(expression, scope, 0).flatMap(context::resolve);
    }

    private static Optional<String> constant(Expression expression, Node scope, int depth) {
        if (depth > 10) {
            return Optional.empty();
        }
        if (expression instanceof StringLiteralExpr literal) {
            return Optional.of(literal.asString());
        }
        if (expression instanceof TextBlockLiteralExpr block) {
            return Optional.of(block.asString());
        }
        if (expression instanceof BinaryExpr binary && binary.getOperator() == BinaryExpr.Operator.PLUS) {
            Optional<String> left = constant(binary.getLeft(), scope, depth + 1);
            Optional<String> right = constant(binary.getRight(), scope, depth + 1);
            return left.isPresent() && right.isPresent() ? Optional.of(left.get() + right.get()) : Optional.empty();
        }
        Optional<TypeDeclaration<?>> owner = enclosingType(scope);
        if (owner.isEmpty()) {
            return Optional.empty();
        }
        String name;
        if (expression instanceof NameExpr nameExpr) {
            name = nameExpr.getNameAsString();
        } else if (expression instanceof FieldAccessExpr access && access.getScope() instanceof NameExpr typeName
                && typeName.getNameAsString().equals(owner.get().getNameAsString())) {
            name = access.getNameAsString();
        } else {
            return Optional.empty();
        }
        return constantField(owner.get(), name)
                .flatMap(v -> v.getInitializer())
                .flatMap(init -> constant(init, owner.get(), depth + 1));
    }

    private static Optional<VariableDeclarator> constantField(TypeDeclaration<?> type, String name) {
        for (FieldDeclaration field : type.getFields()) {
            if (!field.isFinal() || !(field.isStatic() || type.isClassOrInterfaceDeclaration()
                    && type.asClassOrInterfaceDeclaration().isInterface())) {
                continue;
            }
            for (VariableDeclarator variable : field.getVariables()) {
                if (variable.getNameAsString().equals(name)) {
                    return Optional.of(variable);
                }
            }
        }
        return Optional.empty();
    }

    static Optional<TypeDeclaration<?>> enclosingType(Node node) {
        if (node instanceof TypeDeclaration<?> type) {
            return Optional.of(type);
        }
        return node.findAncestor(TypeDeclaration.class).map(t -> (TypeDeclaration<?>) t);
    }

    /**
     * Tipin üzerindeki {@code @RequestMapping} yolları (önek); yoksa tek boş önek. Çözülemeyen yol uyarı üretir
     * ve atlanır.
     */
    static List<String> typePrefixes(TypeDeclaration<?> type, SourceFile file, ServiceContext context) {
        Optional<AnnotationExpr> mapping = annotation(type, REQUEST_MAPPING);
        if (mapping.isEmpty()) {
            return List.of("");
        }
        return paths(mapping.get(), type, file, context);
    }

    /** Metodun eşlemeleri; eşleme anotasyonu yoksa boş liste. */
    static List<Mapping> mappings(NodeWithAnnotations<?> method, Node scope, SourceFile file,
            ServiceContext context) {
        List<Mapping> result = new ArrayList<>();
        for (AnnotationExpr annotation : method.getAnnotations()) {
            String simple = annotation.getName().getIdentifier();
            List<String> methods;
            if (MAPPINGS.containsKey(simple)) {
                methods = List.of(MAPPINGS.get(simple));
            } else if (REQUEST_MAPPING.equals(simple)) {
                methods = requestMethods(annotation);
                if (methods.isEmpty()) {
                    context.warn(file, annotation, annotation + ": HTTP metodu belirtilmemiş, endpoint atlandı");
                    continue;
                }
            } else {
                continue;
            }
            for (String path : paths(annotation, scope, file, context)) {
                methods.forEach(m -> result.add(new Mapping(m, path)));
            }
        }
        return result;
    }

    private static List<String> requestMethods(AnnotationExpr annotation) {
        return attribute(annotation, "method").map(JavaSyntax::elements).orElse(List.of()).stream()
                .map(e -> e instanceof FieldAccessExpr f ? f.getNameAsString() : e.toString())
                .toList();
    }

    private static List<String> paths(AnnotationExpr annotation, Node scope, SourceFile file,
            ServiceContext context) {
        Optional<Expression> value = attribute(annotation, "path", "value");
        if (value.isEmpty()) {
            return List.of("");
        }
        List<String> result = new ArrayList<>();
        for (Expression element : elements(value.get())) {
            Optional<String> path = text(element, scope, context);
            if (path.isPresent()) {
                result.add(path.get());
            } else {
                context.warn(file, element, "yol '" + element + "' çözülemedi, endpoint atlandı");
            }
        }
        return result;
    }

    /** Yol parçalarını tek eğik çizgiyle birleştirir; sonuç boşsa {@code /}. */
    static String joinPaths(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            for (String segment : part.split("/")) {
                if (!segment.isBlank()) {
                    out.append('/').append(segment.trim());
                }
            }
        }
        return out.length() == 0 ? "/" : out.toString();
    }
}
