package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ArrayTypeNode extends TypeNode {

    public final TypeNode underlying;
    public final Token openBracket;
    public final Token closeBracket;

    public ArrayTypeNode(TypeNode underlying, Token openBracket, Token closeBracket, TextRange range) {
        super(ParserNodeType.ARRAY_TYPE, range);
        this.underlying = underlying;
        this.openBracket = openBracket;
        this.closeBracket = closeBracket;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(underlying, openBracket, closeBracket);
    }
}