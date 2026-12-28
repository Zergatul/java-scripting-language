package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.lexer.ValueToken;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class FunctionTypeParameterNode extends ParserNode {

    public final @Nullable ValueToken name;
    public final @Nullable Token colon;
    public final TypeNode type;

    public FunctionTypeParameterNode(TypeNode type) {
        this(null, null, type);
    }

    public FunctionTypeParameterNode(@Nullable ValueToken name, @Nullable Token colon, TypeNode type) {
        super(ParserNodeType.FUNCTION_TYPE_PARAMETER, name == null ? type.getRange() : TextRange.combine(name, type));
        this.name = name;
        this.colon = colon;
        this.type = type;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        type.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return name == null ? List.of(type) : List.of(name, colon, type);
    }
}