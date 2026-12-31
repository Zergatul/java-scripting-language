package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;

import java.util.List;

public class NotPatternNode extends PatternNode {

    public final ValueToken keyword;
    public final PatternNode inner;

    public NotPatternNode(ValueToken keyword, PatternNode inner) {
        super(ParserNodeType.NOT_PATTERN, TextRange.combine(keyword, inner));
        this.keyword = keyword;
        this.inner = inner;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, inner);
    }
}