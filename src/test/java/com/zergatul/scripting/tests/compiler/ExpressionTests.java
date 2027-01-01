package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class ExpressionTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
    }

    @Test
    public void popExpressionReturnFromStackTest() {
        String code = """
                function get1(): int32 = 123;
                function get2(): int64 = 321;
                
                let count: int = 0;
                for (let i: int = 0; i < 1000000; i++) {
                    get1();
                    get2();
                    count++;
                }
                
                intStorage.add(count);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(1000000));
    }

    @Test
    public void declaredClassAsValueTest() {
        for (String statement : List.of(
                "let x = ⟦Foo⟧;",
                "let x = ⟦Foo⟧ is Foo;",
                "let x = ⟦Foo⟧ as Foo;",
                "let x = #cast(⟦Foo⟧, Foo);",
                "let x = #typeof(⟦Foo⟧);",
                "let x: Foo = ⟦Foo⟧;",
                "let x = new Foo(); x = ⟦Foo⟧;")) {
            comparator.assertDiagnostics(ApiRoot.class, "class Foo {} " + statement,
                    new MarkedDiagnostic("⟦⟧", BinderErrors.TypeReferenceNotAllowed, "Foo"));
        }
    }

    @Test
    public void invalidRefArgumentTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                class Foo {}
                type Alias = Foo;
                function f(x: ref int): void {}
                f(⟦ref Foo⟧);
                f(⟪ref Alias⟫);
                f(⸨ref f⸩);
                """,
                new MarkedDiagnostic("⟦⟧", BinderErrors.InvalidRefExpression),
                new MarkedDiagnostic("⟪⟫", BinderErrors.InvalidRefExpression),
                new MarkedDiagnostic("⸨⸩", BinderErrors.InvalidRefExpression));
    }

    @Test
    public void declaredClassInstanceMemberRequiresInstanceTest() {
        comparator.assertDiagnostics(ApiRoot.class, "class Foo { x: int; } let n = Foo.⟦x⟧;",
                new MarkedDiagnostic("⟦⟧", BinderErrors.MemberDoesNotExist, "Foo", "x"));
    }

    @Test
    public void staticReferenceAsExpressionTest1() {
        String code = """
                let x: int = int;
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.TypeReferenceNotAllowed,
                                new SingleLineTextRange(1, 14, 13, 3),
                                "int")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void staticReferenceAsExpressionTest2() {
        String code = """
                function func(x: int, y: int): void {}
                func(int, Java::java.lang.Object);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.TypeReferenceNotAllowed,
                                new SingleLineTextRange(2, 6, 44, 3),
                                "int"),
                        new DiagnosticMessage(
                                BinderErrors.TypeReferenceNotAllowed,
                                new SingleLineTextRange(2, 11, 49, 22),
                                "Java::java.lang.Object")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void staticReferenceAsExpressionTest3() {
        String code = """
                let a = #typeof(string);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.TypeReferenceNotAllowed,
                                new SingleLineTextRange(1, 17, 16, 6),
                                "string")),
                getDiagnostics(ApiRoot.class, code));
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }
}