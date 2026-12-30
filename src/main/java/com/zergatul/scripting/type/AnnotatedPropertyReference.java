package com.zergatul.scripting.type;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.PropertyDescription;
import com.zergatul.scripting.compiler.CompilerContext;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.Method;
import java.util.Optional;

import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.INVOKEVIRTUAL;

public class AnnotatedPropertyReference extends PropertyReference {

    private final String name;
    private final SType type;
    private final SType writeType;
    private final @Nullable Method getter;
    private final @Nullable Method setter;

    public AnnotatedPropertyReference(String name, SType type, @Nullable Method getter, @Nullable Method setter) {
        this(name, type, type, getter, setter);
    }

    AnnotatedPropertyReference(String name, SType type, SType writeType, @Nullable Method getter, @Nullable Method setter) {
        this.writeType = writeType;
        this.name = name;
        this.type = type;
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    public SType getType() {
        return type;
    }

    @Override
    public SType getWriteType() {
        return writeType;
    }

    @Override
    public boolean canLoad() {
        return getter != null;
    }

    @Override
    public boolean canStore() {
        return setter != null;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Optional<String> getDescription() {
        if (getter == null) {
            return Optional.empty();
        }
        PropertyDescription description = getter.getAnnotation(PropertyDescription.class);
        return description != null ? Optional.of(description.value()) : Optional.empty();
    }

    @Override
    public void compileLoad(MethodVisitor visitor, CompilerContext context, Runnable compileCallee) {
        if (getter == null) {
            throw new InternalException();
        }

        compileCallee.run();
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(getter.getDeclaringClass()),
                getter.getName(),
                Type.getMethodDescriptor(getter),
                false);
        JavaTypeContext.castResult(visitor, getter.getReturnType(), type);
    }

    @Override
    public void compileStore(MethodVisitor visitor, CompilerContext context, Runnable compileCallee, Runnable compileValue) {
        if (setter == null) {
            throw new InternalException();
        }

        compileCallee.run();
        compileValue.run();
        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(setter.getDeclaringClass()),
                setter.getName(),
                Type.getMethodDescriptor(setter),
                false);
    }

    @Override
    public void compileLoadModifyStore(MethodVisitor visitor, CompilerContext context, Runnable compileCallee, Runnable compileModify) {
        if (getter == null || setter == null) {
            throw new InternalException();
        }

        compileCallee.run();
        visitor.visitInsn(DUP);

        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(getter.getDeclaringClass()),
                getter.getName(),
                Type.getMethodDescriptor(getter),
                false);
        JavaTypeContext.castResult(visitor, getter.getReturnType(), type);

        compileModify.run();

        visitor.visitMethodInsn(
                INVOKEVIRTUAL,
                Type.getInternalName(setter.getDeclaringClass()),
                setter.getName(),
                Type.getMethodDescriptor(setter),
                false);
    }
}