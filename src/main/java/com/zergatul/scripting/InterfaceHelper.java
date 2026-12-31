package com.zergatul.scripting;

import com.zergatul.scripting.type.SType;
import com.zergatul.scripting.type.TypeSignature;

import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.TypeVariable;
import java.util.*;

public class InterfaceHelper {

    private static final List<Method> OBJECT_METHODS = List.of(Object.class.getMethods());

    private static final ClassValue<List<Method>> METHODS = new ClassValue<>() {
        @Override
        protected List<Method> computeValue(Class<?> clazz) {
            if (!clazz.isInterface() || clazz.isSealed() || clazz.isAnnotation()) {
                return List.of();
            }
            List<Method> methods = Arrays.stream(clazz.getMethods())
                    .filter(m -> Modifier.isAbstract(m.getModifiers()))
                    .filter(m -> OBJECT_METHODS.stream().noneMatch(o -> sameSignature(o, m)))
                    .toList();
            if (methods.size() <= 1) {
                return methods;
            }

            Method first = methods.getFirst();
            if (methods.stream().anyMatch(m -> !m.getName().equals(first.getName()) ||
                    m.getParameterCount() != first.getParameterCount())) {
                return List.of();
            }

            // Compare inherited declarations as members of this interface.
            // Function<String, String>.apply implements apply(String), even
            // though its JVM descriptor takes and returns Object.
            var captures = TypeSignature.captureParameters(clazz);
            var signatures = methods.stream().map(m -> Signature.of(clazz, m, captures)).toList();
            Method primary = null;
            for (var candidate : signatures) {
                if (signatures.stream().allMatch(candidate::implementsMethod) &&
                        (primary == null || primary.getReturnType().isAssignableFrom(candidate.method.getReturnType()))) {
                    primary = candidate.method;
                }
            }
            if (primary == null) {
                return List.of();
            }

            // One logical operation can require several JVM entry points.
            Map<MethodType, Method> descriptors = new LinkedHashMap<>();
            descriptors.put(descriptor(primary), primary);
            for (Method method : methods) {
                descriptors.putIfAbsent(descriptor(method), method);
            }
            return List.copyOf(descriptors.values());
        }
    };

    public static boolean isFuncInterface(Class<?> clazz) {
        return !METHODS.get(clazz).isEmpty();
    }

    public static Method getFuncInterfaceMethod(Class<?> clazz) {
        return getFuncInterfaceMethods(clazz).getFirst();
    }

    /** Primary declaration followed by the distinct erased signatures to bridge. */
    public static List<Method> getFuncInterfaceMethods(Class<?> clazz) {
        List<Method> methods = METHODS.get(clazz);
        if (methods.isEmpty()) {
            throw new InternalException();
        }
        return methods;
    }

    private static MethodType descriptor(Method method) {
        return MethodType.methodType(method.getReturnType(), method.getParameterTypes());
    }

    private static boolean sameSignature(Method a, Method b) {
        return a.getName().equals(b.getName()) && Arrays.equals(a.getParameterTypes(), b.getParameterTypes());
    }

    private record Signature(Method method, List<TypeSignature> parameters, SType result) {
        static Signature of(Class<?> owner, Method method, Map<TypeVariable<?>, TypeSignature> captures) {
            var bindings = new HashMap<>(captures);
            if (!TypeSignature.projectTo(owner, method.getDeclaringClass(), bindings)) {
                // A raw superinterface exposes the erased declaration.
                return new Signature(method, Arrays.stream(method.getParameterTypes()).map(TypeSignature::fromJava).toList(),
                        TypeSignature.fromJava(method.getReturnType()).toType());
            }
            return new Signature(method,
                    Arrays.stream(method.getGenericParameterTypes())
                            .map(type -> TypeSignature.fromJava(type).substitute(bindings)
                                    .substitute(TypeSignature.Variable::erasure)).toList(),
                    TypeSignature.fromJava(method.getGenericReturnType()).substitute(bindings)
                            .substitute(TypeSignature.Variable::erasure).toType());
        }

        boolean implementsMethod(Signature other) {
            if (!result.isInstanceOf(other.result)) {
                return false;
            }
            if (parameters.equals(other.parameters)) {
                return true;
            }
            // Only the raw signature can implement both m(List) and m(List<String>).
            return parameters.equals(other.parameters.stream()
                    .map(p -> TypeSignature.fromJava(p.toType().getJavaClass())).toList());
        }
    }
}