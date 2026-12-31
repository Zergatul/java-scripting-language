package com.zergatul.scripting.binding;

import com.zergatul.scripting.symbols.Function;
import com.zergatul.scripting.type.ConversionType;
import com.zergatul.scripting.type.MethodReference;
import com.zergatul.scripting.type.SType;
import com.zergatul.scripting.type.operation.CastOperation;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.stream.Stream;

public record ConversionInfo(
        ConversionType type,
        @Nullable CastOperation cast,
        @Nullable MethodReference method,
        @Nullable Function function,
        @Nullable Branches branches
) {

    public record Branches(ConversionInfo whenTrue, ConversionInfo whenFalse) {}

    public ConversionInfo(ConversionInfo whenTrue, ConversionInfo whenFalse) {
        this(ConversionType.CONDITIONAL, null, null, null, new Branches(whenTrue, whenFalse));
    }

    public ConversionInfo(ConversionType type, @Nullable CastOperation cast, @Nullable MethodReference method, @Nullable Function function) {
        this(type, cast, method, function, null);
    }

    public boolean isMethodReference() {
        return method != null || branches != null;
    }

    public record Reference(SType result, List<SType> inputs) {}

    public Stream<Reference> references() {
        if (branches != null) {
            return Stream.concat(branches.whenTrue.references(), branches.whenFalse.references());
        }
        if (method != null) {
            return Stream.of(new Reference(method.getReturn(), method.getParameterTypes()));
        }
        if (function != null) {
            return Stream.of(new Reference(function.getFunctionType().getReturnType(), function.getParameterTypes()));
        }
        return Stream.empty();
    }

    public ConversionInfo(ConversionType type) {
        this(type, null, null, null);
    }

    public ConversionInfo(ConversionType type, CastOperation cast) {
        this(type, cast, null, null);
    }

    public ConversionInfo(ConversionType type, MethodReference method) {
        this(type, null, method, null);
    }

    public ConversionInfo(ConversionType type, Function function) {
        this(type, null, null, function);
    }
}