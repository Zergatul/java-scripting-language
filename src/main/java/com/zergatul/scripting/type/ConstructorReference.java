package com.zergatul.scripting.type;

import org.objectweb.asm.MethodVisitor;

import java.util.List;
import java.util.Optional;

public abstract class ConstructorReference implements Invocable {

    public Optional<String> getDescription() {
        return Optional.empty();
    }

    public abstract SType getOwner();

    public Visibility getVisibility() {
        return Visibility.PUBLIC;
    }

    public abstract void compileInvoke(MethodVisitor visitor);
    public abstract List<MethodParameter> getParameters();

    @Override
    public List<SType> getParameterTypes() {
        return getParameters().stream().map(MethodParameter::type).toList();
    }

    @Override
    public String toDiagnosticsString() {
        return "constructor " + getOwner() + formatParameters();
    }
}