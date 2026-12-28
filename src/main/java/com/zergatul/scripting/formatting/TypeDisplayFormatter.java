package com.zergatul.scripting.formatting;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.type.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

public class TypeDisplayFormatter {

    private final Function<Class<?>, String> classNameFormatter;

    public TypeDisplayFormatter() {
        this(Class::getName);
    }

    public TypeDisplayFormatter(Function<Class<?>, String> classNameFormatter) {
        this.classNameFormatter = classNameFormatter;
    }

    public String format(SType type) {
        return format(type, new HashSet<>(), false);
    }

    private String format(SType type, Set<Class<?>> expanding, boolean groupFunction) {
        return switch (type) {
            case SArrayType array -> format(array.getElementsType(), expanding, true) + "[]";
            case SClassType classType -> formatClassType(classType, expanding, groupFunction);
            case SFunction function -> {
                String signature = formatFunction(function, expanding);
                yield groupFunction ? "(" + signature + ")" : signature;
            }
            case SFuture future -> "Future<" + format(future.getUnderlying(), expanding, false) + ">";
            case SSyntheticInterface syntheticInterface -> formatSyntheticInterface(syntheticInterface, expanding);
            default -> type.toString();
        };
    }

    private String formatClassType(SClassType classType, Set<Class<?>> expanding, boolean groupFunction) {
        SFunction callable = classType.getCallableType();
        if (callable == null) {
            return formatClassName(classType);
        }

        Class<?> clazz = classType.getJavaClass();
        if (!expanding.add(clazz)) {
            return formatClassName(classType);
        }

        try {
            return format(callable, expanding, groupFunction);
        } finally {
            expanding.remove(clazz);
        }
    }

    private String formatClassName(SClassType classType) {
        return classNameFormatter.apply(classType.getJavaClass());
    }

    private String formatFunction(SFunction function, Set<Class<?>> expanding) {
        StringBuilder builder = new StringBuilder();
        List<MethodParameter> parameters = function.getParameters();
        if (parameters.size() != 1) {
            builder.append('(');
        }
        for (int i = 0; i < parameters.size(); i++) {
            builder.append(format(parameters.get(i).type(), expanding, parameters.size() == 1));
            if (i < parameters.size() - 1) {
                builder.append(", ");
            }
        }
        if (parameters.size() != 1) {
            builder.append(')');
        }
        builder.append(" => ");
        builder.append(format(function.getReturnType(), expanding, false));
        return builder.toString();
    }

    private String formatSyntheticInterface(SSyntheticInterface syntheticInterface, Set<Class<?>> expanding) {
        MethodDefinition definition = syntheticInterface.getDefinition();
        StringBuilder builder = new StringBuilder();
        builder.append("{ ");
        builder.append(format(definition.returnType(), expanding, false));
        builder.append(" ");
        builder.append(definition.name());
        builder.append("(");
        if (definition.parameters().length > 0) {
            // most likely we will not need this
            throw new InternalException();
        }
        builder.append(")");
        builder.append(" }");
        return builder.toString();
    }
}