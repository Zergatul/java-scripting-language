package com.zergatul.scripting.symbols;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.type.Invocable;
import com.zergatul.scripting.type.MethodParameter;
import com.zergatul.scripting.type.SStaticFunction;
import org.objectweb.asm.MethodVisitor;

import java.util.List;

public class Function extends Symbol implements Invocable {

    private static final String INTERNAL_NAME_PREFIX = "$function$";
    private String internalName;

    public Function(String name, SStaticFunction type, TextRange definition) {
        super(name, type, definition);
        this.internalName = name;
    }

    @Override
    public void compileLoad(CompilerContext context, MethodVisitor visitor) {
        throw new InternalException();
    }

    public SStaticFunction getFunctionType() {
        return (SStaticFunction) getType();
    }

    public String getInternalName() {
        return internalName;
    }

    public void useGeneratedInternalName() {
        internalName = INTERNAL_NAME_PREFIX + getName();
    }

    @Override
    public List<MethodParameter> getParameters() {
        return getFunctionType().getParameters();
    }

    @Override
    public String toDiagnosticsString() {
        return getName() + formatParameters() + ": " + getFunctionType().getReturnType();
    }
}