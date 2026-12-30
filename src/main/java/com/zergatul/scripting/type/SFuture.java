package com.zergatul.scripting.type;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.type.TypeSignature.Parameterized;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class SFuture extends SReferenceType {

    private final SType underlying;
    private final @Nullable Parameterized signature;
    private final SClassType javaType;

    public SFuture(SType underlying) {
        this(null, underlying);
    }

    public static SFuture forScript(SType result) {
        TypeSignature argument = result == SVoidType.instance ? TypeSignature.fromJava(Void.class) : TypeSignature.of(result);
        return new SFuture(new Parameterized(CompletableFuture.class, null, List.of(argument)), result);
    }

    SFuture(@Nullable Parameterized signature, SType underlying) {
        this.signature = signature;
        this.javaType = signature != null && signature.isClosed() ? new SClassType(signature) : SClassType.create(CompletableFuture.class);
        this.underlying = underlying;
    }

    @Nullable Parameterized getSignature() {
        return signature;
    }

    SClassType javaType() {
        return javaType;
    }

    @Override
    public SFuture capture() {
        // Preserve one Java view across inference and conversion of this use.
        return javaType.context().hasCaptures() ? new SFuture(signature, underlying) : this;
    }

    @Override
    public boolean isAssignableFrom(SType other) {
        return signature == null || !signature.isClosed() ? super.isAssignableFrom(other) : javaType().isAssignableFrom(other);
    }

    public SType getUnderlying() {
        return this.underlying;
    }

    @Override
    public Class<?> getJavaClass() {
        return CompletableFuture.class;
    }

    @Override
    public boolean hasDefaultValue() {
        return false;
    }

    @Override
    public void storeDefaultValue(MethodVisitor visitor) {
        throw new InternalException();
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        try {
            Method method = CompletableFuture.class.getMethod("isDone");
            return List.of(new NativeMethodReference(method));
        } catch (NoSuchMethodException | SecurityException e) {
            throw new InternalException();
        }
    }

    @Override
    public String toString() {
        return String.format("Future<%s>", underlying);
    }
}