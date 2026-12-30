package com.zergatul.scripting.type;

import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.type.TypeSignature.*;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.TypeVariable;
import java.util.*;
import java.util.function.BiFunction;

/** Argument constraints for one Java overload. Conversion and bound checks still
 * run on the resulting signature before this candidate can be selected. */
final class JavaMethodInference {

    private enum Relation { LOWER, EXACT, UPPER }

    private final Method method;
    private final Map<TypeVariable<?>, Constraints> constraints = new LinkedHashMap<>();

    private JavaMethodInference(Method method) {
        this.method = method;
    }

    static Map<TypeVariable<?>, TypeSignature> infer(
            Method method, JavaTypeContext owner, List<SType> arguments,
            BiFunction<Integer, SFunctionalInterface, List<SType>> lambdaReturns
    ) {
        JavaMethodInference inference = new JavaMethodInference(method);
        var parameters = method.getGenericParameterTypes();
        List<LambdaTarget> pending = new ArrayList<>();
        for (int i = 0; i < parameters.length; i++) {
            SType actual = arguments.get(i);
            if (actual instanceof SUnconvertedLambda lambda && lambda.canBeFunction()) {
                LambdaTarget target = lambdaTarget(i, owner.signature(parameters[i]), lambda);
                if (target != null) {
                    pending.add(target);
                }
            } else if (!actual.isSyntheticType() && actual != SVoidType.instance) {
                inference.collect(TypeSignature.fromJava(parameters[i]),
                        actual instanceof SValueType value ? value.getBoxed() : actual, Relation.LOWER);
            }
        }
        // A supplier can determine the input of another callback, even when
        // the consumer occurs first. Never guess parameter types from a body.
        var bindings = inference.solve();
        while (!pending.isEmpty()) {
            int before = pending.size();
            for (Iterator<LambdaTarget> it = pending.iterator(); it.hasNext();) {
                LambdaTarget target = it.next();
                if (!target.ready(bindings)) {
                    continue;
                }
                it.remove();
                // Arguments and earlier callbacks have already fixed these
                // variables. Convert returns to them instead of widening them.
                TypeSignature output = target.output.substitute(bindings);
                if (output.isClosed()) {
                    continue;
                }
                var context = owner.forMethod(method, bindings);
                var type = context.resolve(parameters[target.index]);
                if (type.getCallableType() instanceof SFunctionalInterface function) {
                    for (SType result : lambdaReturns.apply(target.index, function)) {
                        if (!result.isSyntheticType() && result != SVoidType.instance) {
                            inference.collect(output, result instanceof SValueType value ?
                                    value.getBoxed() : result.capture(), Relation.LOWER);
                        }
                    }
                }
            }
            if (pending.size() == before) {
                break;
            }
            inference.solve().forEach(bindings::putIfAbsent);
        }
        return bindings;
    }

    private record LambdaTarget(int index, List<TypeSignature> inputs, TypeSignature output) {
        boolean ready(Map<TypeVariable<?>, TypeSignature> bindings) {
            return inputs.stream().allMatch(input -> input.substitute(bindings).isClosed());
        }
    }

    // Preserve method variables in the SAM signature until the lambda result
    // is known. Projecting Function<? super T, ? extends R> here would erase R.
    private static @Nullable LambdaTarget lambdaTarget(int index, TypeSignature formal, SUnconvertedLambda lambda) {
        if (!(formal instanceof Parameterized type) || !InterfaceHelper.isFuncInterface(type.rawType())) {
            return null;
        }
        Method sam = InterfaceHelper.getFuncInterfaceMethod(type.rawType());
        if (sam.getParameterCount() != lambda.getParametersCount() || sam.getReturnType() == void.class) {
            return null;
        }

        // A subinterface can reorder or wrap the SAM's type arguments.
        Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>(type.bindings());
        bindings.replaceAll((key, value) -> value instanceof Wildcard wildcard ?
                (wildcard.lowerBound() == null ? wildcard.upperBound() : wildcard.lowerBound()) : value);
        while (type.rawType() != sam.getDeclaringClass()) {
            Class<?>[] parents = type.rawType().getInterfaces();
            int i = 0;
            while (!sam.getDeclaringClass().isAssignableFrom(parents[i])) {
                i++;
            }
            if (!(TypeSignature.fromJava(type.rawType().getGenericInterfaces()[i]).substitute(bindings) instanceof Parameterized parent)) {
                return null;
            }
            type = parent;
            bindings.putAll(parent.bindings());
        }
        TypeSignature output = TypeSignature.fromJava(sam.getGenericReturnType()).substitute(bindings);
        if (output.isClosed()) {
            return null;
        }
        var inputs = Arrays.stream(sam.getGenericParameterTypes())
                .map(t -> TypeSignature.fromJava(t).substitute(bindings))
                .toList();
        return new LambdaTarget(index, inputs, output);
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