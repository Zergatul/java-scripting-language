package com.zergatul.scripting.type;

import com.zergatul.scripting.type.TypeSignature.*;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.TypeVariable;
import java.util.*;

/** Argument constraints for one Java overload. Conversion and bound checks still
 * run on the resulting signature before this candidate can be selected. */
final class JavaMethodInference {

    private enum Relation { LOWER, EXACT, UPPER }

    private final Method method;
    private final Map<TypeVariable<?>, Constraints> constraints = new LinkedHashMap<>();

    private JavaMethodInference(Method method) {
        this.method = method;
    }

    static Map<TypeVariable<?>, TypeSignature> infer(Method method, List<SType> arguments) {
        JavaMethodInference inference = new JavaMethodInference(method);
        var parameters = method.getGenericParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            SType actual = arguments.get(i);
            // Null, lambdas and method groups need a target type. They can be
            // checked once another argument has supplied it.
            if (!actual.isSyntheticType() && actual != SVoidType.instance) {
                inference.collect(TypeSignature.fromJava(parameters[i]),
                        actual instanceof SValueType value ? value.getBoxed() : actual, Relation.LOWER);
            }
        }
        return inference.solve();
    }

    private void collect(TypeSignature formal, SType actual, Relation relation) {
        switch (formal) {
            case Variable variable -> {
                var parameter = variable.parameter();
                if (parameter.getGenericDeclaration().equals(method)) {
                    constraints.computeIfAbsent(parameter, p -> new Constraints()).add(actual, relation);
                }
            }
            case Array array -> {
                if (actual instanceof SArrayType source && !(source.getElementsType() instanceof SValueType)) {
                    collect(array.component(), source.getElementsType(), relation);
                }
            }
            case Parameterized target -> {
                SClassType source = asSupertype(actual, target.rawType());
                if (source != null && source.getSignature() != null) {
                    collectArguments(target, source.context());
                }
            }
            case Concrete ignored -> {}
            case Wildcard ignored -> throw new IllegalStateException("Wildcard outside a type argument");
        }
    }

    private void collectArguments(Parameterized target, JavaTypeContext source) {
        if (target.owner() != null) {
            collectArguments(target.owner(), source);
        }
        var parameters = target.rawType().getTypeParameters();
        for (int i = 0; i < parameters.length; i++) {
            SType actual = source.argument(parameters[i]);
            TypeSignature formal = target.arguments().get(i);
            if (formal instanceof Wildcard wildcard) {
                if (wildcard.lowerBound() == null) {
                    collect(wildcard.upperBound(), JavaTypeContext.upperBound(actual), Relation.LOWER);
                } else {
                    collect(wildcard.lowerBound(), actual.getInputType(), Relation.UPPER);
                }
            } else {
                // List<T> fixes T, while Collection<? extends T> only supplies
                // a lower bound. The final conversion enforces invariance.
                collect(formal, actual, Relation.EXACT);
            }
        }
    }

    private static @Nullable SClassType asSupertype(SType actual, Class<?> target) {
        actual = JavaTypeContext.upperBound(actual);
        if (actual instanceof SDeclaredType || actual instanceof SIntersectionType) {
            SClassType parent = actual.getBaseType() == null ? null : asSupertype(actual.getBaseType(), target);
            if (parent != null) {
                return parent;
            }
            for (SType type : actual.getInterfaces()) {
                SClassType match = asSupertype(type, target);
                if (match != null) {
                    return match;
                }
            }
            return null;
        }
        if (actual instanceof SGenericFunction || actual instanceof SArrayType || !target.isAssignableFrom(actual.getJavaClass())) {
            return null;
        }
        return SClassType.javaView(actual).asSupertype(target);
    }

    private Map<TypeVariable<?>, TypeSignature> solve() {
        // A bound such as U extends Iterable<T> can reveal T even when only
        // U occurs in the arguments. Expand each variable once for F-bounds.
        Set<TypeVariable<?>> expanded = new HashSet<>();
        while (expanded.size() < constraints.size()) {
            for (var parameter : List.copyOf(constraints.keySet())) {
                if (expanded.add(parameter)) {
                    Constraints bounds = constraints.get(parameter);
                    for (var bound : parameter.getBounds()) {
                        if (bound instanceof Class<?> clazz) {
                            if (clazz != Object.class) {
                                bounds.add(SType.fromJavaType(clazz), Relation.UPPER);
                            }
                        } else {
                            collect(TypeSignature.fromJava(bound), bounds.choose(), Relation.LOWER);
                        }
                    }
                }
            }
        }

        Map<TypeVariable<?>, TypeSignature> result = new HashMap<>();
        constraints.forEach((parameter, bounds) -> result.put(parameter, signature(bounds.choose())));
        return result;
    }

    // A projected callable or a raw future may have no recoverable arguments.
    // Preserve its Java class, including when nested inside an array.
    private static TypeSignature signature(SType type) {
        if (type instanceof SArrayType array) {
            return new Array(signature(array.getElementsType()));
        }
        if (type instanceof SFuture future && (future.getSignature() == null || !future.getSignature().isClosed())) {
            return TypeSignature.of(future.javaType());
        }
        if (type instanceof SClassType clazz && clazz.hasProjectedCallableType()) {
            return TypeSignature.of(SClassType.create(clazz.getJavaClass()));
        }
        return TypeSignature.of(type);
    }

    private static class Constraints {
        private final List<SType> lower = new ArrayList<>();
        private final List<SType> upper = new ArrayList<>();
        private @Nullable SType exact;

        void add(SType type, Relation relation) {
            switch (relation) {
                case LOWER -> lower.add(type);
                case UPPER -> upper.add(type);
                case EXACT -> exact = type;
            }
        }

        SType choose() {
            if (exact != null) {
                return exact;
            }
            for (SType candidate : lower) {
                if (lower.stream().allMatch(type -> type.isInstanceOf(candidate))) {
                    return candidate;
                }
            }
            for (SType candidate : upper) {
                if (upper.stream().allMatch(candidate::isInstanceOf) && lower.stream().allMatch(type -> type.isInstanceOf(candidate))) {
                    return candidate;
                }
            }
            return SJavaObject.instance;
        }
    }
}