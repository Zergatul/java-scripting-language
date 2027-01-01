package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A type as it occurs in a generic declaration. Unlike SType, it can contain
 * unbound variables and wildcards and does not need a JVM representation.
 */
public sealed interface TypeSignature {

    static TypeSignature fromJava(Type type) {
        return switch (type) {
            case Class<?> clazz when clazz.isArray() -> new Array(fromJava(clazz.getComponentType()));
            // Keep the actual reference type here. The legacy interop projections
            // to void and Future<void> would lose the identity of these classes.
            case Class<?> clazz when clazz == Void.class || clazz == CompletableFuture.class ->
                    new Concrete(SClassType.create(clazz));
            case Class<?> clazz -> new Concrete(SType.fromJavaType(clazz));
            case TypeVariable<?> variable -> new Variable(variable);
            case GenericArrayType array -> new Array(fromJava(array.getGenericComponentType()));
            case ParameterizedType parameterized -> new Parameterized(
                    (Class<?>) parameterized.getRawType(),
                    parameterized.getOwnerType() instanceof ParameterizedType owner ? (Parameterized) fromJava(owner) : null,
                    Arrays.stream(parameterized.getActualTypeArguments()).map(TypeSignature::fromJava).toList());
            case WildcardType wildcard -> new Wildcard(
                    fromJava(wildcard.getUpperBounds()[0]),
                    wildcard.getLowerBounds().length == 0 ? null : fromJava(wildcard.getLowerBounds()[0]));
            default -> throw new IllegalArgumentException("Unsupported Java type: " + type);
        };
    }

    static TypeSignature of(SType type) {
        return switch (type) {
            case SArrayType array -> new Array(of(array.getElementsType()));
            case SClassType clazz when clazz.getSignature() != null -> clazz.getSignature();
            case SFuture future when future.getSignature() != null -> future.getSignature();
            case SCustomType custom when custom.javaType().getSignature() != null -> custom.javaType().getSignature();
            default -> new Concrete(type);
        };
    }

    // Only a direct Java type argument is boxed. In particular, int[] stays int[].
    static TypeSignature asArgument(TypeSignature signature) {
        if (signature instanceof Concrete concrete) {
            if (concrete.type instanceof SValueType value) {
                return new Concrete(value.getBoxed());
            }
            if (concrete.type == SVoidType.instance) {
                throw new IllegalArgumentException("void cannot be a type argument.");
            }
        }
        return signature;
    }

    /**
     * Simultaneous substitution. Walk the whole declaration, but do not substitute
     * inside a replacement again (e.g. Node<T> used as the argument of Node).
     * Unbound method variables survive substitution of the declaring class.
     */
    default TypeSignature substitute(Map<TypeVariable<?>, TypeSignature> bindings) {
        return substitute(variable -> bindings.getOrDefault(variable.parameter, variable));
    }

    default TypeSignature substitute(Function<Variable, TypeSignature> replace) {
        return switch (this) {
            case Concrete concrete -> concrete;
            case Variable variable -> {
                TypeSignature replacement = replace.apply(variable);
                if (replacement instanceof Wildcard) {
                    throw new IllegalArgumentException("Wildcard requires capture before substitution.");
                }
                yield asArgument(replacement);
            }
            case Array array -> new Array(array.component.substitute(replace));
            case Parameterized type -> new Parameterized(
                    type.rawType,
                    type.owner == null ? null : (Parameterized) type.owner.substitute(replace),
                    type.arguments.stream().map(a -> a.substitute(replace)).toList());
            case Wildcard wildcard -> new Wildcard(
                    wildcard.upperBound.substitute(replace),
                    wildcard.lowerBound == null ? null : wildcard.lowerBound.substitute(replace));
        };
    }

    // Compare inherited declarations using one distinct capture per owner
    // variable. Bounds can reference any of the other captures, or themselves.
    static Map<TypeVariable<?>, TypeSignature> captureParameters(Class<?> owner) {
        Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>();
        var wildcard = new Wildcard(of(SJavaObject.instance), null);
        for (var parameter : owner.getTypeParameters()) {
            bindings.put(parameter, of(new JavaTypeContext.CapturedType(parameter, wildcard, bindings)));
        }
        return bindings;
    }

    // Carry open type arguments along the inheritance path to a declaration.
    static boolean projectTo(Class<?> source, Class<?> target, Map<TypeVariable<?>, TypeSignature> bindings) {
        while (source != target) {
            if (bindings.values().stream().anyMatch(Wildcard.class::isInstance)) {
                return false;
            }
            var parent = source.getGenericSuperclass();
            Class<?>[] interfaces = source.getInterfaces();
            for (int i = 0; i < interfaces.length; i++) {
                if (target.isAssignableFrom(interfaces[i])) {
                    parent = source.getGenericInterfaces()[i];
                    break;
                }
            }
            if (parent instanceof Class<?> raw && raw.getTypeParameters().length == 0) {
                source = raw;
                continue;
            }
            if (parent == null || !(TypeSignature.fromJava(parent).substitute(bindings) instanceof Parameterized type)) {
                return false;
            }
            source = type.rawType();
            bindings.putAll(type.bindings());
        }
        return true;
    }

    default boolean isClosed() {
        return switch (this) {
            case Concrete ignored -> true;
            case Variable ignored -> false;
            case Array array -> array.component.isClosed();
            case Parameterized type -> (type.owner == null || type.owner.isClosed()) &&
                    type.arguments.stream().allMatch(TypeSignature::isClosed);
            case Wildcard wildcard -> wildcard.upperBound.isClosed() &&
                    (wildcard.lowerBound == null || wildcard.lowerBound.isClosed());
        };
    }

    default SType toType() {
        return switch (this) {
            case Concrete concrete -> concrete.type;
            case Array array -> new SArrayType(array.component.toType());
            case Parameterized type when type.isClosed() -> new SClassType(type);
            default -> throw new IllegalStateException("Cannot materialize type signature: " + this);
        };
    }

    record Concrete(SType type) implements TypeSignature {
        public Concrete {
            // These projections no longer carry the original Java type arguments.
            // Start with fromJava(Type) before the legacy interop conversion instead.
            if (type instanceof SFuture || type instanceof SClassType clazz && clazz.hasProjectedCallableType()) {
                throw new IllegalArgumentException("Cannot reconstruct generic signature from projected type: " + type);
            }
        }

        @Override
        public String toString() {
            // List<?> and List<CAP> have different conversion rules even
            // when the capture came from an unbounded wildcard.
            return type instanceof JavaTypeContext.CapturedType ? "capture of " + type : type.toString();
        }
    }

    record Variable(TypeVariable<?> parameter) implements TypeSignature {
        public TypeSignature erasure() {
            return fromJava(SType.eraseTypeVariableBound(parameter));
        }

        // Bounds may refer to this variable or to each other. Expand only on demand.
        public List<TypeSignature> bounds() {
            return Arrays.stream(parameter.getBounds()).map(TypeSignature::fromJava).toList();
        }

        @Override
        public String toString() {
            return parameter.getName();
        }
    }

    record Array(TypeSignature component) implements TypeSignature {
        public Array {
            if (component instanceof Wildcard || component instanceof Concrete concrete && concrete.type == SVoidType.instance) {
                throw new IllegalArgumentException("Invalid array component: " + component);
            }
        }

        @Override
        public String toString() {
            return component + "[]";
        }
    }

    record Parameterized(Class<?> rawType, @Nullable Parameterized owner, List<TypeSignature> arguments) implements TypeSignature {
        public Parameterized {
            if (rawType.getTypeParameters().length != arguments.size() || (arguments.isEmpty() && owner == null)) {
                throw new IllegalArgumentException("Invalid type argument count for " + rawType.getName());
            }
            if (owner == null ? requiresOwner(rawType) :
                    owner.rawType != rawType.getDeclaringClass() || Modifier.isStatic(rawType.getModifiers())) {
                throw new IllegalArgumentException("Invalid generic owner for " + rawType.getName());
            }
            arguments = arguments.stream().map(TypeSignature::asArgument).toList();
        }

        public static boolean requiresOwner(Class<?> type) {
            while (type.isMemberClass() && !Modifier.isStatic(type.getModifiers())) {
                type = type.getDeclaringClass();
                if (type.getTypeParameters().length > 0) {
                    return true;
                }
            }
            return false;
        }

        // Wildcard arguments here must be captured before substituting into members.
        public Map<TypeVariable<?>, TypeSignature> bindings() {
            Map<TypeVariable<?>, TypeSignature> bindings = new HashMap<>();
            if (owner != null) {
                bindings.putAll(owner.bindings());
            }
            TypeVariable<?>[] parameters = rawType.getTypeParameters();
            for (int i = 0; i < parameters.length; i++) {
                bindings.put(parameters[i], arguments.get(i));
            }
            return Map.copyOf(bindings);
        }

        @Override
        public String toString() {
            String name = owner == null ? SClassType.displayName(rawType) : owner + "$" + rawType.getSimpleName();
            return arguments.isEmpty() ? name :
                    name + arguments.stream().map(Object::toString).collect(Collectors.joining(", ", "<", ">"));
        }
    }

    record Wildcard(TypeSignature upperBound, @Nullable TypeSignature lowerBound) implements TypeSignature {
        public Wildcard {
            if (upperBound instanceof Wildcard || lowerBound instanceof Wildcard) {
                throw new IllegalArgumentException("A wildcard cannot bound another wildcard.");
            }
            upperBound = asArgument(upperBound);
            lowerBound = lowerBound == null ? null : asArgument(lowerBound);
        }

        public boolean isUnbounded() {
            return lowerBound == null && upperBound.equals(of(SJavaObject.instance));
        }

        @Override
        public String toString() {
            if (lowerBound != null) {
                return "? super " + lowerBound;
            }
            return isUnbounded() ? "?" : "? extends " + upperBound;
        }
    }
}