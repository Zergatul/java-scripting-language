package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class CompilationUnitMembersListNode extends ParserNode {

    public final List<CompilationUnitMemberNode> members;

    public CompilationUnitMembersListNode(List<CompilationUnitMemberNode> members,  TextRange range) {
        super(ParserNodeType.COMPILATION_UNIT_MEMBERS, range);
        this.members = members;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.copyOf(members);
    }
}