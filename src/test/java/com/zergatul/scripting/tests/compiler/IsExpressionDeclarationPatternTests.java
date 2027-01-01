package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.AsyncRunnable;
import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.FutureHelper;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.compiler.helpers.Run;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class IsExpressionDeclarationPatternTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.futures = new FutureHelper();
        ApiRoot.run = new Run();
    }

    @Test
    public void typeCheckAsArgumentTest() {
        compile(ApiRoot.class, """
                function yes(value: boolean): boolean = value;
                let value: Java::java.lang.Object = "hello";
                if (yes(yes(value is string))) { stringStorage.add("matched"); }
                boolStorage.add(value is int);
                boolStorage.add(yes(value is not long));
                boolStorage.add(123L is long);
                """).run();
        Assertions.assertEquals(List.of("matched"), ApiRoot.stringStorage.list);
        Assertions.assertEquals(List.of(false, true, true), ApiRoot.boolStorage.list);
    }

    @Test
    public void voidPatternInputTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                function g(): void {}
                let missing = ⟦g()⟧ is null;
                let match = ⟪g()⟫ is "ore";
                if (⸨g()⸩ is not int) {}
                if (⟬boolStorage.add(true)⟭ is string text) { stringStorage.add(text); }
                """,
                new MarkedDiagnostic("⟦⟧", BinderErrors.VoidPatternInput),
                new MarkedDiagnostic("⟪⟫", BinderErrors.VoidPatternInput),
                new MarkedDiagnostic("⸨⸩", BinderErrors.VoidPatternInput),
                new MarkedDiagnostic("⟬⟭", BinderErrors.VoidPatternInput));
    }

    @Test
    public void untypedPatternInputTest() {
        for (String statement : List.of(
                "let result = ⟦g⟧ is null;",
                "if (⟦intStorage.add⟧ is not string) {}",
                "if (⟦(x => x)⟧ is int number) { intStorage.add(number); }",
                "let result = ⟦[]⟧ is int[];")) {
            comparator.assertDiagnostics(ApiRoot.class, "function g(): void {} " + statement,
                    new MarkedDiagnostic("⟦⟧", BinderErrors.RuntimeOperandNeedsType));
        }
    }

    @Test
    public void typedPatternInputTest() {
        compile(ApiRoot.class, """
                function g(): void {}
                let action: () => void = g;
                let identity: int => int = x => x;
                let values: int[] = [];
                boolStorage.add(action is not null);
                boolStorage.add(identity is not null);
                boolStorage.add(values is int[]);
                boolStorage.add(null is null);
                """).run();
        Assertions.assertEquals(List.of(true, true, true, true), ApiRoot.boolStorage.list);
    }

    @Test
    public void declarationWithoutScopeTest() {
        for (String code : List.of(
                "let result = 1 is int number;",
                "boolStorage.add(1 is int number);",
                "boolStorage.add(1 is not int number);",
                "function yes(b: boolean): boolean = b; if (yes(yes(1 is int number))) {}",
                "function check(): boolean { return 1 is int number; }",
                "let check: () => boolean = () => 1 is int number;",
                "if ((1 is int number) == true) {}",
                "if (1 is not int number) {}",
                "if (!(1 is int number)) {}",
                "if (true && (1 is not int number)) {} else {}",
                "if ((1 is int number && true) || false) {}",
                "while (1 is int number) { break; }",
                "let result = (1 is int number) ? 1 : 0;")) {
            int position = code.indexOf("number");
            comparator.assertEquals(
                    List.of(new DiagnosticMessage(
                            BinderErrors.PatternVariableWithoutScope,
                            new SingleLineTextRange(1, position + 1, position, 6),
                            "number")),
                    getDiagnostics(ApiRoot.class, code));
        }
    }

    @Test
    public void invalidConditionReportsEachPatternOnceTest() {
        var diagnostics = getDiagnostics(ApiRoot.class, "if ((1 is int a || 2 is int b) && 5) {}");
        Assertions.assertEquals(
                List.of(BinderErrors.PatternVariableWithoutScope.code(), BinderErrors.PatternVariableWithoutScope.code(),
                        BinderErrors.BinaryOperatorNotDefined.code()),
                diagnostics.stream().map(d -> d.code).toList());

        diagnostics = getDiagnostics(ApiRoot.class, "if (!boolStorage.add(1 is int a)) {}");
        Assertions.assertEquals(
                List.of(BinderErrors.PatternVariableWithoutScope.code(), BinderErrors.UnaryOperatorNotDefined.code()),
                diagnostics.stream().map(d -> d.code).toList());
    }

    @Test
    public void boxedBooleanConditionTest() {
        compile(ApiRoot.class, """
                import java.lang.Boolean;
                let value: Java::java.lang.Object = "hello";
                if (value is string unused && Boolean::valueOf(true)) {}
                if (value is string first && Boolean::valueOf(true)) {
                    stringStorage.add(first);
                }
                if (Boolean::valueOf(false) || value is not string second) { return; }
                stringStorage.add(second.toUpper());
                """).run();
        Assertions.assertEquals(List.of("hello", "HELLO"), ApiRoot.stringStorage.list);
    }

    @Test
    public void invalidOperandPreservesPatternScopeTest() {
        for (String code : List.of(
                "if (1 is int n && n > 0) { intStorage.add(n); }",
                "if (!(1 is int n && missing)) {} else { intStorage.add(n); }")) {
            var diagnostics = getDiagnostics(ApiRoot.class, code);
            Assertions.assertEquals(List.of(BinderErrors.NameDoesNotExist.code()),
                    diagnostics.stream().map(d -> d.code).toList(), code);
        }
    }

    @Test
    public void unusedDeclarationWithScopeTest() {
        compile(ApiRoot.class, """
                if (1 is int first && 2L is long second) {}
                if (1 is not int third) {} else {}
                if (1 is not int fourth || 2 is not int fifth) { return; }
                boolStorage.add(true);
                """).run();
        Assertions.assertEquals(List.of(true), ApiRoot.boolStorage.list);
    }

    @Test
    public void invocationDoesNotExposePatternVariableTest() {
        var diagnostics = getDiagnostics(ApiRoot.class, """
                function yes(value: boolean): boolean = value;
                if (yes("hello" is string text)) { stringStorage.add(text); }
                """);
        Assertions.assertEquals(
                List.of(BinderErrors.PatternVariableWithoutScope.code(), BinderErrors.NameDoesNotExist.code()),
                diagnostics.stream().map(d -> d.code).toList());
    }

    @Test
    public void capturedPatternVariableTest() {
        compile(ApiRoot.class, """
                let x: Java::java.lang.Object = "abc";
                if (x is string text) {
                    run.once(() => { stringStorage.add(text); });
                }
                if (x is not string other) { return; }
                run.once(() => { stringStorage.add(other.toUpper()); });
                """).run();
        Assertions.assertEquals(List.of("abc", "ABC"), ApiRoot.stringStorage.list);
    }

    @Test
    public void asyncCapturedPatternVariableTest() {
        var future = compileAsync(ApiRoot.class, """
                let x: Java::java.lang.Object = "abc";
                if (x is string first) { run.once(() => { stringStorage.add(first); }); }
                if (x is string unused) { await futures.create(); }
                if (x is string text) {
                    await futures.create();
                    run.once(() => { stringStorage.add(text.toUpper()); });
                }
                """).run();
        Assertions.assertEquals(List.of("abc"), ApiRoot.stringStorage.list);
        ApiRoot.futures.get(0).complete(null);
        ApiRoot.futures.get(1).complete(null);
        future.join();
        Assertions.assertEquals(List.of("abc", "ABC"), ApiRoot.stringStorage.list);
    }

    @Test
    public void ifStatementTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is string str) {
                    stringStorage.add(str);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementTest2() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is not string str) {
                } else {
                    stringStorage.add(str);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementTest3() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (!(x is string str)) {
                } else {
                    stringStorage.add(str);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementTest4() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (!!(x is string str)) {
                    stringStorage.add(str);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementAndTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let o1: Object = "hello";
                let o2: Object = 123;
                if (o1 is string str && o2 is int i) {
                    stringStorage.add(str);
                    intStorage.add(i);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementOrTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let o1: Object = "hello";
                let o2: Object = 123;
                if (o1 is not string str || o2 is not int i) {
                } else {
                    stringStorage.add(str);
                    intStorage.add(i);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementScopeTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is string str) {
                } else {
                    stringStorage.add(str);
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(6, 23, 118, 3),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void ifStatementScopeTest2() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is not string str) {
                    stringStorage.add(str);
                } else {
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(5, 23, 113, 3),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void ifStatementAndScopeTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let o1: Object = "hello";
                let o2: Object = 123;
                if (o1 is not string str && o2 is not int i) {
                    stringStorage.add(str);
                    intStorage.add(i);
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.PatternVariableWithoutScope,
                                new SingleLineTextRange(5, 22, 108, 3),
                                "str"),
                        new DiagnosticMessage(
                                BinderErrors.PatternVariableWithoutScope,
                                new SingleLineTextRange(5, 43, 129, 1),
                                "i"),
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(6, 23, 156, 3),
                                "str"),
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(7, 20, 181, 1),
                                "i")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void ifStatementOrScopeTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let o1: Object = "hello";
                let o2: Object = 123;
                if (o1 is string str || o2 is int i) {
                    stringStorage.add(str);
                    intStorage.add(i);
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.PatternVariableWithoutScope,
                                new SingleLineTextRange(5, 18, 104, 3),
                                "str"),
                        new DiagnosticMessage(
                                BinderErrors.PatternVariableWithoutScope,
                                new SingleLineTextRange(5, 35, 121, 1),
                                "i"),
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(6, 23, 148, 3),
                                "str"),
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(7, 20, 173, 1),
                                "i")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void ifStatementVariableFallthroughTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is not string str) {
                    return;
                }
                stringStorage.add(str);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello"));
    }

    @Test
    public void ifStatementVariableFallthroughTest2() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is string str) {
                    stringStorage.add(str);
                } else {
                    return;
                }
                stringStorage.add(str);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("hello", "hello"));
    }

    @Test
    public void ifStatementVariableFallthroughScopeTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is string str) {
                    return;
                }
                stringStorage.add(str);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(7, 19, 119, 3),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void ifStatementVariableFallthroughScopeTest2() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let x: Object = "hello";
                if (x is not string str) {
                } else {
                    return;
                }
                stringStorage.add(str);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.NameDoesNotExist,
                                new SingleLineTextRange(8, 19, 132, 3),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void asyncTest1() {
        String code = """
                await futures.create();
                let x = "123";
                if (x is string str) {
                    stringStorage.add(str);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(ApiRoot.stringStorage.list.isEmpty());

        ApiRoot.futures.get(0).complete(null);

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("123"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void asyncTest2() {
        String code = """
                await futures.create();
                let x = "123";
                if (x is string str) {
                    await futures.create();
                    stringStorage.add(str);
                }
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(ApiRoot.stringStorage.list.isEmpty());

        ApiRoot.futures.get(0).complete(null);

        Assertions.assertTrue(ApiRoot.stringStorage.list.isEmpty());

        ApiRoot.futures.get(1).complete(null);

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("123"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void asyncTest3() {
        String code = """
                let x = "123";
                if (x is not string str) {
                    await futures.create();
                    return;
                }
                await futures.create();
                stringStorage.add(str);
                """;

        AsyncRunnable program = compileAsync(ApiRoot.class, code);
        CompletableFuture<?> future = program.run();

        Assertions.assertTrue(ApiRoot.stringStorage.list.isEmpty());

        ApiRoot.futures.get(0).complete(null);

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("123"));
        Assertions.assertTrue(future.isDone());
    }

    @Test
    public void redeclarationTest1() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let str: int = 1;
                let x: Object = "hello";
                if (x is string str) {}
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.SymbolAlreadyDeclared,
                                new SingleLineTextRange(5, 17, 98, 3),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void redeclarationTest2() {
        String code = """
                type Object = Java::java.lang.Object;
                
                let o1: Object = "hello";
                let o2: Object = 1;
                if (o1 is string str && o2 is int str) {}
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.VariableRedeclarationInCondition,
                                new SingleLineTextRange(5, 5, 89, 33),
                                "str")),
                getDiagnostics(ApiRoot.class, code));
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static FutureHelper futures;
        public static Run run;
    }
}