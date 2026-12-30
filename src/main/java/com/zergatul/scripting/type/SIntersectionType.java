package com.zergatul.scripting.type;

import org.objectweb.asm.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** The readable view of a capture with multiple independent upper bounds. */
final class SIntersectionType extends SReferenceType {

    private final SType primary;
    private final List<SType> interfaces;

    static SType of(List<SType> bounds, JavaTypeContext.CapturedType capture) {
        if (bounds.size() == 1) {
            return bounds.getFirst();
        }

        List<SType> distinct = new ArrayList<>();
        for (SType bound : bounds) {
            if (distinct.stream().noneMatch(t -> implies(t, bound, capture))) {
                distinct.removeIf(t -> implies(bound, t, capture));
                distinct.add(bound);
            }
        }
        if (distinct.size() == 1) {
            return distinct.getFirst();
        }

        // A class must be the JVM view even when the wildcard names an
        // interface. The remaining interfaces contribute additional members.
        SType primary = distinct.stream().filter(t -> !t.isInterface()).findFirst().orElse(distinct.getFirst());
        distinct.remove(primary);
        return new SIntersectionType(primary, List.copyOf(distinct));
    }

    private static boolean implies(SType bound, SType other, JavaTypeContext.CapturedType capture) {
        // Checking arguments here can ask for the very capture we are building,
        // e.g. Comparable<T> and Comparable<? extends Number>. An explicit
        // constraint on T supplies the concrete view of that recursive edge.
        if (other instanceof SClassType clazz && clazz.getSignature() != null) {
            if (bound instanceof SClassType type && type.getJavaClass() == clazz.getJavaClass()) {
                if (type.getSignature() == null) {
                    return false;
                }
                for (int i = 0; i < clazz.getSignature().arguments().size(); i++) {
                    TypeSignature expected = clazz.getSignature().arguments().get(i);
                    TypeSignature actual = type.getSignature().arguments().get(i);
                    if (expected.equals(actual) || expected instanceof TypeSignature.Wildcard w && w.isUnbounded()) {
                        continue;
                    }
                    if (expected instanceof TypeSignature.Concrete c && c.type() == capture &&
                            !(actual instanceof TypeSignature.Wildcard w && w.isUnbounded())) {
                        continue;
                    }
                    return false;
                }
                return true;
            }
            return bound.isInstanceOf(SClassType.create(clazz.getJavaClass()));
        }
        return bound.isInstanceOf(other);
    }

    private SIntersectionType(SType primary, List<SType> interfaces) {
        this.primary = primary;
        this.interfaces = interfaces;
    }

    SIntersectionType mapBounds(UnaryOperator<SType> mapper) {
        return new SIntersectionType(mapper.apply(primary), interfaces.stream().map(mapper).toList());
    }

    @Override
    public SType capture() {
        return mapBounds(SType::capture);
    }

    @Override
    public String getDescriptor() {
        return primary.getDescriptor();
    }

    @Override
    public String getInternalName() {
        return primary.getInternalName();
    }

    @Override
    public Type getAsmType() {
        return Type.getType(primary.getDescriptor());
    }

    @Override
    public Class<?> getJavaClass() {
        return primary.getJavaClass();
    }

    @Override
    public SType getBaseType() {
        return primary;
    }

    @Override
    public List<SType> getInterfaces() {
        return interfaces;
    }

    @Override
    public boolean isInstanceOf(SType other) {
        if (other instanceof SIntersectionType || other instanceof JavaTypeContext.CapturedType) {
            return this == other || other.isAssignableFrom(this);
        }
        return primary.isInstanceOf(other) || interfaces.stream().anyMatch(t -> t.isInstanceOf(other));
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        return other.isInstanceOf(primary) && interfaces.stream().allMatch(other::isInstanceOf);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof SIntersectionType other && primary.equals(other.primary) && interfaces.equals(other.interfaces);
    }

    @Override
    public int hashCode() {
        return Objects.hash(primary, interfaces);
    }

    @Override
    public String toString() {
        return primary + " & " + interfaces.stream().map(Object::toString).collect(Collectors.joining(" & "));
    }
}