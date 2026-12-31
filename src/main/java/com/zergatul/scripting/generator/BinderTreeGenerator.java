package com.zergatul.scripting.generator;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.binding.FallthroughFlow;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.AssignmentOperator;
import com.zergatul.scripting.parser.BinaryOperator;
import com.zergatul.scripting.parser.nodes.AssignmentStatementNode;
import com.zergatul.scripting.parser.nodes.NullExpressionNode;
import com.zergatul.scripting.type.SBoolean;
import com.zergatul.scripting.type.SInt;
import com.zergatul.scripting.type.SNull;
import com.zergatul.scripting.type.SReferenceType;
import com.zergatul.scripting.type.MemberLookup;
import com.zergatul.scripting.type.PropertyReference;
import com.zergatul.scripting.visitors.AwaitVisitor;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.binding.nodes.BoundNodeType;
import com.zergatul.scripting.symbols.*;
import com.zergatul.scripting.visitors.LoopControlFlowVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class BinderTreeGenerator {

    public final List<StateBoundary> boundaries = new ArrayList<>();

    private Frame frame;
    private StateBoundary currentBoundary;
    private boolean hasFinallyBlocks;
    private boolean hasPendingJump;
    private int currentInternalFrames;
    private int maxInternalFrames;

    public BinderTreeGenerator() {
        StateBoundary globalCatchState = new StateBoundary(true);
        boundaries.add(globalCatchState);

        Frame root = new FunctionFrame();
        frame = new AsyncTryBlockFrame(root, new AsyncCatchBlockFrame(root, globalCatchState));
        currentBoundary = newBoundary();
    }

    public boolean hasFinallyBlocks() {
        return hasFinallyBlocks;
    }

    public boolean hasPendingJump() {
        return hasPendingJump;
    }

    public int getMaxInternalFrames() {
        return maxInternalFrames;
    }

    public void generate(BoundStatementsListNode node) {
        for (BoundStatementNode statement : node.statements) {
            rewriteStatement(statement);
        }

        appendReturn();
    }

    private void appendReturn() {
        List<BoundStatementNode> statements = currentBoundary.statements;
        boolean append =
                statements.isEmpty() ||
                statements.getLast().getNodeType() != BoundNodeType.GENERATOR_RETURN;
        if (append) {
            statements.add(new BoundGeneratorReturnNode(null, frame.getCurrentFinallyState()));
        }
    }

    private void rewriteStatement(BoundStatementNode node) {
        if (isAsync(node)) {
            switch (node.getNodeType()) {
                case ASSIGNMENT_STATEMENT -> rewriteAsync((BoundAssignmentStatementNode) node);
                case AUGMENTED_ASSIGNMENT_STATEMENT -> rewriteAsync((BoundAugmentedAssignmentStatementNode) node);
                case BLOCK_STATEMENT -> rewriteAsync((BoundBlockStatementNode) node);
                case EXPRESSION_STATEMENT -> rewriteAsync((BoundExpressionStatementNode) node);
                case FOR_LOOP_STATEMENT -> rewriteAsync((BoundForLoopStatementNode) node);
                case FOREACH_LOOP_STATEMENT -> rewriteAsync((BoundForEachLoopStatementNode) node);
                case IF_STATEMENT -> rewriteAsync((BoundIfStatementNode) node);
                case VARIABLE_DECLARATION -> rewriteAsync((BoundVariableDeclarationNode) node);
                case WHILE_LOOP_STATEMENT -> rewriteAsync((BoundWhileLoopStatementNode) node);
                case RETURN_STATEMENT -> rewriteAsync((BoundReturnStatementNode) node);
                case THROW_STATEMENT -> rewriteAsync((BoundThrowStatementNode) node);
                case TRY_STATEMENT -> rewriteAsync((BoundTryStatementNode) node);
                default -> throw new InternalException(String.format("Async %s not supported yet.", node.getNodeType()));
            }
        } else {
            processVariables(node);
            add(rewriteStatementSync(node));
        }
    }

    private BoundStatementNode rewriteStatementSync(BoundStatementNode node) {
        return switch (node.getNodeType()) {
            case BLOCK_STATEMENT -> rewriteSync((BoundBlockStatementNode) node);
            case IF_STATEMENT -> rewriteSync((BoundIfStatementNode) node);
            case FOR_LOOP_STATEMENT -> rewriteSync((BoundForLoopStatementNode) node);
            case FOREACH_LOOP_STATEMENT -> rewriteSync((BoundForEachLoopStatementNode) node);
            case WHILE_LOOP_STATEMENT -> rewriteSync((BoundWhileLoopStatementNode) node);
            case BREAK_STATEMENT -> rewriteSync((BoundBreakStatementNode) node);
            case CONTINUE_STATEMENT -> rewriteSync((BoundContinueStatementNode) node);
            case RETURN_STATEMENT -> rewriteSync((BoundReturnStatementNode) node);
            case TRY_STATEMENT -> rewriteSync((BoundTryStatementNode) node);
            case THROW_STATEMENT -> rewriteSync((BoundThrowStatementNode) node);
            default -> node;
        };
    }

    private BoundBlockStatementNode rewriteSync(BoundBlockStatementNode node) {
        return new BoundBlockStatementNode(node.statements.stream().map(this::rewriteStatementSync).toList());
    }

    private BoundIfStatementNode rewriteSync(BoundIfStatementNode node) {
        return new BoundIfStatementNode(
                node.condition,
                rewriteStatementSync(node.thenStatement),
                node.elseStatement != null ? rewriteStatementSync(node.elseStatement) : null,
                node.flow);
    }

    private BoundForLoopStatementNode rewriteSync(BoundForLoopStatementNode node) {
        frame = new SyncLoopFrame(frame);
        BoundStatementNode body = rewriteStatementSync(node.body);
        frame = frame.getParent();
        return node.withBody(body);
    }

    private BoundForEachLoopStatementNode rewriteSync(BoundForEachLoopStatementNode node) {
        frame = new SyncLoopFrame(frame);
        BoundStatementNode body = rewriteStatementSync(node.body);
        frame = frame.getParent();
        return node.withBody(body);
    }

    private BoundWhileLoopStatementNode rewriteSync(BoundWhileLoopStatementNode node) {
        frame = new SyncLoopFrame(frame);
        BoundStatementNode body = rewriteStatementSync(node.body);
        frame = frame.getParent();
        return new BoundWhileLoopStatementNode(node.condition, body);
    }

    private BoundStatementNode rewriteSync(BoundBreakStatementNode node) {
        LoopFrame loop = frame.getCurrentLoop();
        if (loop instanceof SyncLoopFrame) {
            return node;
        }

        AsyncLoopFrame asyncLoop = (AsyncLoopFrame) loop;
        if (!asyncLoop.usesGeneratorFrames) {
            List<BoundStatementNode> statements = new ArrayList<>();
            if (frame.isInsideAsyncCatchBlock()) {
                statements.add(new BoundGeneratorForgetException());
            }
            statements.add(new BoundSetGeneratorStateNode(asyncLoop.breakState));
            statements.add(new BoundGeneratorContinueNode());
            return new BoundBlockStatementNode(statements);
        } else {
            hasPendingJump = true;

            // if we are inside finally we are exiting, we have to jump to epilogue
            AsyncFinallyBlockFrame finallyFrame = frame.getCurrentFinallyFrame(asyncLoop);
            StateBoundary epilogue = finallyFrame != null ? finallyFrame.epilogueState : null;

            List<BoundStatementNode> statements = new ArrayList<>();
            if (frame.isInsideAsyncCatchBlock()) {
                statements.add(new BoundGeneratorForgetException());
            }
            statements.add(new BoundGeneratorJumpNode(asyncLoop.breakState, epilogue));
            statements.add(new BoundGeneratorContinueNode());
            return new BoundBlockStatementNode(statements);
        }
    }

    private BoundStatementNode rewriteSync(BoundContinueStatementNode node) {
        LoopFrame loop = frame.getCurrentLoop();
        if (loop instanceof SyncLoopFrame) {
            return node;
        }

        AsyncLoopFrame asyncLoop = (AsyncLoopFrame) loop;
        if (!asyncLoop.usesGeneratorFrames) {
            List<BoundStatementNode> statements = new ArrayList<>();
            if (frame.isInsideAsyncCatchBlock()) {
                statements.add(new BoundGeneratorForgetException());
            }
            statements.add(new BoundSetGeneratorStateNode(asyncLoop.continueState));
            statements.add(new BoundGeneratorContinueNode());
            return new BoundBlockStatementNode(statements);
        } else {
            hasPendingJump = true;

            // if we are inside finally we are exiting, we have to jump to epilogue
            AsyncFinallyBlockFrame finallyFrame = frame.getCurrentFinallyFrame(asyncLoop);
            StateBoundary epilogue = finallyFrame != null ? finallyFrame.epilogueState : null;

            List<BoundStatementNode> statements = new ArrayList<>();
            if (frame.isInsideAsyncCatchBlock()) {
                statements.add(new BoundGeneratorForgetException());
            }
            statements.add(new BoundGeneratorJumpNode(asyncLoop.continueState, epilogue));
            statements.add(new BoundGeneratorContinueNode());
            return new BoundBlockStatementNode(statements);
        }
    }

    private BoundStatementNode rewriteSync(BoundReturnStatementNode node) {
        boolean forgetException = false;
        StateBoundary pending = null;
        for (Frame current = frame; current != null; current = current.parent) {
            if (current instanceof AsyncTryBlockFrame tryFrame) {
                if (tryFrame.finallyBlock != null) {
                    pending = tryFrame.finallyBlock.finallyState;
                    break;
                }
            }
            if (current instanceof AsyncCatchBlockFrame catchFrame) {
                forgetException = true;
                if (catchFrame.finallyState != null) {
                    pending = catchFrame.finallyState;
                    break;
                }
            }
            if (current instanceof AsyncFinallyBlockFrame finallyFrame) {
                pending = finallyFrame.epilogueState;
                break;
            }
        }

        if (forgetException) {
            return new BoundBlockStatementNode(
                    List.of(
                            new BoundGeneratorForgetException(),
                            new BoundGeneratorReturnNode(node.expression, pending)));
        } else {
            return new BoundGeneratorReturnNode(node.expression, pending);
        }
    }

    private BoundTryStatementNode rewriteSync(BoundTryStatementNode node) {
        BoundBlockStatementNode tryBlock = rewriteSync(node.block);

        BoundBlockStatementNode catchBlock;
        if (node.catchBlock != null) {
            frame = new SyncCatchBlockFrame(frame);
            catchBlock = rewriteSync(node.catchBlock);
            frame = frame.getParent();
        } else {
            catchBlock = null;
        }

        BoundBlockStatementNode finallyBlock;
        if (node.finallyBlock != null) {
            finallyBlock = rewriteSync(node.finallyBlock);
        } else {
            finallyBlock = null;
        }

        return new BoundTryStatementNode(tryBlock, node.exceptionSymbol, catchBlock, finallyBlock);
    }

    private BoundStatementNode rewriteSync(BoundThrowStatementNode node) {
        if (node.expression != null) {
            return node;
        }

        if (frame instanceof SyncCatchBlockFrame) {
            return node;
        } else {
            return new BoundGeneratorRethrowNode();
        }
    }

    private void rewriteAsync(BoundBlockStatementNode node) {
        for (BoundStatementNode statement : node.statements) {
            rewriteStatement(statement);
        }
    }

    private void rewriteAsync(BoundExpressionStatementNode node) {
        BoundExpressionNode expression = rewriteExpression(node.expression);
        add(new BoundExpressionStatementNode(expression));
    }

    private void rewriteAsync(BoundIfStatementNode node) {
        // The test is stored before the generated if, outside the scope that
        // normally allocates pattern locals. Its branches run in separate states.
        for (SymbolRef ref : node.flow.allLocals()) {
            if (ref.get() instanceof LocalVariable local) {
                ref.set(new LiftedVariable(local));
            }
        }
        rewriteBranches(node.condition,
                () -> rewriteStatement(node.thenStatement),
                node.elseStatement == null ? null : () -> rewriteStatement(node.elseStatement));
    }

    private BoundExpressionNode rewriteAsync(BoundConditionalExpressionNode node) {
        if (node.type == SNull.instance) {
            // Both branches produce null. Preserve their effects without
            // creating a state-machine field for the synthetic null type.
            rewriteBranches(node.condition,
                    () -> evaluateForEffects(node.whenTrue),
                    () -> evaluateForEffects(node.whenFalse));
            return nullLiteral();
        }
        LiftedVariable result = new LiftedVariable(new LocalVariable(node.type));
        rewriteBranches(node.condition,
                () -> storeExpressionValue(result, node.whenTrue),
                () -> storeExpressionValue(result, node.whenFalse));
        return new BoundNameExpressionNode(result);
    }

    private void rewriteBranches(BoundExpressionNode test, Runnable thenBranch, @Nullable Runnable elseBranch) {
        LiftedVariable condition = new LiftedVariable(new LocalVariable(null, SBoolean.instance, null));
        storeExpressionValue(condition, test);

        StateBoundary original = currentBoundary;
        StateBoundary thenTempBoundary = newDetachedBoundary();
        StateBoundary elseTempBoundary = newDetachedBoundary();
        StateBoundary end = newDetachedBoundary();

        currentBoundary = thenTempBoundary;
        thenBranch.run();
        add(new BoundSetGeneratorStateNode(end));
        BoundBlockStatementNode thenBlock = new BoundBlockStatementNode(thenTempBoundary.statements);

        BoundBlockStatementNode elseBlock;
        if (elseBranch != null) {
            currentBoundary = elseTempBoundary;
            elseBranch.run();
            add(new BoundSetGeneratorStateNode(end));
            elseBlock = new BoundBlockStatementNode(elseTempBoundary.statements);
        } else {
            elseBlock = new BoundBlockStatementNode(List.of(new BoundSetGeneratorStateNode(end)));
        }

        original.statements.add(new BoundIfStatementNode(
                new BoundNameExpressionNode(condition),
                thenBlock,
                elseBlock,
                FallthroughFlow.EMPTY));

        currentBoundary = end;
        boundaries.add(end);
    }

    private void rewriteAsync(BoundVariableDeclarationNode node) {
        assert node.expression != null;
        assert node.type != null;
        assert isAsync(node.expression);

        BoundExpressionNode expression = rewriteExpression(node.expression);
        add(new BoundVariableDeclarationNode(
                node.type,
                node.name,
                expression,
                node.getRange()));
    }

    private void rewriteAsync(BoundForLoopStatementNode node) {
        LoopControlFlowVisitor visitor = new LoopControlFlowVisitor();
        node.body.accept(visitor);
        boolean hasBreak = visitor.hasBreak();
        boolean hasContinue = visitor.hasContinue();

        if (node.init != null) {
            rewriteStatement(node.init);
        }

        StateBoundary begin = newDetachedBoundary();
        StateBoundary cont = newDetachedBoundary();
        StateBoundary end = newDetachedBoundary();

        if (hasBreak) {
            enterInternalFrame();
            add(new BoundGeneratorPushStateNode(GeneratorStackEntryType.BREAK, end));
        }
        if (hasContinue) {
            enterInternalFrame();
            add(new BoundGeneratorPushStateNode(GeneratorStackEntryType.CONTINUE, cont));
        }

        add(new BoundSetGeneratorStateNode(begin));

        makeCurrent(begin);

        if (node.condition != null) {
            BoundExpressionNode expression = rewriteExpression(node.condition);
            expression = new BoundUnaryExpressionNode(
                    new BoundUnaryOperatorNode(SBoolean.NOT.value()),
                    expression);
            add(new BoundIfStatementNode(
                    expression,
                    new BoundBlockStatementNode(new BoundSetGeneratorStateNode(end), new BoundGeneratorContinueNode()),
                    FallthroughFlow.EMPTY));
        }

        frame = new AsyncLoopFrame(frame, hasBreak || hasContinue, end, cont);
        rewriteStatement(node.body);
        frame = frame.getParent();

        add(new BoundSetGeneratorStateNode(cont));

        makeCurrent(cont);
        if (node.update != null) {
            rewriteStatement(node.update);
        }

        add(new BoundSetGeneratorStateNode(begin));

        makeCurrent(end);
        if (hasBreak) {
            add(new BoundGeneratorPopPendingFinallyStateNode());
            leaveInternalFrame();
        }
        if (hasContinue) {
            add(new BoundGeneratorPopPendingFinallyStateNode());
            leaveInternalFrame();
        }
    }

    private void rewriteAsync(BoundForEachLoopStatementNode node) {
        BoundExpressionNode iterableExpression = rewriteExpression(node.iterable);
        LiftedVariable iterable = new LiftedVariable(new LocalVariable(null, node.iterable.type, null));
        LiftedVariable index = new LiftedVariable(node.index.asLocalVariable());
        LiftedVariable length = new LiftedVariable(node.length.asLocalVariable());
        LiftedVariable item;
        if (node.name.getSymbol() instanceof LiftedVariable lifted) {
            item = lifted;
        } else {
            item = new LiftedVariable((LocalVariable) node.name.getSymbol());
            node.name.symbolRef.set(item);
        }

        PropertyReference lengthProperty = MemberLookup.getProperties(iterable.getType()).stream()
                .filter(p -> !p.isStatic())
                .filter(p -> p.getName().equals("length"))
                .findFirst()
                .orElseThrow();
        add(new BoundVariableDeclarationNode(new BoundNameExpressionNode(iterable), iterableExpression));
        add(new BoundVariableDeclarationNode(new BoundNameExpressionNode(index), new BoundIntegerLiteralExpressionNode(0)));
        add(new BoundVariableDeclarationNode(
                new BoundNameExpressionNode(length),
                new BoundPropertyAccessExpressionNode(
                        new BoundNameExpressionNode(iterable),
                        lengthProperty,
                        new BoundPropertyTarget(
                                lengthProperty,
                                BoundPropertyTarget.AccessStrategy.DIRECT))));
        add(new BoundVariableDeclarationNode(new BoundNameExpressionNode(item)));

        StateBoundary begin = newDetachedBoundary();
        StateBoundary cont = newDetachedBoundary();
        StateBoundary end = newDetachedBoundary();
        add(new BoundSetGeneratorStateNode(begin));

        makeCurrent(begin);

        BoundExpressionNode condition = new BoundBinaryExpressionNode(
                new BoundNameExpressionNode(index),
                new BoundBinaryOperatorNode(SInt.GREATER_THAN_EQUALS.value()),
                new BoundNameExpressionNode(length));
        add(new BoundIfStatementNode(
                condition,
                new BoundBlockStatementNode(new BoundSetGeneratorStateNode(end), new BoundGeneratorContinueNode()),
                FallthroughFlow.EMPTY));

        add(new BoundAssignmentStatementNode(
                new BoundNameExpressionNode(item),
                new BoundAssignmentOperatorNode(AssignmentOperator.ASSIGNMENT),
                new BoundIndexExpressionNode(
                        new BoundNameExpressionNode(iterable),
                        new BoundNameExpressionNode(index),
                        iterable.getType().getIndexOperations().stream().filter(o -> o.indexType == SInt.instance).findFirst().orElseThrow())));

        frame = new AsyncLoopFrame(frame, false, end, cont);
        rewriteStatement(node.body);
        frame = frame.getParent();

        add(new BoundSetGeneratorStateNode(cont));

        makeCurrent(cont);
        add(new BoundPostfixStatementNode(
                BoundNodeType.INCREMENT_STATEMENT,
                new BoundNameExpressionNode(index),
                SInt.instance.increment()));

        add(new BoundSetGeneratorStateNode(begin));

        makeCurrent(end);
    }

    private void rewriteAsync(BoundWhileLoopStatementNode node) {
        StateBoundary begin = newBoundary();
        StateBoundary end = newDetachedBoundary();

        add(new BoundSetGeneratorStateNode(begin));
        currentBoundary = begin;

        BoundExpressionNode condition = rewriteExpression(node.condition);
        condition = new BoundUnaryExpressionNode(new BoundUnaryOperatorNode(SBoolean.NOT.value()), condition);
        add(new BoundIfStatementNode(
                condition,
                new BoundBlockStatementNode(new BoundSetGeneratorStateNode(end), new BoundGeneratorContinueNode()),
                FallthroughFlow.EMPTY));

        frame = new AsyncLoopFrame(frame, false, end, begin);
        rewriteStatement(node.body);
        frame = frame.getParent();

        add(new BoundSetGeneratorStateNode(begin));

        makeCurrent(end);
    }

    private void rewriteAsync(BoundThrowStatementNode node) {
        assert node.expression != null;
        add(new BoundThrowStatementNode(node.syntaxNode, rewriteExpression(node.expression)));
    }

    private void rewriteAsync(BoundReturnStatementNode node) {
        assert node.expression != null;

        BoundExpressionNode expression = rewriteExpression(node.expression);
        add(rewriteSync(new BoundReturnStatementNode(expression)));
    }

    private void rewriteAsync(BoundAssignmentStatementNode node) {
        BoundExpressionNode target = BoundAssignmentStatementNode.captureTarget(node.left, this::saveValue);
        assign(node.syntaxNode, target, rewriteExpression(node.right));
    }

    private void assign(AssignmentStatementNode syntax, BoundExpressionNode target, BoundExpressionNode value) {
        processVariables(target);
        add(new BoundAssignmentStatementNode(syntax, target, new BoundAssignmentOperatorNode(AssignmentOperator.ASSIGNMENT), value));
    }

    private void rewriteAsync(BoundAugmentedAssignmentStatementNode node) {
        BoundExpressionNode target = BoundAssignmentStatementNode.captureTarget(node.left, this::saveValue);
        if (node.assignmentOperator.operator == AssignmentOperator.NULL_COALESCING_ASSIGNMENT) {
            rewriteBranches(isNull(target), () -> assign(node.syntaxNode, target, rewriteExpression(node.right)), null);
            return;
        }

        // Read the old value before the right side can suspend. Apply the original
        // compound operation (including reboxing) to that saved value, then write it back.
        BoundExpressionNode previous = saveValue(target);
        BoundExpressionNode right = rewriteExpression(node.right);
        add(new BoundAugmentedAssignmentStatementNode(
                node.syntaxNode, previous, node.assignmentOperator, node.operation, right));
        assign(node.syntaxNode, target, previous);
    }

    private void rewriteAsync(BoundTryStatementNode node) {
        hasFinallyBlocks |= node.finallyBlock != null;

        if (node.catchBlock != null && node.finallyBlock == null) {
            rewriteTryCatch(node);
        } else if (node.catchBlock == null && node.finallyBlock != null) {
            rewriteTryFinally(node);
        } else {
            rewriteTryCatchFinally(node);
        }
    }

    private void rewriteTryCatch(BoundTryStatementNode node) {
        assert node.catchBlock != null;

        if (node.exceptionSymbol != null) {
            Variable variable = node.exceptionSymbol.symbolRef.asVariable();
            node.exceptionSymbol.symbolRef.set(new AsyncExceptionVariable(variable));
        }

        StateBoundary catchBlockState = newDetachedBoundary();
        StateBoundary endState = newDetachedBoundary();
        AsyncCatchBlockFrame catchFrame = new AsyncCatchBlockFrame(frame, catchBlockState);
        frame = new AsyncTryBlockFrame(frame, catchFrame);
        StateBoundary tryBlockState = newDetachedBoundary();

        add(new BoundSetGeneratorStateNode(tryBlockState));
        makeCurrent(tryBlockState);

        rewriteStatement(node.block);
        add(new BoundSetGeneratorStateNode(endState));

        frame = frame.getParent();

        makeCurrent(catchBlockState);
        frame = catchFrame;
        rewriteStatement(node.catchBlock);
        frame = frame.getParent();
        add(new BoundGeneratorForgetException());
        add(new BoundSetGeneratorStateNode(endState));

        makeCurrent(endState);
    }

    private void rewriteTryFinally(BoundTryStatementNode node) {
        assert node.finallyBlock != null;

        StateBoundary finallyBlockState = newDetachedBoundary();
        StateBoundary finallyEpilogueState = new StateBoundary(null);
        StateBoundary endState = newDetachedBoundary();
        AsyncFinallyBlockFrame finallyFrame = new AsyncFinallyBlockFrame(frame, finallyBlockState, finallyEpilogueState);
        frame = new AsyncTryBlockFrame(frame, finallyFrame);
        StateBoundary tryBlockState = newDetachedBoundary();

        add(new BoundSetGeneratorStateNode(tryBlockState));
        makeCurrent(tryBlockState);

        enterInternalFrame();
        add(new BoundGeneratorPushStateNode(GeneratorStackEntryType.FINALLY, finallyBlockState));
        rewriteStatement(node.block);
        add(new BoundSetGeneratorStateNode(finallyBlockState));

        frame = frame.getParent();

        makeCurrent(finallyBlockState);
        frame = finallyFrame;
        rewriteStatement(node.finallyBlock);
        frame = frame.getParent();
        add(new BoundSetGeneratorStateNode(finallyEpilogueState));

        makeCurrent(finallyEpilogueState);
        add(new BoundGeneratorFinallyEpilogueNode(
                endState,
                finallyFrame.getParent().getClosestCatchOrFinallyOrEpilogue()));
        leaveInternalFrame();

        makeCurrent(endState);
    }

    private void rewriteTryCatchFinally(BoundTryStatementNode node) {
        assert node.catchBlock != null;
        assert node.finallyBlock != null;

        if (node.exceptionSymbol != null) {
            Variable variable = node.exceptionSymbol.symbolRef.asVariable();
            node.exceptionSymbol.symbolRef.set(new AsyncExceptionVariable(variable));
        }

        StateBoundary catchBlockState = newDetachedBoundary();
        StateBoundary finallyBlockState = newDetachedBoundary();
        StateBoundary finallyEpilogueState = new StateBoundary(null);
        StateBoundary endState = newDetachedBoundary();
        AsyncCatchBlockFrame catchFrame = new AsyncCatchBlockFrame(frame, catchBlockState, finallyBlockState);
        AsyncFinallyBlockFrame finallyFrame = new AsyncFinallyBlockFrame(frame, finallyBlockState, finallyEpilogueState);

        frame = new AsyncTryBlockFrame(frame, catchFrame, finallyFrame);
        StateBoundary tryBlockState = newDetachedBoundary();

        add(new BoundSetGeneratorStateNode(tryBlockState));
        makeCurrent(tryBlockState);

        enterInternalFrame();
        add(new BoundGeneratorPushStateNode(GeneratorStackEntryType.FINALLY, finallyBlockState));
        rewriteStatement(node.block);
        add(new BoundSetGeneratorStateNode(finallyBlockState));

        frame = frame.getParent();

        makeCurrent(catchBlockState);
        frame = catchFrame;
        rewriteStatement(node.catchBlock);
        frame = frame.getParent();
        add(new BoundGeneratorForgetException());
        add(new BoundSetGeneratorStateNode(finallyBlockState));

        makeCurrent(finallyBlockState);
        frame = finallyFrame;
        rewriteStatement(node.finallyBlock);
        frame = frame.getParent();
        add(new BoundSetGeneratorStateNode(finallyEpilogueState));

        makeCurrent(finallyEpilogueState);
        add(new BoundGeneratorFinallyEpilogueNode(
                endState,
                finallyFrame.getParent().getClosestCatchOrFinallyOrEpilogue()));
        leaveInternalFrame();

        makeCurrent(endState);
    }

    private BoundExpressionNode rewriteExpression(BoundExpressionNode node) {
        if (isAsync(node)) {
            return switch (node.getNodeType()) {
                case THROW_EXPRESSION -> rewriteAsync((BoundThrowExpressionNode) node);
                case AWAIT_EXPRESSION -> rewriteAsync((BoundAwaitExpressionNode) node);
                case CONDITIONAL_EXPRESSION -> rewriteAsync((BoundConditionalExpressionNode) node);
                case PARENTHESIZED_EXPRESSION -> rewriteAsync((BoundParenthesizedExpressionNode) node);
                case BINARY_EXPRESSION -> rewriteAsync((BoundBinaryExpressionNode) node);
                case COLLECTION_EXPRESSION -> rewriteAsync((BoundCollectionExpressionNode) node);
                case OBJECT_CREATION_EXPRESSION -> rewriteAsync((BoundObjectCreationExpressionNode) node);
                case INDEX_EXPRESSION -> rewriteAsync((BoundIndexExpressionNode) node);
                case OBJECT_INVOCATION -> rewriteAsync((BoundObjectInvocationExpression) node);
                case FUNCTION_INVOCATION -> rewriteAsync((BoundFunctionInvocationExpression) node);
                case IS_EXPRESSION -> rewriteAsync((BoundIsExpressionNode) node);
                case PROPERTY_ACCESS_EXPRESSION -> rewriteAsync((BoundPropertyAccessExpressionNode) node);
                case METHOD_INVOCATION_EXPRESSION -> rewriteAsync((BoundMethodInvocationExpressionNode) node);
                case UNARY_EXPRESSION -> rewriteAsync((BoundUnaryExpressionNode) node);
                case IMPLICIT_CAST -> rewriteAsync((BoundImplicitCastExpressionNode) node);
                case CONVERSION -> rewriteAsync((BoundConversionNode) node);
                default -> throw new InternalException(String.format("Async %s not supported yet.", node.getNodeType()));
            };
        } else {
            processVariables(node);
            return node;
        }
    }

    private BoundExpressionNode rewriteAsync(BoundThrowExpressionNode node) {
        return new BoundThrowExpressionNode(node.syntaxNode, rewriteExpression(node.expression));
    }

    private BoundExpressionNode rewriteAsync(BoundAwaitExpressionNode node) {
        // The operand can use locals declared before a previous suspension.
        BoundExpressionNode future = rewriteExpression(node.expression);
        StateBoundary boundary = newBoundary();
        add(new BoundGeneratorAwaitTransitionNode(future, boundary, frame.getClosestCatchOrFinallyEpilogue()));
        currentBoundary = boundary;

        return new BoundGeneratorGetValueNode(node.type);
    }

    public BoundExpressionNode rewriteAsync(BoundParenthesizedExpressionNode node) {
        return rewriteExpression(node.inner);
    }

    private BoundNullExpressionNode nullLiteral() {
        return new BoundNullExpressionNode(new NullExpressionNode(Token.MISSING));
    }

    private BoundExpressionNode isNull(BoundExpressionNode expression) {
        return new BoundBinaryExpressionNode(
                expression,
                new BoundBinaryOperatorNode(SReferenceType.referenceEquals()),
                nullLiteral());
    }

    private BoundExpressionNode rewriteAsync(BoundBinaryExpressionNode node) {
        if (node.operator.operation.getOperator() == BinaryOperator.NULL_COALESCING) {
            if (!isAsync(node.right)) {
                // The regular operator already guards a synchronous fallback.
                return new BoundBinaryExpressionNode(
                        rewriteExpression(node.left), node.operator, rewriteExpression(node.right));
            }
            // Keep the fallback inside the null branch, including all its awaits.
            LiftedVariable result = new LiftedVariable(new LocalVariable(node.type));
            storeExpressionValue(result, node.left);
            BoundNameExpressionNode value = new BoundNameExpressionNode(result);
            rewriteBranches(isNull(value), () -> add(new BoundAssignmentStatementNode(
                    value, new BoundAssignmentOperatorNode(AssignmentOperator.ASSIGNMENT), rewriteExpression(node.right))), null);
            return value;
        }

        // A null literal in a comparison has no JVM type for a lifted field.
        return new BoundBinaryExpressionNode(saveValue(node.left), node.operator, saveValue(node.right));
    }

    private BoundExpressionNode rewriteAsync(BoundObjectCreationExpressionNode node) {
        // Finish the arguments before NEW. An uninitialized JVM reference
        // cannot cross a suspension point.
        return new BoundObjectCreationExpressionNode(
                node.syntaxNode, node.typeNode, node.constructor, rewriteArguments(node.arguments));
    }

    private BoundExpressionNode rewriteAsync(BoundIsExpressionNode node) {
        return new BoundIsExpressionNode(node.syntaxNode, rewriteExpression(node.expression), node.pattern);
    }

    private BoundExpressionNode rewriteAsync(BoundPropertyAccessExpressionNode node) {
        return new BoundPropertyAccessExpressionNode(
                node.syntaxNode, rewriteExpression(node.callee), node.property, node.target);
    }

    private BoundExpressionNode rewriteAsync(BoundIndexExpressionNode node) {
        return BoundAssignmentStatementNode.captureTarget(node, this::saveValue);
    }

    private BoundExpressionNode rewriteAsync(BoundObjectInvocationExpression node) {
        return new BoundObjectInvocationExpression(
                saveValue(node.callee), node.callableType, rewriteArguments(node.arguments), node.getRange());
    }

    private BoundExpressionNode rewriteAsync(BoundFunctionInvocationExpression node) {
        return new BoundFunctionInvocationExpression(
                node.syntaxNode, node.functionNode, node.type, rewriteArguments(node.arguments), node.refVariables, node.getRange());
    }

    private BoundExpressionNode rewriteAsync(BoundMethodInvocationExpressionNode node) {
        BoundExpressionNode receiver = node.objectReference instanceof BoundStaticReferenceExpression ?
                node.objectReference : saveValue(node.objectReference);
        return new BoundMethodInvocationExpressionNode(
                node.syntaxNode, receiver, node.method, node.typeArguments, rewriteArguments(node.arguments),
                node.refVariables, node.target, node.getRange());
    }

    private BoundCollectionExpressionNode rewriteAsync(BoundCollectionExpressionNode node) {
        return new BoundCollectionExpressionNode(node.syntaxNode, node.type, rewriteValues(node.list), node.getRange());
    }

    private BoundArgumentsListNode rewriteArguments(BoundArgumentsListNode node) {
        return new BoundArgumentsListNode(node.syntaxNode, rewriteValues(node.arguments));
    }

    private List<BoundExpressionNode> rewriteValues(List<BoundExpressionNode> values) {
        // Evaluate once, left to right. Only values preceding another await
        // need storage in the state machine.
        int lastAwait = values.size() - 1;
        while (lastAwait >= 0 && !isAsync(values.get(lastAwait))) {
            lastAwait--;
        }
        List<BoundExpressionNode> arguments = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            BoundExpressionNode argument = values.get(i);
            if (argument instanceof BoundRefArgumentExpressionNode) {
                arguments.add(argument);
            } else if (i < lastAwait) {
                arguments.add(saveValue(argument));
            } else {
                arguments.add(rewriteExpression(argument));
            }
        }
        // Ref holders are created at the call site. Check their backing locals
        // in the final state, after all arguments have been rewritten.
        for (BoundExpressionNode argument : arguments) {
            if (argument instanceof BoundRefArgumentExpressionNode) {
                processVariables(argument);
            }
        }
        return arguments;
    }

    private void evaluateForEffects(BoundExpressionNode expression) {
        BoundExpressionNode value = rewriteExpression(expression);
        if (!(value instanceof BoundNullExpressionNode)) {
            add(new BoundExpressionStatementNode(value));
        }
    }

    private BoundExpressionNode saveValue(BoundExpressionNode expression) {
        if (expression.type == SNull.instance) {
            evaluateForEffects(expression);
            return nullLiteral();
        }
        LiftedVariable variable = new LiftedVariable(new LocalVariable(expression.type));
        storeExpressionValue(variable, expression);
        return new BoundNameExpressionNode(variable);
    }

    private BoundExpressionNode rewriteAsync(BoundUnaryExpressionNode node) {
        LiftedVariable variable = new LiftedVariable(new LocalVariable(null, node.operand.type, null));
        storeExpressionValue(variable, node.operand);
        return new BoundUnaryExpressionNode(
                node.syntaxNode,
                node.operator,
                new BoundNameExpressionNode(variable));
    }

    private BoundExpressionNode rewriteAsync(BoundImplicitCastExpressionNode node) {
        return new BoundImplicitCastExpressionNode(rewriteExpression(node.operand), node.operation, node.getRange());
    }

    private BoundExpressionNode rewriteAsync(BoundConversionNode node) {
        if (node.expression instanceof BoundMethodGroupExpressionNode group) {
            // Only the receiver is a value. The conversion needs the method group to bind it.
            BoundMethodGroupExpressionNode rewritten = new BoundMethodGroupExpressionNode(
                    group.syntaxNode, rewriteExpression(group.callee), group.candidates, group.method, group.access);
            return new BoundConversionNode(rewritten, node.conversionInfo, node.type, node.getRange());
        }

        // A throw expression has no value to spill into a state-machine field.
        return new BoundConversionNode(rewriteExpression(node.expression), node.conversionInfo, node.type, node.getRange());
    }

    private void storeExpressionValue(LiftedVariable variable, BoundExpressionNode expression) {
        if (isAsync(expression)) {
            BoundExpressionNode result = rewriteExpression(expression);
            add(new BoundVariableDeclarationNode(new BoundNameExpressionNode(variable), result));
        } else {
            processVariables(expression);
            add(new BoundVariableDeclarationNode(new BoundNameExpressionNode(variable), expression));
        }
    }

    private void processVariables(BoundNode node) {
        markVariableDeclarations(node);
        liftCrossBoundaryVariables(node);
    }

    private void markVariableDeclarations(BoundNode node) {
        node.accept(new BinderTreeVisitor() {

            @Override
            public void explicitVisit(BoundLambdaExpressionNode node) {
                // don't jump inside
            }

            @Override
            public void visit(BoundVariableDeclarationNode node) {
                if (node.name.getSymbol() instanceof LocalVariable local) {
                    local.setGeneratorState(currentBoundary);
                }
            }

            @Override
            public void visit(BoundForEachLoopStatementNode node) {
                if (node.name.getSymbol() instanceof LocalVariable local) {
                    local.setGeneratorState(currentBoundary);
                }
            }

            @Override
            public void visit(BoundDeclarationPatternNode node) {
                if (node.symbolNode.symbolRef.get() instanceof LocalVariable local) {
                    local.setGeneratorState(currentBoundary);
                }
            }

            @Override
            public void visit(BoundTryStatementNode node) {
                if (node.exceptionSymbol == null) {
                    return;
                }

                if (node.exceptionSymbol.symbolRef.get() instanceof LocalVariable local) {
                    local.setGeneratorState(currentBoundary);
                }
            }
        });
    }

    private void liftCrossBoundaryVariables(BoundNode node) {
        node.accept(new BinderTreeVisitor() {

            @Override
            public void explicitVisit(BoundLambdaExpressionNode node) {
                // don't jump inside
            }

            @Override
            public void visit(BoundNameExpressionNode node) {
                if (node.getSymbol() instanceof LocalVariable local) {
                    if (local.getGeneratorState() != currentBoundary) {
                        LiftedVariable lifted = new LiftedVariable(local);
                        node.symbolRef.set(lifted);
                    }
                }
            }
        });
    }

    private void add(BoundStatementNode statement) {
        currentBoundary.statements.add(statement);
    }

    private StateBoundary newDetachedBoundary() {
        //return new StateBoundary(frame.getClosestTryCatchFinallyState());
        return new StateBoundary(frame.getClosestCatchOrFinallyOrEpilogue());
    }

    private StateBoundary newBoundary() {
        // TODO: if prev.statements.size = 0, reuse?
        StateBoundary boundary = newDetachedBoundary();
        boundaries.add(boundary);
        return boundary;
    }

    private void makeCurrent(StateBoundary boundary) {
        currentBoundary = boundary;
        boundaries.add(boundary);
    }

    private boolean isAsync(BoundNode node) {
        AwaitVisitor visitor = new AwaitVisitor();
        node.accept(visitor);
        return visitor.isAsync();
    }

    private void enterInternalFrame() {
        currentInternalFrames++;
        maxInternalFrames = Math.max(maxInternalFrames, currentInternalFrames);
    }

    private void leaveInternalFrame() {
        currentInternalFrames--;
        if (currentInternalFrames < 0) {
            throw new InternalException();
        }
    }

    private static abstract class Frame {

        public final @Nullable Frame parent;

        protected Frame(@Nullable Frame parent) {
            this.parent = parent;
        }

        public Frame getParent() {
            return Objects.requireNonNull(parent);
        }

        public StateBoundary getClosestCatchOrFinallyEpilogue() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof AsyncCatchBlockFrame catchFrame && catchFrame.finallyState != null) {
                    return catchFrame.finallyState;
                }
                if (frame instanceof AsyncTryBlockFrame tryFrame && tryFrame.catchBlock != null) {
                    return tryFrame.catchBlock.catchState;
                }
                if (frame instanceof AsyncFinallyBlockFrame finallyFrame) {
                    return finallyFrame.epilogueState;
                }
            }
            throw new InternalException();
        }

        public StateBoundary getClosestCatchOrFinallyOrEpilogue() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof AsyncCatchBlockFrame catchFrame && catchFrame.finallyState != null) {
                    return catchFrame.finallyState;
                }
                if (frame instanceof AsyncTryBlockFrame tryFrame) {
                    if (tryFrame.catchBlock != null) {
                        return tryFrame.catchBlock.catchState;
                    }
                    if (tryFrame.finallyBlock != null) {
                        return tryFrame.finallyBlock.finallyState;
                    }
                }
                if (frame instanceof AsyncFinallyBlockFrame finallyFrame) {
                    return finallyFrame.epilogueState;
                }
            }
            throw new InternalException();
        }

        public StateBoundary getClosestTryCatchFinallyState() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof AsyncTryBlockFrame tryFrame) {
                    if (tryFrame.catchBlock != null) {
                        return tryFrame.catchBlock.catchState;
                    }
                    if (tryFrame.finallyBlock != null) {
                        return tryFrame.finallyBlock.finallyState;
                    }
                }
                if (frame instanceof AsyncFinallyBlockFrame finallyFrame) {
                    return finallyFrame.epilogueState;
                }
            }
            throw new InternalException();
        }

        public @Nullable StateBoundary getCurrentFinallyState() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof AsyncTryFinallyBlockFrame asyncTryFinallyBlockFrame) {
                    return asyncTryFinallyBlockFrame.finallyState;
                }
            }
            return null;
        }

        public @Nullable AsyncFinallyBlockFrame getCurrentFinallyFrame(Frame stop) {
            for (Frame frame = this; frame != stop; frame = frame.getParent()) {
                if (frame instanceof AsyncFinallyBlockFrame finallyBlockFrame) {
                    return finallyBlockFrame;
                }
            }
            return null;
        }

        public LoopFrame getCurrentLoop() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof LoopFrame loop) {
                    return loop;
                }
            }
            throw new InternalException();
        }

        public boolean isInsideAsyncCatchBlock() {
            for (Frame frame = this; frame != null; frame = frame.parent) {
                if (frame instanceof AsyncCatchBlockFrame) {
                    return true;
                }
            }
            return false;
        }
    }

    private static abstract class LoopFrame extends Frame {
        protected LoopFrame(Frame parent) {
            super(parent);
        }
    }

    private static class SyncLoopFrame extends LoopFrame {
        public SyncLoopFrame(Frame parent) {
            super(parent);
        }
    }

    private static class AsyncLoopFrame extends LoopFrame {

        // if loop has try-statement with break/continue, with finally block
        public final boolean usesGeneratorFrames;
        public final StateBoundary breakState;
        public final StateBoundary continueState;

        public AsyncLoopFrame(Frame parent, boolean usesGeneratorFrames, StateBoundary breakState, StateBoundary continueState) {
            super(parent);
            this.usesGeneratorFrames = usesGeneratorFrames;
            this.breakState = breakState;
            this.continueState = continueState;
        }
    }

    private static class AsyncTryBlockFrame extends Frame {

        public final @Nullable AsyncCatchBlockFrame catchBlock;
        public final @Nullable AsyncFinallyBlockFrame finallyBlock;

        public AsyncTryBlockFrame(Frame parent, AsyncCatchBlockFrame catchBlock) {
            super(parent);
            this.catchBlock = catchBlock;
            this.finallyBlock = null;
        }

        public AsyncTryBlockFrame(Frame parent, AsyncFinallyBlockFrame finallyBlock) {
            super(parent);
            this.catchBlock = null;
            this.finallyBlock = finallyBlock;
        }

        public AsyncTryBlockFrame(Frame parent, AsyncCatchBlockFrame catchBlock, AsyncFinallyBlockFrame finallyBlock) {
            super(parent);
            this.catchBlock = catchBlock;
            this.finallyBlock = finallyBlock;
        }
    }

    private static class AsyncCatchBlockFrame extends Frame {

        public final StateBoundary catchState;
        public final @Nullable StateBoundary finallyState;

        public AsyncCatchBlockFrame(Frame parent, StateBoundary catchState) {
            super(parent);
            this.catchState = catchState;
            this.finallyState = null;
        }

        public AsyncCatchBlockFrame(Frame parent, StateBoundary catchState, StateBoundary finallyState) {
            super(parent);
            this.catchState = catchState;
            this.finallyState = finallyState;
        }
    }

    private static class AsyncTryFinallyBlockFrame extends Frame {

        public final StateBoundary finallyState;
        public final StateBoundary epilogueState;

        public AsyncTryFinallyBlockFrame(Frame parent, StateBoundary finallyState, StateBoundary epilogueState) {
            super(parent);
            this.finallyState = finallyState;
            this.epilogueState = epilogueState;
        }
    }

    private static class AsyncFinallyBlockFrame extends Frame {

        public final StateBoundary finallyState;
        public final StateBoundary epilogueState;

        public AsyncFinallyBlockFrame(Frame parent, StateBoundary finallyState, StateBoundary epilogueState) {
            super(parent);
            this.finallyState = finallyState;
            this.epilogueState = epilogueState;
        }
    }

    private static class SyncCatchBlockFrame extends Frame {
        public SyncCatchBlockFrame(Frame parent) {
            super(parent);
        }
    }

    private static class FunctionFrame extends Frame {
        public FunctionFrame() {
            super(null);
        }
    }
}