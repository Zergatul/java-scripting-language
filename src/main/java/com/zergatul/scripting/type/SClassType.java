package com.zergatul.scripting.type;

import com.zergatul.scripting.Getter;
import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.Setter;
import com.zergatul.scripting.type.TypeSignature.Parameterized;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;

public class SClassType extends SReferenceType {

    private final Class<?> clazz;
    private final @Nullable SFunctionalInterface callableType;
    private final @Nullable Parameterized signature;

    protected SClassType(Class<?> clazz) {
        this(clazz, null);
    }

    private SClassType(Class<?> clazz, @Nullable SFunctionalInterface callableType) {
        this.clazz = clazz;
        this.callableType = callableType;
        this.signature = null;
    }

    SClassType(Parameterized signature) {
        this.clazz = signature.rawType();
        this.signature = signature;
        this.callableType = null;
    }

    public @Nullable Parameterized getSignature() {
        return signature;
    }

    boolean hasProjectedCallableType() {
        return callableType != null;
    }

    public static SClassType create(Class<?> clazz) {
        return create(clazz, null);
    }

    public static SClassType create(Class<?> clazz, @Nullable SFunctionalInterface callableType) {
        if (clazz == Object.class) {
            return SJavaObject.instance;
        } else {
            return new SClassType(clazz, callableType);
        }
    }

    @Override
    public Class<?> getJavaClass() {
        return this.clazz;
    }

    @Override
    public boolean isAbstract() {
        return Modifier.isAbstract(clazz.getModifiers());
    }

    @Override
    public boolean isInterface() {
        return clazz.isInterface();
    }

    @Override
    public boolean isInstanceOf(SType other) {
        if (other instanceof SDeclaredType) {
            return false;
        }
        return super.isInstanceOf(other);
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        // Until generic supertype projection is available, erasure alone cannot
        // prove assignment to a parameterized type.
        return signature == null ? super.isAssignableFrom(other) : equals(other);
    }

    @Override
    public @Nullable SType getBaseType() {
        if (clazz.isInterface()) {
            return null;
        } else {
            return SType.fromJavaType(clazz.getSuperclass());
        }
    }

    @Override
    public List<ConstructorReference> getConstructors() {
        return Arrays.stream(clazz.getDeclaredConstructors())
                .filter(c -> !c.isSynthetic())
                .map(NativeConstructorReference::new)
                .map(c -> (ConstructorReference) c)
                .toList();
    }

    @Override
    public List<PropertyReference> getDeclaredProperties() {
        return Arrays.stream(clazz.getDeclaredFields())
                .filter(f -> !f.isSynthetic())
                .map(FieldPropertyReference::new)
                .map(f -> (PropertyReference) f)
                .toList();
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        return Arrays.stream(this.clazz.getDeclaredMethods())
                .filter(m -> !m.isSynthetic())
                .filter(m -> !m.isBridge())
                .filter(m -> !Modifier.isStatic(m.getModifiers()) ||
                        (!m.isAnnotationPresent(Getter.class) && !m.isAnnotationPresent(Setter.class)))
                .map(NativeMethodReference::new)
                .map(r -> (MethodReference) r)
                .toList();
    }

    @Override
    public List<SType> getInterfaces() {
        return Arrays.stream(clazz.getInterfaces())
                .map(SType::fromJavaType)
                .toList();
    }

    @Override
    public @Nullable SFunction getCallableType() {
        if (callableType != null) {
            return callableType;
        }
        if (InterfaceHelper.isFuncInterface(clazz)) {
            return SFunctionalInterface.from(clazz);
        } else {
            return null;
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof SClassType other) {
            return other.clazz == clazz && Objects.equals(signature, other.signature);
        } else {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return signature == null ? clazz.hashCode() : signature.hashCode();
    }

    @Override
    public String toString() {
        return signature == null ? "Java::" + clazz.getName() : signature.toString();
    }
}