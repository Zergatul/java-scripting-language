package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class RefTypeNode extends TypeNode {

    public final Token keyword;
    public final TypeNode underlying;

    public RefTypeNode(Token keyword, TypeNode underlying) {
        super(ParserNodeType.REF_TYPE, TextRange.combine(keyword, underlying));
        this.keyword = keyword;
        this.underlying = underlying;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, underlying);
    }
}