package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.binding.BinderErrors;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class CodePathTests {

    @Test
    public void voidFunctionTest() {
        String code = """
                function func1(): void {}
                """;
        assertOk(code);
    }

    @Test
    public void noReturnZeroStatementsTest() {
        String code = """
                function func1(): int {}
                """;
        assertNotAllCodePaths(code);
    }

    @Test
    public void simpleReturnTest() {
        String code = """
                function func1(): int {
                    return 1;
                }
                """;
        assertOk(code);
    }

    @Test
    public void ifStatement1Test() {
        String code = """
                function func1(): int {
                    if (true) {
                        return 1;
                    } else {
                        return 2;
                    }
                }
                """;
        assertOk(code);
    }

    @Test
    public void ifStatement2Test() {
        String code = """
                function func1(): int {
                    if (true) {
                        return 1;
                    }
                }
                """;
        assertNotAllCodePaths(code);
    }

    @Test
    public void ifStatement3Test() {
        String code = """
                function func1(): int {
                    if (true) {
                        return 1;
                    } else {
                        func1();
                    }
                }
                """;
        assertNotAllCodePaths(code);
    }

    @Test
    public void ifStatement4Test() {
        String code = """
                function func1(): int {
                    if (true) {
                        func1();
                    } else {
                        return 1;
                    }
                }
                """;
        assertNotAllCodePaths(code);
    }

    @Test
    public void extensionMethodTest() {
        String code = """
                extension(int) {
                    func(): int {
                        if (this % 2 == 0) {
                            if ((this / 2).func() % 2 == 0) {
                                return 2;
                            }
                        } else {
                            return 1;
                        }
                    }
                }
                """;
        assertNotAllCodePaths(code);
    }

    private void assertOk(String code) {
        compile(ApiRoot.class, code);
    }

    private void assertNotAllCodePaths(String code) {
        List<DiagnosticMessage> messages = getDiagnostics(ApiRoot.class, code);
        Assertions.assertEquals(1, messages.size());
        Assertions.assertEquals(messages.getFirst().code, BinderErrors.NotAllPathReturnValue.code());
    }

    public static final class ApiRoot {}
}