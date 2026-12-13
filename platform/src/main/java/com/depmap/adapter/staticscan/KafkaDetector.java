package com.depmap.adapter.staticscan;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.type.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Kafka topic'leri: {@code @KafkaListener(topics)} → CONSUMES, {@code KafkaTemplate.send(topic, ...)} →
 * PUBLISHES. Topic adı literal, aynı tipte sabit veya {@code @Value("${...}")} ile beslenen alandan (alan
 * enjeksiyonu ya da kurucu parametresi) okunur ve servisin ayarlarıyla çözülür. Topic düğümü trace ile aynı
 * biçimde {@code kafka:ad} olarak yazılır (Mimari bölüm 4, topic eşleme).
 */
public final class KafkaDetector implements Detector {

    static final String BROKER_PREFIX = "kafka:";
    private static final String TEMPLATE_TYPE = "KafkaTemplate";

    @Override
    public List<RawRelation> detect(ServiceContext context) {
        List<RawRelation> result = new ArrayList<>();
        for (SourceFile file : context.sources()) {
            for (TypeDeclaration<?> type : file.unit().findAll(TypeDeclaration.class)) {
                listeners(type, file, context, result);
                sends(type, file, context, result);
            }
        }
        return result;
    }

    // --- tüketici ---

    private static void listeners(TypeDeclaration<?> type, SourceFile file, ServiceContext context,
            List<RawRelation> result) {
        List<NodeWithAnnotations<?>> annotated = new ArrayList<>();
        annotated.add(type);
        annotated.addAll(type.getMethods());
        for (NodeWithAnnotations<?> node : annotated) {
            Optional<AnnotationExpr> listener = JavaSyntax.annotation(node, "KafkaListener");
            if (listener.isEmpty()) {
                continue;
            }
            AnnotationExpr annotation = listener.get();
            for (String unsupported : List.of("topicPattern", "topicPartitions")) {
                if (JavaSyntax.attribute(annotation, unsupported).isPresent()) {
                    context.warn(file, annotation, annotation + ": " + unsupported
                            + " statik olarak çözülemez, topic atlandı");
                }
            }
            Optional<Expression> topics = JavaSyntax.attribute(annotation, "topics", "value");
            if (topics.isEmpty()) {
                continue;
            }
            for (Expression element : JavaSyntax.elements(topics.get())) {
                Optional<String> topic = JavaSyntax.text(element, type, context);
                if (topic.isEmpty()) {
                    context.warn(file, element, "@KafkaListener topic '" + element + "' çözülemedi, atlandı");
                    continue;
                }
                for (String name : topic.get().split(",")) {
                    if (!name.isBlank()) {
                        result.add(context.relation(RelationType.CONSUMES, NodeRef.topic(BROKER_PREFIX + name.trim())));
                    }
                }
            }
        }
    }

    // --- üretici ---

    private static void sends(TypeDeclaration<?> type, SourceFile file, ServiceContext context,
            List<RawRelation> result) {
        Set<String> templates = type.getFields().stream()
                .filter(f -> isTemplate(f.getElementType()))
                .flatMap(f -> f.getVariables().stream()).map(VariableDeclarator::getNameAsString)
                .collect(Collectors.toSet());
        for (MethodCallExpr call : type.findAll(MethodCallExpr.class)) {
            if (!call.getNameAsString().equals("send") || !callsTemplate(call, templates)
                    || nearestType(call) != type) {
                continue;
            }
            if (call.getArguments().size() < 2) {
                context.warn(file, call, call + ": topic çağrının içinde değil (ProducerRecord/Message), atlandı");
                continue;
            }
            Optional<String> topic = topicOf(call.getArgument(0), call, type, context);
            if (topic.isEmpty()) {
                context.warn(file, call, call + ": topic '" + call.getArgument(0) + "' çözülemedi, atlandı");
                continue;
            }
            result.add(context.relation(RelationType.PUBLISHES, NodeRef.topic(BROKER_PREFIX + topic.get().trim())));
        }
    }

    private static boolean isTemplate(Type type) {
        return type.isClassOrInterfaceType()
                && type.asClassOrInterfaceType().getName().getIdentifier().equals(TEMPLATE_TYPE);
    }

    private static boolean callsTemplate(MethodCallExpr call, Set<String> templates) {
        Optional<Expression> scope = call.getScope();
        if (scope.isEmpty()) {
            return false;
        }
        if (scope.get() instanceof NameExpr name) {
            return templates.contains(name.getNameAsString()) && !isLocal(call, name.getNameAsString());
        }
        return scope.get() instanceof FieldAccessExpr access && access.getScope() instanceof ThisExpr
                && templates.contains(access.getNameAsString());
    }

    private static TypeDeclaration<?> nearestType(Node node) {
        return JavaSyntax.enclosingType(node).orElse(null);
    }

    /** İlk argüman: literal/sabit ya da {@code @Value} ile beslenen alan. Yerel değişken ve parametre çözülemez. */
    private static Optional<String> topicOf(Expression argument, MethodCallExpr call, TypeDeclaration<?> type,
            ServiceContext context) {
        String field = null;
        if (argument instanceof NameExpr name) {
            if (isLocal(call, name.getNameAsString())) {
                return Optional.empty();
            }
            field = name.getNameAsString();
        } else if (argument instanceof FieldAccessExpr access && access.getScope() instanceof ThisExpr) {
            field = access.getNameAsString();
        }
        Optional<String> constant = JavaSyntax.text(argument, type, context);
        if (constant.isPresent() || field == null) {
            return constant;
        }
        return valueInjected(type, field).flatMap(context::resolve);
    }

    /** Alanın {@code @Value} ifadesi: alanın kendisinde ya da kurucuda {@code this.f = p} ile atanan parametrede. */
    private static Optional<String> valueInjected(TypeDeclaration<?> type, String field) {
        for (FieldDeclaration declaration : type.getFields()) {
            if (declaration.getVariables().stream().anyMatch(v -> v.getNameAsString().equals(field))) {
                Optional<String> direct = valueAnnotation(declaration);
                if (direct.isPresent()) {
                    return direct;
                }
            }
        }
        for (ConstructorDeclaration constructor : type.getConstructors()) {
            for (AssignExpr assign : constructor.getBody().findAll(AssignExpr.class)) {
                if (!assignsField(assign.getTarget(), field) || !(assign.getValue() instanceof NameExpr value)) {
                    continue;
                }
                Optional<Parameter> parameter = constructor.getParameterByName(value.getNameAsString());
                if (parameter.isPresent()) {
                    Optional<String> injected = valueAnnotation(parameter.get());
                    if (injected.isPresent()) {
                        return injected;
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static boolean assignsField(Expression target, String field) {
        if (target instanceof FieldAccessExpr access && access.getScope() instanceof ThisExpr) {
            return access.getNameAsString().equals(field);
        }
        return target instanceof NameExpr name && name.getNameAsString().equals(field);
    }

    private static Optional<String> valueAnnotation(NodeWithAnnotations<?> node) {
        return JavaSyntax.annotation(node, "Value").flatMap(a -> JavaSyntax.attribute(a, "value"))
                .flatMap(e -> e.isStringLiteralExpr() ? Optional.of(e.asStringLiteralExpr().asString())
                        : Optional.empty());
    }

    /** Ad, çağrıyı saran metot/kurucu parametresi ya da yerel değişken mi (alanı gölgeler). */
    private static boolean isLocal(Node node, String name) {
        Optional<CallableDeclaration> callable = node.findAncestor(CallableDeclaration.class);
        if (callable.isEmpty()) {
            return false;
        }
        NodeList<Parameter> parameters = callable.get().getParameters();
        if (parameters.stream().anyMatch(p -> p.getNameAsString().equals(name))) {
            return true;
        }
        return callable.get().findAll(BlockStmt.class).stream()
                .flatMap(b -> b.findAll(VariableDeclarator.class).stream())
                .anyMatch(v -> v.getNameAsString().equals(name));
    }
}
