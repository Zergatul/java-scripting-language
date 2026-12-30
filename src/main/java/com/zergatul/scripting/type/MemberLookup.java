package com.zergatul.scripting.type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class MemberLookup {

    private static final Map<MethodKey, MethodReference> OBJECT_METHODS = new LinkedHashMap<>();

    static {
        for (MethodReference method : SJavaObject.instance.getDeclaredMethods()) {
            if (!method.isStatic() && method.getVisibility() == Visibility.PUBLIC) {
                OBJECT_METHODS.put(new MethodKey(method), method);
            }
        }
    }

    private MemberLookup() {}

    public static List<MethodReference> getMethods(SType type) {
        return getMethods(type, true);
    }

    // Structural contracts (including implicit string conversion) require an actual declaration.
    public static List<MethodReference> getMethodsWithoutObjectFallback(SType type) {
        return getMethods(type, false);
    }

    private static List<MethodReference> getMethods(SType type, boolean includeObject) {
        List<MethodReference> methods = new ArrayList<>();
        Map<MethodKey, SType> owners = new HashMap<>();
        collectMethods(type, true, methods, owners, new HashSet<>());
        // Interfaces have no Object base. Add these last so a more specific declaration always wins.
        if (includeObject && type instanceof SReferenceType && type != SJavaObject.instance) {
            OBJECT_METHODS.forEach((key, method) -> {
                if (!owners.containsKey(key)) {
                    methods.add(method);
                }
            });
        }
        return methods;
    }

    public static List<PropertyReference> getProperties(SType type) {
        Map<PropertyKey, PropertyReference> properties = new LinkedHashMap<>();
        collectProperties(type, true, properties, new HashSet<>());
        return new ArrayList<>(properties.values());
    }

    private static void collectMethods(
            SType type,
            boolean root,
            List<MethodReference> methods,
            Map<MethodKey, SType> owners,
            Set<SType> visited
    ) {
        if (type == null || (!root && type == SJavaObject.instance) || !visited.add(type)) {
            return;
        }

        for (MethodReference method : type.getDeclaredMethods()) {
            if (root || (!method.isStatic() && method.getVisibility() != Visibility.PRIVATE)) {
                // Substitution can give distinct Java overloads the same parameter
                // types. Keep siblings for method type argument resolution, while
                // still hiding signatures overridden by a more derived type.
                MethodKey key = new MethodKey(method);
                if (!root && key.arity > 0) {
                    // A non-generic declaration can override a generic method
                    // by implementing its erased signature.
                    SType erasedOwner = owners.get(new MethodKey(key.name, key.parameters, key.isStatic, 0));
                    if (erasedOwner != null && erasedOwner != type) {
                        continue;
                    }
                }
                SType owner = owners.putIfAbsent(key, type);
                if (owner == null || owner == type && method instanceof NativeMethodReference) {
                    methods.add(method);
                }
            }
        }

        collectMethods(type.getBaseType(), false, methods, owners, visited);
        for (SType interfaceType : type.getInterfaces()) {
            collectMethods(interfaceType, false, methods, owners, visited);
        }
    }

    private static void collectProperties(
            SType type,
            boolean root,
            Map<PropertyKey, PropertyReference> properties,
            Set<SType> visited
    ) {
        if (type == null || (!root && type == SJavaObject.instance) || !visited.add(type)) {
            return;
        }

        for (PropertyReference property : type.getDeclaredProperties()) {
            if (root || (!property.isStatic() && property.getVisibility() != Visibility.PRIVATE)) {
                properties.putIfAbsent(new PropertyKey(property), property);
            }
        }

        collectProperties(type.getBaseType(), false, properties, visited);
        for (SType interfaceType : type.getInterfaces()) {
            collectProperties(interfaceType, false, properties, visited);
        }
    }

    private record MethodKey(String name, List<SType> parameters, boolean isStatic, int arity) {

        private MethodKey(MethodReference method) {
            // An inherited accept(T) and an overriding accept(String) have
            // different JVM descriptors but the same signature on Consumer<String>.
            this(method.getName(), method.getParameterTypes(), method.isStatic(),
                    method instanceof NativeMethodReference java ? java.getUnderlying().getTypeParameters().length : 0);
        }

        @Override
        public int hashCode() {
            // Some SType implementations have semantic equals without a matching hashCode.
            // Keep the hash coarse and let List.equals compare the parameter types.
            return Objects.hash(name, parameters.size(), isStatic, arity);
        }
    }

    private record PropertyKey(String name, boolean isStatic) {

        private PropertyKey(PropertyReference property) {
            this(property.getName(), property.isStatic());
        }
    }
}