package com.zergatul.scripting.type;

import com.zergatul.scripting.InterfaceHelper;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.*;
import java.util.Arrays;

public class SFunctionalInterface extends SFunction {

    private final Class<?> clazz;
    private final Method method;
    private final SType rawReturnType;
    private final SType actualReturnType;
    private final SType[] rawParameters;
    private final SType[] actualParameters;

    public static SFunctionalInterface from(Class<?> clazz) {
        return from(SClassType.create(clazz));
    }

    public static SFunctionalInterface from(ParameterizedType type) {
        return from((SClassType) SType.fromJavaType(type));
    }

    static SFunctionalInterface from(SClassType owner) {
        return from(owner, true);
    }

    static SFunctionalInterface from(SClassType owner, boolean lambdaTarget) {
        Class<?> clazz = owner.getJavaClass();
        Method method = InterfaceHelper.getFuncInterfaceMethod(clazz);
        if (lambdaTarget && owner.context().hasCaptures()) {
            owner = new SClassType(owner.context().ground());
        }
        JavaTypeContext context = owner.asSupertype(method.getDeclaringClass()).context();
        SType rawReturnType = SType.fromJavaType(method.getReturnType());
        SType actualReturnType = context.resolve(method.getGenericReturnType());
        if (!lambdaTarget || !(actualReturnType instanceof JavaTypeContext.CapturedType)) {
            actualReturnType = JavaTypeContext.read(actualReturnType, method.getReturnType());
        }
        SType[] rawParameters = Arrays.stream(method.getParameterTypes()).map(SType::fromJavaType).toArray(SType[]::new);
        SType[] actualParameters = Arrays.stream(method.getGenericParameterTypes())
                .map(context::resolve)
                .toArray(SType[]::new);
        MethodParameter[] parameters = new MethodParameter[actualParameters.length];
        for (int i = 0; i < parameters.length; i++) {
            // A parameter shared with the result of an identity callback (x => x)
            // retains its capture for writes, but operations see an accessible upper bound.
            SType parameter = actualParameters[i];
            if (lambdaTarget) {
                actualParameters[i] = JavaTypeContext.read(parameter, method.getParameterTypes()[i]);
                if (parameter != actualReturnType) {
                    parameter = actualParameters[i];
                }
            }
            parameters[i] = new MethodParameter(method.getParameters()[i].getName(), parameter);
        }
        return new SFunctionalInterface(clazz, method, rawReturnType, actualReturnType, rawParameters, actualParameters, parameters);
    }

    public void compileReturnCast(MethodVisitor visitor) {
        JavaTypeContext.castResult(visitor, method.getReturnType(), actualReturnType);
    }

    private SFunctionalInterface(
            Class<?> clazz,
            Method method,
            SType rawReturnType,
            SType actualReturnType,
            SType[] rawParameters,
            SType[] actualParameters,
            MethodParameter[] methodParameters
    ) {
        super(actualReturnType, methodParameters);
        this.clazz = clazz;
        this.method = method;
        this.rawReturnType = rawReturnType;
        this.actualReturnType = actualReturnType;
        this.rawParameters = rawParameters;
        this.actualParameters = actualParameters;
    }

    public Method getInterfaceMethod() {
        return method;
    }

    @Override
    public Class<?> getJavaClass() {
        return clazz;
    }

    public SType getRawReturnType() {
        return rawReturnType;
    }

    public SType getActualReturnType() {
        return actualReturnType;
    }

    public SType[] getRawParameters() {
        return rawParameters;
    }

    public SType[] getActualParameters() {
        return actualParameters;
    }

    public String getMethodName() {
        return method.getName();
    }

    public String getRawMethodDescriptor() {
        return Type.getMethodDescriptor(method);
    }

    public String getIntermediateMethodDescriptor() {
        return Type.getMethodDescriptor(
                actualReturnType.getAsmType(),
                Arrays.stream(getActualParameters()).map(t -> {
                    if (t instanceof SValueType valueType) {
                        return valueType.getBoxed().getDescriptor();
                    } else {
                        return t.getDescriptor();
                    }
                }).map(Type::getType).toArray(Type[]::new));
    }

    public String getActualMethodDescriptor() {
        return getMethodDescriptor();
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof SFunctionalInterface other) {
            return  other.clazz == clazz &&
                    other.method.equals(method) &&
                    other.actualReturnType.equals(actualReturnType) &&
                    Arrays.equals(other.actualParameters, actualParameters);
        } else {
            return false;
        }
    }
}