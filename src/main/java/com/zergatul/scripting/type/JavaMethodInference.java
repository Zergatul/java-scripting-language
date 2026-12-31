package com.zergatul.scripting.type;

import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.type.JavaInvocable.CallbackResolver;
import com.zergatul.scripting.type.JavaInvocable.CallbackReturn;
import com.zergatul.scripting.type.TypeSignature.*;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.util.*;

/** Argument and result constraints for one Java overload. Conversion and bound checks still
 * run on the resulting signature before this candidate can be selected. */
final class JavaMethodInference {

    private enum Relation { LOWER, EXACT, UPPER }

    private final Set<TypeVariable<?>> variables;
    private final Map<TypeVariable<?>, Constraints> constraints = new LinkedHashMap<>();

    private JavaMethodInference(TypeVariable<?>[] variables) {
        this.variables = Set.of(variables);
    }

    record Result(Map<TypeVariable<?>, TypeSignature> bindings, @Nullable TypeSignature openResult, @Nullable TypeSignature deferredResult) {}

    static Result infer(
            Method method, JavaTypeContext owner, List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            CallbackResolver callbackReturns, JavaInvocable.@Nullable ArgumentResolver resolver
    ) {
        return infer(method, method.getTypeParameters(), owner, owner.signature(method.getGenericReturnType()),
                arguments, deferred, expected, callbackReturns, resolver);
    }

    static Result infer(
            Executable executable, TypeVariable<?>[] variables, JavaTypeContext owner, TypeSignature outputType,
            List<SType> arguments, Map<Integer, TypeSignature> deferred, @Nullable SType expected,
            CallbackResolver callbackReturns, JavaInvocable.@Nullable ArgumentResolver resolver
    ) {
        JavaMethodInference inference = new JavaMethodInference(variables);
        Type[] parameters = executable instanceof Method ? executable.getGenericParameterTypes() :
                Arrays.stream(executable.getParameters()).map(p -> p.getParameterizedType()).toArray(Type[]::new);
        List<CallbackTarget> pending = new ArrayList<>();
        List<DeferredCallback> callbacks = new ArrayList<>();
        for (int i = 0; i < parameters.length; i++) {
            SType actual = arguments.get(i);
            if (actual instanceof SMethodGroup || actual instanceof SUnconvertedLambda lambda && lambda.canBeFunction()) {
                CallbackTarget target = callbackTarget(i, owner.signature(parameters[i]), actual);
                if (target != null) {
                    pending.add(target);
                }
            } else if (!actual.isSyntheticType() && actual != SVoidType.instance) {
                inference.collect(TypeSignature.fromJava(parameters[i]),
                        actual instanceof SValueType value ? value.getBoxed() : actual, Relation.LOWER, deferred.get(i));
            }
        }
        if (expected != null && (expected.isSyntheticType() || expected == SVoidType.instance)) {
            expected = null;
        }
        // For diamond creation the destination fixes invariant class slots
        // before the constructor arguments are converted. For example, a
        // List<Object> can be initialized from a Collection<String>.
        if (executable instanceof Constructor<?> && expected != null) {
            inference.collectResult(outputType, signature(expected.getInputType()), Relation.UPPER, true);
        }
        // A supplier can determine the input of another callback, even when
        // the consumer occurs first. Never guess parameter types from a body.
        var bindings = inference.solve(owner);
        if (executable instanceof Method && expected != null) {
            TypeSignature result = outputType.substitute(bindings);
            SType bound = returnBound(result, owner, bindings);
            if (bound != null && bound.isInstanceOf(expected)) {
                // U extends V with V = List<String> already satisfies Collection<String>.
                expected = null;
            } else if (!pending.isEmpty() && result instanceof Parameterized) {
                // An invariant result slot, e.g. R in Optional<R>, is fixed
                // by the destination even when a callback returns a subtype.
                inference.collectResult(result, TypeSignature.asArgument(signature(expected.getInputType())), Relation.UPPER, true);
            }
        }
        TypeSignature targetType = expected == null ? null : TypeSignature.asArgument(signature(expected.getInputType()));
        Set<Integer> nested = resolver == null ? Set.of() : new HashSet<>();
        TypeSignature deferredResult = null;
        TypeSignature openResult = null;
        boolean useFallback = !deferred.isEmpty();
        while (true) {
            int before = pending.size();
            for (Iterator<CallbackTarget> it = pending.iterator(); it.hasNext();) {
                CallbackTarget target = it.next();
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
                var context = owner.withArguments(variables, bindings);
                var type = context.resolve(parameters[target.index]);
                if (type.getCallableType() instanceof SFunctionalInterface function) {
                    List<SType> fallback = new ArrayList<>();
                    for (CallbackReturn result : callbackReturns.resolve(target.index, function, null)) {
                        SType typeReturned = result.type();
                        if (providesEvidence(result)) {
                            SType actual = typeReturned instanceof SValueType value ? value.getBoxed() : typeReturned.capture();
                            inference.collect(output, actual, Relation.LOWER, result.open());
                            if (result.open() != null) {
                                fallback.add(actual);
                            }
                        }
                    }
                    if (!fallback.isEmpty()) {
                        callbacks.add(new DeferredCallback(target.index, function, output, fallback));
                    }
                }
            }
            TypeSignature result = outputType.substitute(bindings);
            if (pending.size() != before) {
                // A direct result target is only an upper bound. Don't let it
                // determine a later callback's input before its producer runs.
                if (targetType != null && result instanceof Variable variable && inference.constraints.containsKey(variable.parameter())) {
                    inference.collectResult(result, targetType, Relation.UPPER, false);
                }
                inference.checkSiblings(callbacks, callbackReturns);
            } else if (!result.isClosed() && targetType != null) {
                // Fill remaining slots to unlock another round of callback inputs.
                if (resolver != null && result instanceof Variable variable && targetType instanceof Parameterized target) {
                    inference.resolveSubtypeArguments(variable, target, resolver, owner, parameters, deferred, nested);
                }
                inference.collectResult(result, targetType, Relation.UPPER, false);
                targetType = null;
            } else {
                // Retain the earliest shape, before any fallback or bound
                // probe. An enclosing call may still specialize those slots.
                if (deferredResult == null && !result.isClosed()) {
                    deferredResult = result;
                }
                boolean resolved = inference.resolveCallbacks(callbacks, callbackReturns, owner, bindings) ||
                        resolver != null && inference.resolveNested(resolver, owner, parameters, bindings, nested, null);
                // For K extends Number, V extends List<K>, try List<Number> only
                // after siblings and callbacks have had a chance to narrow K.
                if (!resolved && callbacks.isEmpty() && resolver != null) {
                    resolved = inference.resolveNested(resolver, owner, parameters, bindings, nested, variables);
                }
                if (resolved) {
                    // A bound can unlock another callback or nested argument.
                    inference.solve(owner).forEach(bindings::putIfAbsent);
                    continue;
                }
                if (!callbacks.isEmpty()) {
                    // A lambda can already produce a usable type, e.g. a
                    // List<String> from a nested collect(). Let the caller
                    // use that type even when another target can refine it.
                    for (DeferredCallback callback : callbacks) {
                        TypeSignature output = callback.output.substitute(bindings);
                        for (SType actual : callback.fallback) {
                            inference.collect(output, actual, Relation.LOWER);
                        }
                    }
                    callbacks.clear();
                } else if (useFallback) {
                    // An open nested call is weak evidence. Prefer concrete
                    // sibling arguments and the outer target over its erasure.
                    // With neither, preserve the original standalone behavior.
                    // TODO: A generic identity call can still lose the collector's input.
                    // On Stream<String>, collect(id(Collectors::toCollection(() => new ArrayList<>())))
                    // infers ArrayList<Object> instead of ArrayList<String>.
                    if (openResult == null && !result.isClosed()) {
                        openResult = result;
                    }
                    for (int i : deferred.keySet()) {
                        SType actual = arguments.get(i);
                        if (!nested.contains(i) && !actual.isSyntheticType() && actual != SVoidType.instance) {
                            inference.collect(owner.signature(parameters[i]).substitute(bindings), actual, Relation.LOWER);
                        }
                    }
                    useFallback = false;
                } else {
                    // Keep all slots that depended on erasure open, even
                    // when some other variable still has no binding at all.
                    if (openResult == null && !result.isClosed()) {
                        openResult = result;
                    }
                    return new Result(bindings, openResult, deferredResult);
                }
            }
            inference.solve(owner).forEach(bindings::putIfAbsent);
        }
    }

    private static boolean providesEvidence(CallbackReturn result) {
        return !result.type().isSyntheticType() && result.type() != SVoidType.instance;
    }

    private record DeferredCallback(int index, SFunctionalInterface function, TypeSignature output, List<SType> fallback) {}

    // An empty List can be targeted as List<String>, but not as ArrayList<String>.
    // If a concrete sibling is too narrow, include the original return types
    // in the common type before fixing the variable for later callbacks.
    private void checkSiblings(List<DeferredCallback> callbacks, CallbackResolver resolver) {
        for (var callback : callbacks) {
            if (callback.output instanceof Variable variable) {
                Constraints bounds = constraints.get(variable.parameter());
                if (bounds == null || bounds.exact != null || bounds.lower.isEmpty()) {
                    continue;
                }
                SType candidate = bounds.choose();
                if (callback.fallback.stream().anyMatch(t -> !t.isInstanceOf(candidate)) &&
                        resolver.resolve(callback.index, callback.function, candidate).isEmpty()) {
                    var wider = bounds.upper.stream()
                            .filter(candidate::isInstanceOf)
                            .filter(t -> !resolver.resolve(callback.index, callback.function, t).isEmpty())
                            .findFirst();
                    if (wider.isPresent()) {
                        bounds.add(wider.get(), Relation.LOWER);
                    } else {
                        callback.fallback.forEach(t -> bounds.add(t, Relation.LOWER));
                    }
                }
            }
        }
    }

    // For C extends Collection<T>, a known T can type new ArrayList<>()
    // inside a supplier. Keep the concrete ArrayList<T> as the evidence for C.
    private boolean resolveCallbacks(
            List<DeferredCallback> callbacks, CallbackResolver resolver, JavaTypeContext owner,
            Map<TypeVariable<?>, TypeSignature> bindings
    ) {
        boolean progress = false;
        for (var it = callbacks.iterator(); it.hasNext();) {
            var callback = it.next();
            TypeSignature output = callback.output.substitute(bindings);
            if (output.isClosed()) {
                it.remove();
                continue;
            }
            SType bound = returnBound(output, owner, bindings);
            if (bound == null) {
                continue;
            }
            var results = resolver.resolve(callback.index, callback.function, bound).stream()
                    .filter(JavaMethodInference::providesEvidence).toList();
            if (results.isEmpty() || results.stream().anyMatch(r -> r.open() != null || !r.type().isInstanceOf(bound))) {
                continue;
            }
            it.remove();
            for (var result : results) {
                collect(output, result.type().capture(), Relation.LOWER);
            }
            progress = true;
        }
        return progress;
    }

    private static @Nullable SType returnBound(
            TypeSignature output, JavaTypeContext owner, Map<TypeVariable<?>, TypeSignature> bindings
    ) {
        if (output instanceof Variable variable) {
            var upper = owner.signature(variable.parameter().getBounds()[0]).substitute(bindings);
            if (upper.isClosed() && !upper.equals(TypeSignature.of(SJavaObject.instance))) {
                return JavaTypeContext.project(upper);
            }
        }
        return null;
    }

    // identity(new ArrayList<>()) can retain ArrayList<String> under a
    // Collection<String> target. Retrying equal raw types can prematurely
    // fix wildcard slots, e.g. the inputs of a nested Function.
    private void resolveSubtypeArguments(
            Variable result, Parameterized target, JavaInvocable.ArgumentResolver resolver, JavaTypeContext owner,
            Type[] parameters, Map<Integer, TypeSignature> deferred, Set<Integer> nested
    ) {
        for (int i : deferred.keySet()) {
            if (deferred.get(i) instanceof Parameterized arg && arg.rawType() != target.rawType() &&
                    target.rawType().isAssignableFrom(arg.rawType()) && owner.signature(parameters[i]).equals(result)) {
                SType actual = resolver.resolve(i, target.toType());
                if (actual != null) {
                    nested.add(i);
                    collect(result, actual, Relation.LOWER);
                }
            }
        }
    }

    // Stream<String>.collect accepts Collector<? super String, A, R>.
    // Supply the known input to groupingBy without fixing A or R to Object.
    // The concrete collector then supplies both missing arguments.
    private boolean resolveNested(
            JavaInvocable.ArgumentResolver resolver, JavaTypeContext owner, Type[] parameters,
            Map<TypeVariable<?>, TypeSignature> bindings, Set<Integer> nested, TypeVariable<?> @Nullable [] defaults
    ) {
        int before = nested.size();
        for (int i = 0; i < parameters.length; i++) {
            if (nested.contains(i)) {
                continue;
            }
            TypeSignature type = owner.signature(parameters[i]).substitute(bindings);
            // A plain class bound has no generic slots to resolve. Retrying
            // it can introduce an unrelated overload for an untyped argument.
            SType target = switch (type) {
                case Parameterized p when defaults == null -> partialTarget(p);
                case Variable v when defaults == null && !(v.parameter().getBounds()[0] instanceof Class<?>) ->
                        returnBound(type, owner, bindings);
                case Variable v when defaults != null && v.parameter().getBounds()[0] instanceof ParameterizedType upper ->
                        owner.withArguments(defaults, bindings).resolve(upper);
                default -> null;
            };
            if (target == null) {
                continue;
            }
            SType actual = resolver.resolve(i, target);
            if (actual != null) {
                nested.add(i);
                collect(type, actual, Relation.LOWER);
            }
        }
        return nested.size() != before;
    }

    private static @Nullable SType partialTarget(Parameterized type) {
        if (type.isClosed() || type.owner() != null && !type.owner().isClosed()) {
            return null;
        }
        var unknown = new Wildcard(TypeSignature.of(SJavaObject.instance), null);
        var args = type.arguments().stream().map(arg -> arg.isClosed() ? arg : unknown).toList();
        if (args.stream().allMatch(unknown::equals)) {
            return null;
        }
        return new Parameterized(type.rawType(), type.owner(), args).toType();
    }

    private record CallbackTarget(int index, List<TypeSignature> inputs, TypeSignature output) {
        boolean ready(Map<TypeVariable<?>, TypeSignature> bindings) {
            return inputs.stream().allMatch(input -> input.substitute(bindings).isClosed());
        }
    }

    // Preserve method variables in the SAM signature until the callback result
    // is known. Projecting Function<? super T, ? extends R> here would erase R.
    private static @Nullable CallbackTarget callbackTarget(int index, TypeSignature formal, SType actual) {
        if (!(formal instanceof Parameterized type) || !InterfaceHelper.isFuncInterface(type.rawType())) {
            return null;
        }
        Method sam = InterfaceHelper.getFuncInterfaceMethod(type.rawType());
        if (sam.getReturnType() == void.class ||
                actual instanceof SUnconvertedLambda lambda && sam.getParameterCount() != lambda.getParametersCount()) {
            return null;
        }

        // A subinterface can reorder or wrap the SAM's type arguments.
        Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>(type.bindings());
        bindings.replaceAll((key, value) -> value instanceof Wildcard wildcard ?
                (wildcard.lowerBound() == null ? wildcard.upperBound() : wildcard.lowerBound()) : value);
        if (!TypeSignature.projectTo(type.rawType(), sam.getDeclaringClass(), bindings)) {
            return null;
        }
        TypeSignature output = TypeSignature.fromJava(sam.getGenericReturnType()).substitute(bindings);
        if (output.isClosed()) {
            return null;
        }
        var inputs = Arrays.stream(sam.getGenericParameterTypes())
                .map(t -> TypeSignature.fromJava(t).substitute(bindings))
                .toList();
        return new CallbackTarget(index, inputs, output);
    }

    // Results flow in the opposite direction from arguments. For example,
    // match ArrayList<T> against Collection<string> by projecting the return
    // declaration to Collection<T> while its method variables are still open.
    private void collectResult(TypeSignature result, TypeSignature target, Relation relation, boolean exactOnly) {
        if (result.isClosed()) {
            return;
        }
        if (target instanceof Wildcard wildcard) {
            // A wildcard bounds the solution but must not preempt evidence
            // from a constructor callback or an open nested argument.
            if (exactOnly) {
                return;
            }
            if (wildcard.lowerBound() != null) {
                collectResult(result, wildcard.lowerBound(), Relation.LOWER, exactOnly);
            } else if (!wildcard.isUnbounded()) {
                collectResult(result, wildcard.upperBound(), Relation.UPPER, exactOnly);
            }
            return;
        }
        if (result instanceof Wildcard wildcard) {
            if (relation == Relation.UPPER) {
                collectResult(wildcard.upperBound(), target, relation, exactOnly);
            } else if (relation == Relation.LOWER && wildcard.lowerBound() != null) {
                collectResult(wildcard.lowerBound(), target, relation, exactOnly);
            }
            return;
        }
        // A lower wildcard bound flows towards the result just like an
        // argument, e.g. Box<List<T>> against Box<? super ArrayList<String>>.
        if (relation == Relation.LOWER) {
            collect(result, target.toType(), relation);
            return;
        }
        if (result instanceof Variable variable && variables.contains(variable.parameter())) {
            SType type = target.toType();
            if (relation == Relation.UPPER && JavaTypeContext.project(variable).isInstanceOf(type)) {
                return;
            }
            collect(variable, type, relation);
        } else if (result instanceof Array array && target instanceof Array expected &&
                !(expected.component() instanceof Concrete c && c.type() instanceof SValueType)) {
            collectResult(array.component(), expected.component(), relation, exactOnly);
        } else if (result instanceof Parameterized type && target instanceof Parameterized expected) {
            Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>(type.bindings());
            if (type.rawType() != expected.rawType() && (relation != Relation.UPPER ||
                    !expected.rawType().isAssignableFrom(type.rawType()) ||
                    !TypeSignature.projectTo(type.rawType(), expected.rawType(), bindings))) {
                return;
            }
            expected.bindings().forEach((parameter, argument) -> {
                TypeSignature formal = bindings.get(parameter);
                if (formal != null) {
                    collectResult(formal, argument, Relation.EXACT, exactOnly);
                }
            });
        }
    }

    private void collect(TypeSignature formal, SType actual, Relation relation) {
        collect(formal, actual, relation, null);
    }

    // Keep the closed parts of a nested result as evidence. For example
    // Collector<T, ?, Long> supplies Long even while T needs a target.
    private void collect(TypeSignature formal, SType actual, Relation relation, @Nullable TypeSignature open) {
        if (open != null && !open.isClosed()) {
            if (formal instanceof Parameterized target && open instanceof Parameterized partial &&
                    target.rawType() == partial.rawType()) {
                SClassType source = asSupertype(actual, target.rawType());
                if (source != null && source.getSignature() != null) {
                    collectArguments(target, source.context(), partial);
                }
            } else if (formal instanceof Array array && open instanceof Array partial && actual instanceof SArrayType source) {
                collect(array.component(), source.getElementsType(), relation, partial.component());
            }
            return;
        }
        switch (formal) {
            case Variable variable -> {
                var parameter = variable.parameter();
                if (variables.contains(parameter)) {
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
                    collectArguments(target, source.context(), null);
                }
            }
            case Concrete ignored -> {}
            case Wildcard ignored -> throw new IllegalStateException("Wildcard outside a type argument");
        }
    }

    private void collectArguments(Parameterized target, JavaTypeContext source, @Nullable Parameterized partial) {
        if (target.owner() != null) {
            collectArguments(target.owner(), source, partial == null ? null : partial.owner());
        }
        var parameters = target.rawType().getTypeParameters();
        for (int i = 0; i < parameters.length; i++) {
            TypeSignature open = partial == null ? null : partial.arguments().get(i);
            SType actual = source.argument(parameters[i]);
            TypeSignature formal = target.arguments().get(i);
            if (formal instanceof Wildcard wildcard) {
                if (wildcard.lowerBound() == null) {
                    collect(wildcard.upperBound(), JavaTypeContext.upperBound(actual), Relation.LOWER, open);
                } else {
                    collect(wildcard.lowerBound(), actual.getInputType(), Relation.UPPER, open);
                }
            } else {
                // List<T> fixes T, while Collection<? extends T> only supplies
                // a lower bound. The final conversion enforces invariance.
                collect(formal, actual, Relation.EXACT, open);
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

    private Map<TypeVariable<?>, TypeSignature> solve(JavaTypeContext owner) {
        // A bound such as U extends Iterable<T> can reveal T even when only
        // U occurs in the arguments. Expand each variable once for F-bounds.
        Set<TypeVariable<?>> expanded = new HashSet<>();
        while (expanded.size() < constraints.size()) {
            for (var parameter : List.copyOf(constraints.keySet())) {
                if (expanded.add(parameter)) {
                    Constraints bounds = constraints.get(parameter);
                    for (var bound : parameter.getBounds()) {
                        if (bound == Object.class) {
                            continue;
                        }
                        // For U extends T, a fixed T is also a possible common
                        // type for U's arguments (e.g. Integer and Long). T can
                        // come from the owner or an invariant diamond target.
                        TypeSignature signature = owner.signature(bound);
                        SType upper = fixedUpperBound(signature, owner);
                        if (upper != null) {
                            bounds.add(upper, Relation.UPPER);
                        }
                        if (!signature.isClosed()) {
                            collect(signature, bounds.choose(), Relation.LOWER);
                        }
                    }
                }
            }
        }

        Map<TypeVariable<?>, TypeSignature> result = new HashMap<>();
        constraints.forEach((parameter, bounds) -> result.put(parameter, signature(bounds.choose())));
        return result;
    }

    private @Nullable SType fixedUpperBound(TypeSignature signature, JavaTypeContext owner) {
        // Follow U extends V extends T before propagating U's lower bound
        // to V. Stop at a parameterized bound, including a recursive one.
        for (int i = 0; i < variables.size() && signature instanceof Variable variable; i++) {
            Constraints target = constraints.get(variable.parameter());
            if (target != null && target.exact != null) {
                return target.exact;
            }
            signature = owner.signature(variable.parameter().getBounds()[0]);
        }
        return signature.isClosed() ? JavaTypeContext.project(signature) : null;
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
            // TODO: We only try supplied bounds. A toCollection supplier returning
            // ArrayList or LinkedList on different paths can fall back to Object and
            // fail with B104 even though both implement List.
            return SJavaObject.instance;
        }
    }
}