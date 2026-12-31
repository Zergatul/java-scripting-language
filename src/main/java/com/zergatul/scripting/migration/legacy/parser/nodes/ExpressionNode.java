package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.TextRange;

public abstract class ExpressionNode extends ParserNode {
    protected ExpressionNode(ParserNodeType nodeType, TextRange range) {
        super(nodeType, range);
    }

    @Override
    public boolean isOpen() {
        return isMissing();
    }
}