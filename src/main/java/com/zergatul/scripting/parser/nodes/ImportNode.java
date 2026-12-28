package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class ImportNode extends CompilationUnitMemberNode {

    public final Token keyword;
    public final JavaQualifiedTypeNameNode name;
    public final @Nullable Token dot;
    public final @Nullable Token wildcard;
    public final Token semicolon;

    public ImportNode(Token keyword, JavaQualifiedTypeNameNode name, @Nullable Token dot, @Nullable Token wildcard, Token semicolon) {
        super(ParserNodeType.IMPORT, TextRange.combine(keyword, semicolon));
        this.keyword = keyword;
        this.name = name;
        this.dot = dot;
        this.wildcard = wildcard;
        this.semicolon = semicolon;
    }

    public String simpleName() {
        String value = name.value;
        return value.substring(Math.max(value.lastIndexOf('.'), value.lastIndexOf('$')) + 1);
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        name.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return wildcard == null ?
                List.of(keyword, name, semicolon) :
                List.of(keyword, name, dot, wildcard, semicolon);
    }
}