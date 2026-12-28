package com.zergatul.scripting.type;

import java.util.ArrayList;
import java.util.Arrays;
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
        Map<MethodKey, MethodReference> methods = new LinkedHashMap<>();
        collectMethods(type, true, methods, new HashSet<>());
        // Interfaces have no Object base. Add these last so a more specific declaration always wins.
        if (includeObject && type instanceof SReferenceType && type != SJavaObject.instance) {
            OBJECT_METHODS.forEach(methods::putIfAbsent);
        }
        return new ArrayList<>(methods.values());
    }

    public static List<PropertyReference> getProperties(SType type) {
        Map<PropertyKey, PropertyReference> properties = new LinkedHashMap<>();
        collectProperties(type, true, properties, new HashSet<>());
        return new ArrayList<>(properties.values());
    }

    private static void collectMethods(
            SType type,
            boolean root,
            Map<MethodKey, MethodReference> methods,
            Set<SType> visited
    ) {
        if (type == null || (!root && type == SJavaObject.instance) || !visited.add(type)) {
            return;
        }

        for (MethodReference method : type.getDeclaredMethods()) {
            if (root || (!method.isStatic() && method.getVisibility() != Visibility.PRIVATE)) {
                methods.putIfAbsent(new MethodKey(method), method);
            }
        }

        collectMethods(type.getBaseType(), false, methods, visited);
        for (SType interfaceType : type.getInterfaces()) {
            collectMethods(interfaceType, false, methods, visited);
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

    private record MethodKey(String name, List<SType> parameters, boolean isStatic) {

        private MethodKey(MethodReference method) {
            this(
                    method.getName(),
                    method instanceof NativeMethodReference nativeMethod
                            ? Arrays.stream(nativeMethod.getUnderlying().getParameterTypes())
                                    .map(SType::fromJavaType)
                                    .toList()
                            : method.getParameterTypes(),
                    method.isStatic());
        }

        @Override
        public int hashCode() {
            // Some SType implementations have semantic equals without a matching hashCode.
            // Keep the hash coarse and let List.equals compare the parameter types.
            return Objects.hash(name, parameters.size(), isStatic);
        }
    }

    private record PropertyKey(String name, boolean isStatic) {

        private PropertyKey(PropertyReference property) {
            this(property.getName(), property.isStatic());
        }
    }
}