package com.zergatul.scripting.compiler;

import com.zergatul.scripting.symbols.LocalVariable;
import com.zergatul.scripting.symbols.SymbolRef;
import com.zergatul.scripting.symbols.Variable;

public class RefHolder {

    private final LocalVariable holder;
    private final SymbolRef variable;

    public RefHolder(LocalVariable holder, SymbolRef variable) {
        this.holder = holder;
        this.variable = variable;
    }

    public LocalVariable getHolder() {
        return holder;
    }

    public Variable getVariable() {
        // A later lambda can lift the local after this argument was bound.
        return variable.asVariable();
    }
}