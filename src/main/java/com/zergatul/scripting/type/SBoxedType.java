package com.zergatul.scripting.type;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.Lazy;
import com.zergatul.scripting.compiler.BufferedMethodVisitor;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.type.operation.BinaryOperation;
import com.zergatul.scripting.type.operation.CastOperation;
import com.zergatul.scripting.type.operation.UnaryOperation;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.objectweb.asm.Opcodes.*;

public class SBoxedType extends SReferenceType {

    private final SValueType underlying;
    private final Class<?> clazz;
    private final Lazy<List<CastOperation>> implicitCasts = new Lazy<>(this::getImplicitCastsInternal);

    protected SBoxedType(SValueType underlying, Class<?> clazz) {
        this.underlying = underlying;
        this.clazz = clazz;
    }

    // Explicit Java wrapper names keep their Java members. For operators and
    // conversions they represent the same boxed values as reflected signatures.
    public static @Nullable SBoxedType of(SType type) {
        return switch (type) {
            case SBoxedType boxed -> boxed;
            case SClassType java -> forClass(java.getJavaClass());
            default -> null;
        };
    }

    static @Nullable SBoxedType forClass(Class<?> clazz) {
        if (clazz == Boolean.class) {
            return SBoolean.instance.getBoxed();
        }
        if (clazz == Byte.class) {
            return SInt8.instance.getBoxed();
        }
        if (clazz == Short.class) {
            return SInt16.instance.getBoxed();
        }
        if (clazz == Integer.class) {
            return SInt.instance.getBoxed();
        }
        if (clazz == Long.class) {
            return SInt64.instance.getBoxed();
        }
        if (clazz == Float.class) {
            return SFloat32.instance.getBoxed();
        }
        if (clazz == Double.class) {
            return SFloat.instance.getBoxed();
        }
        if (clazz == Character.class) {
            return SChar.instance.getBoxed();
        }
        return null;
    }

    // TODO: Method reference adaptation only recognizes inferred wrappers here.
    // Integer::sum can target BinaryOperator<int>, but not BinaryOperator<Integer>.
    public static boolean match(SType type1, SType type2) {
        if (type1 instanceof SBoxedType boxed) {
            type1 = boxed.underlying;
        }
        if (type2 instanceof SBoxedType boxed) {
            type2 = boxed.underlying;
        }
        return type1.equals(type2);
    }

    @Override
    public Class<?> getJavaClass() {
        return clazz;
    }

    @Override
    public List<MethodReference> getDeclaredMethods() {
        return underlying.getDeclaredMethods().stream()
                .filter(method -> !method.isStatic())
                .map(method -> new WrappedMethodReference(this, method))
                .map(wrapped -> (MethodReference) wrapped)
                .toList();
    }

    @Override
    public List<UnaryOperation> getUnaryOperations() {
        return getUnaryOperations(this);
    }

    List<UnaryOperation> getUnaryOperations(SReferenceType operand) {
        List<UnaryOperation> operations = new ArrayList<>();
        for (UnaryOperation operation : underlying.getUnaryOperations()) {
            operations.add(new WrapperUnaryOperation(operand, underlying, operation));
        }
        return operations;
    }

    @Override
    public List<BinaryOperation> getBinaryOperations() {
        return getBinaryOperations(this);
    }

    List<BinaryOperation> getBinaryOperations(SReferenceType operand) {
        List<BinaryOperation> operations = new ArrayList<>();
        operations.add(new NullCoalescingOperation(operand));
        for (BinaryOperation operation : underlying.getBinaryOperations()) {
            if (operation.getLeft() instanceof SValueType leftValueType && operation.getRight() instanceof SValueType rightValueType) {
                // convert <value1> <op> <value2> to <boxed1> <op> <boxed2>
                // because binary operation resolver doesn't do implicit casts on both arguments
                operations.add(new BinaryOperation(operation.getOperator(), operation.getResultType(), leftValueType.getBoxed(), rightValueType.getBoxed()) {
                    @Override
                    public void apply(MethodVisitor left, BufferedMethodVisitor right, CompilerContext context, SType leftType, SType rightType) {
                        leftValueType.compileUnboxing(left);
                        rightValueType.compileUnboxing(right);
                        operation.apply(left, right, context, leftValueType, rightValueType);
                    }
                });
            }
        }
        return operations;
    }

    @Override
    public List<CastOperation> getImplicitCasts() {
        return implicitCasts.value();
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
    public String toString() {
        return String.format("Boxed<%s>", underlying);
    }

    private List<CastOperation> getImplicitCastsInternal() {
        List<CastOperation> casts = new ArrayList<>();
        casts.add(new UnboxCastOperation(this));
        for (CastOperation cast : underlying.getImplicitCasts()) {
            if (cast.getDstType() != this) {
                casts.add(new WrappedCastOperation(this, cast));
            }
        }
        return Collections.unmodifiableList(casts);
    }

    private static class UnboxCastOperation extends CastOperation {

        private final SBoxedType boxed;

        protected UnboxCastOperation(SBoxedType boxed) {
            super(boxed, boxed.underlying);
            this.boxed = boxed;
        }

        @Override
        public void apply(MethodVisitor visitor) {
            boxed.underlying.compileUnboxing(visitor);
        }
    }

    private static class WrappedCastOperation extends CastOperation {

        private final SBoxedType boxed;
        private final CastOperation underlying;

        protected WrappedCastOperation(SBoxedType boxed, CastOperation underlying) {
            super(boxed, underlying.getDstType());
            this.boxed = boxed;
            this.underlying = underlying;
        }

        @Override
        public void apply(MethodVisitor visitor) {
            // Boxed-to-boxed widening preserves null, including before a ?? test.
            // Push a fresh null so the verifier merges it with the destination type.
            Label end = new Label();
            if (getDstType() instanceof SBoxedType) {
                Label nonNull = new Label();
                visitor.visitInsn(DUP);
                visitor.visitJumpInsn(IFNONNULL, nonNull);
                visitor.visitInsn(POP);
                visitor.visitInsn(ACONST_NULL);
                visitor.visitJumpInsn(GOTO, end);
                visitor.visitLabel(nonNull);
            }
            boxed.underlying.compileUnboxing(visitor);
            underlying.apply(visitor);
            if (getDstType() instanceof SBoxedType) {
                visitor.visitLabel(end);
            }
        }
    }

    private static class WrappedMethodReference extends MethodReference {

        private final SBoxedType boxed;
        private final MethodReference underlying;

        public WrappedMethodReference(SBoxedType boxed, MethodReference underlying) {
            this.boxed = boxed;
            this.underlying = underlying;
        }

        @Override
        public SType getOwner() {
            return boxed.underlying;
        }

        @Override
        public SType getReturn() {
            return underlying.getReturn();
        }

        @Override
        public List<MethodParameter> getParameters() {
            return underlying.getParameters();
        }

        @Override
        public void compileInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
            compileArguments.run();
            boxed.underlying.compileUnboxing(visitor);
            underlying.compileInvoke(visitor, context, () -> {});
        }

        @Override
        public String getName() {
            return underlying.getName();
        }

        @Override
        public Optional<String> getDescription() {
            return underlying.getDescription();
        }
    }

    private static class WrapperUnaryOperation extends UnaryOperation {

        private final SValueType value;
        private final UnaryOperation underlying;

        protected WrapperUnaryOperation(SReferenceType operand, SValueType value, UnaryOperation underlying) {
            super(underlying.getOperator(), underlying.getResultType(), operand);
            this.value = value;
            this.underlying = underlying;
        }

        @Override
        public void apply(MethodVisitor visitor, CompilerContext context) {
            value.compileUnboxing(visitor);
            underlying.apply(visitor, context);
        }
    }
}