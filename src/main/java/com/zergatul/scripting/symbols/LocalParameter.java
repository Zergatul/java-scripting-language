package com.zergatul.scripting.symbols;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.type.SType;

public class LocalParameter extends LocalVariable {

    private final SType writeType;

    public LocalParameter(String name, SType type, TextRange definition) {
        this(name, type, type, definition);
    }

    public LocalParameter(String name, SType type, SType writeType, TextRange definition) {
        super(name, type, definition);
        this.writeType = writeType;
    }

    @Override
    public SType getWriteType() {
        return writeType;
    }
}