package com.zergatul.scripting.formatting;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.ScriptApi;
import com.zergatul.scripting.type.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public class TypeDisplayFormatter {

    private final Function<Class<?>, String> classNameFormatter;

    public TypeDisplayFormatter() {
        this(Class::getName);
    }

    public TypeDisplayFormatter(Function<Class<?>, String> classNameFormatter) {
        this.classNameFormatter = clazz -> clazz.isAnnotationPresent(ScriptApi.class) ?
                clazz.getSimpleName() : classNameFormatter.apply(clazz);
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
            return formatClassName(classType, expanding);
        }

        Class<?> clazz = classType.getJavaClass();
        if (!expanding.add(clazz)) {
            return formatClassName(classType, expanding);
        }

        try {
            return format(callable, expanding, groupFunction);
        } finally {
            expanding.remove(clazz);
        }
    }

    private String formatClassName(SClassType classType, Set<Class<?>> expanding) {
        TypeSignature.Parameterized signature = classType.getSignature();
        if (signature == null) {
            return classNameFormatter.apply(classType.getJavaClass());
        }
        return formatParameterized(signature, expanding);
    }

    private String formatParameterized(TypeSignature.Parameterized type, Set<Class<?>> expanding) {
        String name = type.owner() == null ? classNameFormatter.apply(type.rawType()) :
                formatParameterized(type.owner(), expanding) + "$" + type.rawType().getSimpleName();
        return type.arguments().isEmpty() ? name : name + type.arguments().stream()
                .map(argument -> formatArgument(argument, expanding))
                .collect(Collectors.joining(", ", "<", ">"));
    }

    private String formatArgument(TypeSignature argument, Set<Class<?>> expanding) {
        if (argument instanceof TypeSignature.Wildcard wildcard) {
            if (wildcard.lowerBound() != null) {
                return "? super " + formatArgument(wildcard.lowerBound(), expanding);
            }
            return wildcard.upperBound().toType() == SJavaObject.instance ? "?" :
                    "? extends " + formatArgument(wildcard.upperBound(), expanding);
        }
        return format(argument.toType(), expanding, false);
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
        builder.append(definition.name());
        builder.append("(");
        if (definition.parameters().length > 0) {
            // most likely we will not need this
            throw new InternalException();
        }
        builder.append("): ");
        builder.append(format(definition.returnType(), expanding, false));
        builder.append(" }");
        return builder.toString();
    }
}