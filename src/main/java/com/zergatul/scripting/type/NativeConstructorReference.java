package com.zergatul.scripting.type;

import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;

import static org.objectweb.asm.Opcodes.INVOKESPECIAL;

public class NativeConstructorReference extends ConstructorReference {

    private final Constructor<?> constructor;
    private final @Nullable SClassType owner;
    private final JavaTypeContext types;

    public NativeConstructorReference(Constructor<?> constructor) {
        this(constructor, null);
    }

    NativeConstructorReference(Constructor<?> constructor, @Nullable SClassType owner) {
        this.owner = owner;
        this.types = owner == null ? JavaTypeContext.EMPTY : owner.context();
        this.constructor = constructor;
    }

    @Override
    public SType getOwner() {
        return owner != null ? owner : SType.fromJavaType(constructor.getDeclaringClass());
    }

    @Override
    public Visibility getVisibility() {
        if (Modifier.isPublic(constructor.getModifiers())) {
            return Visibility.PUBLIC;
        } else if (Modifier.isProtected(constructor.getModifiers())) {
            return Visibility.PROTECTED;
        } else {
            return Visibility.PRIVATE;
        }
    }

    public void compileInvoke(MethodVisitor visitor) {
        visitor.visitMethodInsn(
                INVOKESPECIAL,
                Type.getInternalName(constructor.getDeclaringClass()),
                "<init>",
                Type.getConstructorDescriptor(constructor),
                false);
    }

    public List<MethodParameter> getParameters() {
        return types.parameters(constructor);
    }

    public List<SType> getParameterTypes() {
        return getParameters().stream().map(MethodParameter::type).toList();
    }
}