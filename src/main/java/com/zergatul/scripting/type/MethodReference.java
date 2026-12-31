package com.zergatul.scripting.type;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.compiler.CompilerContext;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.util.List;
import java.util.Optional;

public abstract class MethodReference extends MemberReference implements Invocable {

    public String getInternalName() {
        return getName();
    }

    public abstract SType getOwner();

    public abstract SType getReturn();

    public abstract List<MethodParameter> getParameters();

    public Optional<String> getDescription() {
        return Optional.empty();
    }

    public boolean isVirtual() {
        return false;
    }

    public boolean isAbstract() {
        return false;
    }

    public boolean isFinal() {
        return false;
    }

    public abstract void compileInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments);

    public void compileBaseInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
        throw new InternalException();
    }

    public void compileMethodHandleInvoke(MethodVisitor visitor, CompilerContext context, Runnable compileArguments) {
        throw new InternalException();
    }

    public List<SType> getParameterTypes() {
        return getParameters().stream().map(MethodParameter::type).toList();
    }

    public String getDescriptor() {
        return Type.getMethodDescriptor(
                getReturn().getAsmType(),
                getParameterTypes().stream().map(SType::getAsmType).toArray(Type[]::new));
    }

    public boolean signatureMatchesWithBoxing(SFunction other) {
        return referenceBoxingCount(other.getParameterTypes(), other.getReturnType()) >= 0;
    }

    /** Returns -1 for an incompatible signature. A null output probes the callback's return type. */
    public int referenceBoxingCount(List<SType> inputs, @Nullable SType output) {
        List<SType> parameters = getParameterTypes();
        if (parameters.size() != inputs.size()) {
            return -1;
        }
        // TODO: A reference to an int-returning method cannot yet supply Object
        // via boxing followed by widening. An equivalent lambda can.
        if (output != null && !SBoxedType.match(getReturn(), output) && !getReturn().isInstanceOf(output)) {
            return -1;
        }
        int cost = 0;
        for (int i = 0; i < parameters.size(); i++) {
            // Inputs flow from the callback to the Java method, e.g.
            // List<string> can be passed to Collection<? extends string>.
            SType input = inputs.get(i);
            SType parameter = parameters.get(i);
            if (input.equals(parameter) || this instanceof NativeMethodReference && input.isInstanceOf(parameter)) {
                continue;
            }
            if (!SBoxedType.match(parameter, input)) {
                return -1;
            }
            cost++;
        }
        return cost;
    }

    public boolean hasSameErasedParameters(List<SType> parameters) {
        List<SType> expected = getParameterTypes();
        if (expected.size() != parameters.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!expected.get(i).hasSameErasure(parameters.get(i))) {
                return false;
            }
        }
        return true;
    }

    public boolean matchesOverrideParameters(List<SType> parameters) {
        List<SType> expected = getParameterTypes();
        if (expected.size() != parameters.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!matchesOverrideType(expected.get(i), parameters.get(i))) {
                return false;
            }
        }
        return true;
    }

    public boolean matchesOverrideReturn(SType actual) {
        return matchesOverrideType(getReturn(), actual);
    }

    private boolean matchesOverrideType(SType expected, SType actual) {
        // A script may override a Java declaration using its raw signature.
        // This exception applies only to declarations, never to call arguments.
        if (this instanceof NativeMethodReference) {
            while (expected instanceof SArrayType left && actual instanceof SArrayType right) {
                expected = left.getElementsType();
                actual = right.getElementsType();
            }
            // A boxed type argument such as Consumer<int> is spelled Integer in a declaration.
            if (expected instanceof SBoxedType && actual instanceof SClassType) {
                return expected.hasSameErasure(actual);
            }
            if (expected instanceof SClassType parameterized && parameterized.getSignature() != null &&
                    actual instanceof SClassType raw && raw.getSignature() == null) {
                return parameterized.getJavaClass() == raw.getJavaClass();
            }
        }
        return expected.equals(actual);
    }

    public boolean signatureMatchesExactly(SFunction other) {
        List<MethodParameter> parameters1 = getParameters();
        List<MethodParameter> parameters2 = other.getParameters();
        if (parameters1.size() != parameters2.size()) {
            return false;
        }
        for (int i = 0; i < parameters1.size(); i++) {
            if (!parameters1.get(i).type().equals(parameters2.get(i).type())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toDiagnosticsString() {
        return getName() + formatParameters() + ": " + getReturn();
    }
}