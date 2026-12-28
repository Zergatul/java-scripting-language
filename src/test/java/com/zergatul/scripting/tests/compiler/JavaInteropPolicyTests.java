package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.InstanceCompilationResult;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.compiler.JavaInteropPolicy;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.type.SType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

public class JavaInteropPolicyTests extends ComparatorTest {

    @Test
    public void shouldNotAllowToUseHiddenMethodTest() {
        String code = """
                intStorage.add(0);
                intStorage.toString();
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(
                        BinderErrors.MemberDoesNotExist,
                        new SingleLineTextRange(1, 12, 11, 3),
                        SType.fromJavaType(IntStorage.class),
                        "add"),
                new DiagnosticMessage(
                        BinderErrors.MemberDoesNotExist,
                        new SingleLineTextRange(2, 12, 30, 8),
                        SType.fromJavaType(IntStorage.class),
                        "toString")),
                getDiagnostics(code, new JavaInteropPolicy() {
                    @Override
                    public boolean isMethodVisible(Method method) {
                        return !method.getName().equals("add") && method.getDeclaringClass() != Object.class;
                    }

                    @Override
                    public boolean isJavaTypeUsageAllowed() {
                        throw new AssertionError();
                    }

                    @Override
                    public String getJavaTypeUsageError() {
                        throw new AssertionError();
                    }

                    @Override
                    public ClassLoader getClassLoader() {
                        throw new AssertionError();
                    }
                }));
    }

    @Test
    public void javaTypeUsageNotAllowedTest() {
        String code = """
                let obj: Java::java.lang.Object = new Java::java.lang.Object();
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(
                        BinderErrors.JavaTypeNotAllowed,
                        new SingleLineTextRange(1, 10, 9, 22),
                        "error msg"),
                new DiagnosticMessage(
                        BinderErrors.JavaTypeNotAllowed,
                        new SingleLineTextRange(1, 39, 38, 22),
                        "error msg")),
                getDiagnostics(code, new JavaInteropPolicy() {
                    @Override
                    public boolean isMethodVisible(Method method) {
                        return true;
                    }

                    @Override
                    public boolean isJavaTypeUsageAllowed() {
                        return false;
                    }

                    @Override
                    public String getJavaTypeUsageError() {
                        return "error msg";
                    }

                    @Override
                    public ClassLoader getClassLoader() {
                        return Thread.currentThread().getContextClassLoader();
                    }
                }));
    }

    private static List<DiagnosticMessage> getDiagnostics(String code, JavaInteropPolicy checker) {
        Compiler compiler = new Compiler(new CompilationParametersBuilder().setRoot(ApiRoot.class).setPolicy(checker).build());
        InstanceCompilationResult result = compiler.compileInstance(code);
        Assertions.assertFalse(result.isSuccess());
        return result.getDiagnostics();
    }

    public static class ApiRoot {
        //public static BoolStorage boolStorage = new BoolStorage();
        public static IntStorage intStorage = new IntStorage();
    }
}