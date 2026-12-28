package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.Run;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class VariableTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
    }

    @Test
    public void sumTest() {
        String code = """
                let x: int;
                x = x + 1;
                let y: int = 2;
                y = x + y;
                intStorage.add(x);
                intStorage.add(y);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(1, 3));
    }

    @Test
    public void cannotReuseIdentifierSimpleTest() {
        String code = """
                let x: int;
                let y: int = 2;
                let x: int = y;
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.SymbolAlreadyDeclared, new SingleLineTextRange(3, 5, 32, 1), "x")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void cannotReuseIdentifierNestedTest() {
        String code = """
                let x: int;
                if (x > 0) {
                    let x: int = 123;
                }
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.SymbolAlreadyDeclared, new SingleLineTextRange(3, 9, 33, 1), "x")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void reuseIdentifierInAnotherScopeTest() {
        String code = """
                let b: boolean = true;
                if (b) {
                    let inner: int = 123;
                    intStorage.add(inner);
                }
                b = !b;
                if (!b) {
                    let inner: int = 456;
                    intStorage.add(inner);
                }
                let inner: int = 789;
                intStorage.add(inner);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(123, 456, 789));
    }

    @Test
    public void rawBlocksTest() {
        String code = """
                {
                    let x: int = 23;
                    intStorage.add(x);
                }
                {
                    let x: int = 45;
                    intStorage.add(x);
                }
                {
                    let x: int = 67;
                    intStorage.add(x);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(23, 45, 67));
    }

    @Test
    public void variableAsStaticConstantTest() {
        String code = """
                let run = 123;
                intStorage.add(run);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
        public static Run run;
    }
}