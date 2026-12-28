package com.zergatul.scripting.symbols;

import com.zergatul.scripting.type.Invocable;
import com.zergatul.scripting.type.MethodParameter;
import com.zergatul.scripting.type.SFunction;
import com.zergatul.scripting.type.SType;

import java.util.List;

public class InvocableObject implements Invocable {

    private final SFunction function;

    public InvocableObject(SFunction function) {
        this.function = function;
    }

    @Override
    public List<MethodParameter> getParameters() {
        return function.getParameters();
    }

    public SType getReturnType() {
        return function.getReturnType();
    }

    @Override
    public String toDiagnosticsString() {
        return "<invocable>" + formatParameters() + ": " + getReturnType();
    }
}