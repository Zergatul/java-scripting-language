package com.zergatul.scripting.type;

import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.Lazy;
import com.zergatul.scripting.type.TypeSignature.*;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.objectweb.asm.Opcodes.CHECKCAST;

/** Resolves reflected declarations in the context of their declaring Java type. */
final class JavaTypeContext {

    static final JavaTypeContext EMPTY = new JavaTypeContext(null);

    private final @Nullable Parameterized signature;

    private final Map<TypeVariable<?>, TypeSignature> bindings;
    private final boolean hasCaptures;

    private JavaTypeContext(@Nullable Parameterized signature) {
        this.signature = signature;
        Map<TypeVariable<?>, TypeSignature> arguments = signature == null ? Map.of() : signature.bindings();
        hasCaptures = arguments.values().stream().anyMatch(Wildcard.class::isInstance);
        if (hasCaptures) {
            bindings = new HashMap<>(arguments);
            bindings.replaceAll((variable, argument) -> argument instanceof Wildcard wildcard ?
                    TypeSignature.of(new CapturedType(variable, wildcard, bindings)) : argument);
        } else {
            bindings = arguments;
        }
    }

    private JavaTypeContext(JavaTypeContext owner, TypeVariable<?>[] parameters, Map<TypeVariable<?>, TypeSignature> arguments) {
        // Method variables are keyed by declaration, even when they shadow a
        // class variable with the same name. Preserve the receiver's captures.
        signature = owner.signature;
        hasCaptures = owner.hasCaptures;
        bindings = new HashMap<>(owner.bindings);
        bindings.putAll(arguments);

        // A partially inferred call must use the same fallback in parameters
        // and results. A raw List<V> must not escape as a typed Map<K, List<V>>.
        if (arguments.size() < parameters.length) {
            completeBounds(parameters);
        }
    }

    private void completeBounds(TypeVariable<?>[] parameters) {
        // Resolve dependent bounds (V extends K) before capturing recursive ones.
        int previous;
        do {
            previous = bindings.size();
            for (var parameter : parameters) {
                if (!bindings.containsKey(parameter)) {
                    Type[] bounds = parameter.getBounds();
                    TypeSignature first = signature(bounds[0]);
                    if (first.isClosed()) {
                        // Substitute the tentative default into recursive bounds as
                        // well. If it can't satisfy the intersection, capture it below.
                        bindings.put(parameter, first);
                        for (int i = 1; i < bounds.length; i++) {
                            TypeSignature other = signature(bounds[i]);
                            if (!other.isClosed() || !first.toType().isInstanceOf(project(other))) {
                                bindings.remove(parameter);
                                break;
                            }
                        }
                    }
                }
            }
        } while (previous != bindings.size());
        // A raw Comparable cannot satisfy V extends Comparable<V>. Keep an
        // unknown V with its recursive bound. Its identity is shared by all
        // occurrences, and callers cannot write arbitrary Comparables to it.
        for (var parameter : parameters) {
            bindings.computeIfAbsent(parameter, p -> TypeSignature.of(new CapturedType(
                    p, new Wildcard(TypeSignature.of(SJavaObject.instance), null), bindings)));
        }
    }

    JavaTypeContext withArguments(TypeVariable<?>[] parameters, Map<TypeVariable<?>, TypeSignature> arguments) {
        return new JavaTypeContext(this, parameters, arguments);
    }

    JavaInvocable.@Nullable BoundViolation checkTypeArguments(TypeVariable<?>[] parameters) {
        for (int i = 0; i < parameters.length; i++) {
            SType argument = argument(parameters[i]);
            for (var constraint : parameters[i].getBounds()) {
                if (constraint == Object.class) {
                    continue;
                }
                SType bound = resolve(constraint);
                if (!argument.isInstanceOf(bound)) {
                    return new JavaInvocable.BoundViolation(i, parameters[i].getName(), argument, bound);
                }
            }
        }
        return null;
    }

    static JavaTypeContext of(Parameterized signature) {
        return new JavaTypeContext(signature);
    }

    boolean hasCaptures() {
        return hasCaptures;
    }

    SType argument(TypeVariable<?> parameter) {
        return bindings.get(parameter).toType();
    }

    // Ground only wildcards introduced by the lambda target. Do this before
    // following inherited SAM declarations so nested occurrences also use the
    // chosen type. Captures propagated from the receiver remain opaque.
    Parameterized ground() {
        // An erased SAM still has a bounded signature in its member context.
        Parameterized target = Objects.requireNonNull(signature);
        var parameters = target.rawType().getTypeParameters();
        List<TypeSignature> arguments = new ArrayList<>(target.arguments());
        for (int i = 0; i < parameters.length; i++) {
            if (arguments.get(i) instanceof Wildcard wildcard) {
                if (wildcard.lowerBound() != null) {
                    arguments.set(i, wildcard.lowerBound());
                } else {
                    SType upper = ((CapturedType) argument(parameters[i])).upper.value();
                    arguments.set(i, TypeSignature.of(upper));
                }
            }
        }
        return new Parameterized(target.rawType(), target.owner(), arguments);
    }

    // A capture belongs to one expression. A let variable needs a stable
    // wildcard type so a later evaluation can be assigned to it again.
    static SType infer(SType type) {
        return infer(type, new HashSet<>());
    }

    private static SType infer(SType type, Set<CapturedType> expanding) {
        if (type instanceof SIntersectionType intersection) {
            return intersection.mapBounds(bound -> infer(bound, expanding));
        }
        Parameterized signature = switch (type) {
            case SClassType clazz -> clazz.getSignature();
            case SCustomType custom -> custom.javaType().getSignature();
            case SFuture future -> future.getSignature();
            default -> null;
        };
        if (signature == null) {
            return type;
        }
        Parameterized inferred = infer(signature, expanding);
        if (inferred == signature) {
            return type;
        }
        return type instanceof SClassType ? inferred.toType() : project(inferred);
    }

    private static Parameterized infer(Parameterized type, Set<CapturedType> expanding) {
        List<TypeSignature> arguments = null;
        for (int i = 0; i < type.arguments().size(); i++) {
            TypeSignature argument = type.arguments().get(i);
            TypeSignature inferred = argument;
            if (argument instanceof Concrete c && c.type() instanceof CapturedType capture) {
                if (capture.lower != null || !expanding.add(capture)) {
                    inferred = capture.wildcard;
                } else {
                    inferred = new Wildcard(TypeSignature.of(infer(upperBound(capture), expanding)), null);
                    expanding.remove(capture);
                }
            } else if (argument instanceof Concrete c && c.type() instanceof SIntersectionType intersection) {
                // A recursive bound such as Number & Comparable<CAP> also
                // carries an expression-local capture inside the intersection.
                SType projected = infer(intersection, expanding);
                if (!projected.equals(intersection)) {
                    inferred = new Wildcard(TypeSignature.of(projected), null);
                }
            } else if (argument instanceof Parameterized nested) {
                Parameterized projected = infer(nested, expanding);
                if (projected != nested) {
                    // List<List<CAP>> cannot safely be widened to List<List<?>>.
                    inferred = new Wildcard(projected, null);
                }
            }
            if (argument != inferred) {
                if (arguments == null) {
                    arguments = new ArrayList<>(type.arguments());
                }
                arguments.set(i, inferred);
            }
        }
        return arguments == null ? type : new Parameterized(type.rawType(), type.owner(), arguments);
    }

    // Walk the Java hierarchy even when the script normally projects the parent
    // to a built-in type such as Future or a registered custom type.
    SClassType parent(Class<?> raw, Type generic) {
        if (generic instanceof ParameterizedType) {
            TypeSignature signature = TypeSignature.fromJava(generic).substitute(bindings);
            if (signature.isClosed()) {
                return (SClassType) signature.toType();
            }
        }
        return SClassType.create(raw);
    }

    TypeSignature signature(Type type) {
        return substitute(TypeSignature.fromJava(type));
    }

    TypeSignature substitute(TypeSignature signature) {
        return signature.substitute(bindings);
    }

    SType resolve(Type type) {
        if (type instanceof Class<?> clazz) {
            return SType.fromJavaType(clazz);
        }
        return project(bindings.isEmpty() ? TypeSignature.fromJava(type) : signature(type));
    }

    // Reading a captured value exposes its upper bound. Writes and method
    // arguments must still be checked against the original capture.
    SType read(Type type, Class<?> erased) {
        return read(resolve(type), erased);
    }

    static SType read(SType type, Class<?> erased) {
        SType result = upperBound(type);
        // A CHECKCAST to a non-public class from generated code would fail
        // even for a public member such as List<PackagePrivate>.get().
        SType component = result;
        while (component instanceof SArrayType || component instanceof SIntersectionType) {
            component = upperBound(component instanceof SArrayType array ? array.getElementsType() : component.getBaseType());
        }
        if (!erased.isPrimitive() && result != SVoidType.instance &&
                !(component instanceof SDeclaredType || component instanceof SGenericFunction)) {
            Class<?> clazz = component.getJavaClass();
            if (result.getJavaClass() != erased && (!Modifier.isPublic(clazz.getModifiers()) ||
                    clazz.getModule().isNamed() && !clazz.getModule().isExported(clazz.getPackageName()))) {
                return SType.fromJavaType(erased);
            }
        }
        return result;
    }

    static SType project(TypeSignature signature) {
        // Unbound parameters of raw classes and generic methods retain their
        // erased types when no type arguments are supplied or inferred.
        return switch (signature) {
            case Variable variable -> SType.fromJavaType(SType.eraseTypeVariableBound(variable.parameter()));
            case Wildcard wildcard -> project(wildcard.upperBound());
            case TypeSignature.Array array -> new SArrayType(project(array.component()));
            case Parameterized type when type.rawType() == CompletableFuture.class -> {
                SType result = read(project(type.arguments().getFirst()), Object.class);
                yield new SFuture(type, result instanceof SClassType clazz && clazz.getJavaClass() == Void.class ?
                        SVoidType.instance : result);
            }
            case Parameterized type when !type.isClosed() -> {
                // Keep known arguments when only part of a signature is open.
                Parameterized bounded = (Parameterized) type.substitute(v ->
                        TypeSignature.fromJava(SType.eraseTypeVariableBound(v.parameter())));
                if (type.arguments().stream().anyMatch(TypeSignature::isClosed)) {
                    yield project(bounded);
                }
                // Resolve callable members on demand. A generic SAM may return
                // another instantiation of itself with a fresh method variable.
                yield InterfaceHelper.isFuncInterface(type.rawType()) ?
                        new SClassType(bounded, true) : SClassType.create(type.rawType());
            }
            case Parameterized type when type.rawType().isAnnotationPresent(CustomType.class) ->
                    new SCustomType(new SClassType(type));
            default -> signature.toType();
        };
    }

    List<MethodParameter> parameters(Executable executable) {
        // Parameter.getParameterizedType accounts for implicit constructor parameters.
        return Arrays.stream(executable.getParameters())
                .map(p -> new MethodParameter(p.getName(), resolve(p.getParameterizedType())))
                .toList();
    }

    static void castResult(MethodVisitor visitor, Class<?> erased, SType result) {
        if (!erased.isPrimitive() && result != SVoidType.instance && !erased.descriptorString().equals(result.getDescriptor())) {
            visitor.visitTypeInsn(CHECKCAST, result.getInternalName());
        }
    }

    static SType upperBound(SType type) {
        while (type instanceof CapturedType captured) {
            type = captured.upper.value();
        }
        return type;
    }

    // Install all captures before resolving any bounds. A bound can depend on
    // another parameter or on the capture itself, e.g. T extends Comparable<T>.
    static final class CapturedType extends SReferenceType {
        private final Wildcard wildcard;
        private final Lazy<SType> upper;
        private final @Nullable SType lower;

        CapturedType(TypeVariable<?> parameter, Wildcard wildcard, Map<TypeVariable<?>, TypeSignature> bindings) {
            this.wildcard = wildcard;
            this.lower = wildcard.lowerBound() == null ? null : project(wildcard.lowerBound());
            this.upper = new Lazy<>(() -> {
                List<SType> bounds = new ArrayList<>();
                for (Type bound : parameter.getBounds()) {
                    if (bound != Object.class) {
                        bounds.add(project(TypeSignature.fromJava(bound).substitute(bindings)));
                    }
                }
                SType explicit = project(wildcard.upperBound());
                if (bounds.isEmpty() || explicit != SJavaObject.instance) {
                    bounds.add(explicit);
                }
                return SIntersectionType.of(bounds, this);
            });
        }

        @Nullable TypeSignature exactArgument() {
            // For T extends Number, a capture of ? super Number can only be Number.
            return lower != null && lower.equals(upper.value()) ? wildcard.lowerBound() : null;
        }

        @Override
        public SType getInputType() {
            // The lower bound can itself be captured. Keep an extends-only
            // capture opaque so that only null can be written to it.
            return lower == null ? this : lower.getInputType();
        }

        @Override
        public Class<?> getJavaClass() {
            return upper.value().getJavaClass();
        }

        @Override
        public SType getBaseType() {
            return upper.value();
        }

        @Override
        public boolean isAssignableFrom(SType other) {
            return this == other || lower != null && other.isInstanceOf(lower);
        }

        @Override
        public boolean isInstanceOf(SType other) {
            return this == other || upper.value().isInstanceOf(other);
        }

        @Override
        public String toString() {
            return wildcard.toString();
        }
    }
}