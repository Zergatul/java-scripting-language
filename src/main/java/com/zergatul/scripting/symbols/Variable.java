package com.zergatul.scripting.symbols;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.compiler.CompilerContext;
import com.zergatul.scripting.type.SFunction;
import com.zergatul.scripting.type.SType;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.MethodVisitor;

public abstract class Variable extends Symbol {

    protected Variable(@Nullable String name, SType type, @Nullable TextRange definition) {
        super(name, type, definition);
    }

    public SType getWriteType() {
        return getType();
    }

    public SFunction asFunction() {
        return (SFunction) getType();
    }

    public abstract boolean isConstant();

    public abstract void compileStore(CompilerContext context, MethodVisitor visitor);
}