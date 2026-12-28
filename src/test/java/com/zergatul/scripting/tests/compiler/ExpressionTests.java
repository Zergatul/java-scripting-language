package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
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