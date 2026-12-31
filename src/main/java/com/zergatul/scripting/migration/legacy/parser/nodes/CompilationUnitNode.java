package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.EndOfFileToken;

import java.util.List;

public class CompilationUnitNode extends ParserNode {

    public final CompilationUnitMembersListNode members;
    public final StatementsListNode statements;
    public final EndOfFileToken end;

    public CompilationUnitNode(CompilationUnitMembersListNode members, StatementsListNode statements, EndOfFileToken end) {
        super(ParserNodeType.COMPILATION_UNIT, TextRange.combine(members, statements));
        this.members = members;
        this.statements = statements;
        this.end = end;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(members, statements, end);
    }
}