package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public abstract class ParserNode implements Locatable {

    private final ParserNodeType nodeType;
    private final TextRange range;

    protected ParserNode(ParserNodeType nodeType, TextRange range) {
        this.nodeType = nodeType;
        this.range = range;
    }

    public ParserNodeType getNodeType() {
        return nodeType;
    }

    public TextRange getRange() {
        return this.range;
    }

    public boolean is(ParserNodeType nodeType) {
        return this.nodeType == nodeType;
    }

    public boolean isNot(ParserNodeType nodeType) {
        return this.nodeType != nodeType;
    }

    public boolean isOpen() {
        return false;
    }

    public abstract List<Locatable> getChildNodes();

    public String asFullSource(String code) {
        StringBuilder builder = new StringBuilder();
        for (Locatable node : getChildNodes()) {
            if (node instanceof Token token) {
                builder.append(token.asFullSource(code));
            }
            if (node instanceof ParserNode syntaxNode) {
                builder.append(syntaxNode.asFullSource(code));
            }
        }
        return builder.toString();
    }
}