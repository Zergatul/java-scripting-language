package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.compiler.*;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class MethodUsagePolicyTests extends ComparatorTest {

    @Test
    public void inferredMethodReferenceTest() {
        String code = "let add = intStorage.add;";
        comparator.assertEquals(
                List.of(new DiagnosticMessage(
                        BinderErrors.MethodUsageNotAllowed,
                        new SingleLineTextRange(1, 22, 21, 3),
                        "Restricted method")),
                getDiagnostics(code, method -> Optional.of("Restricted method")));
    }

    @Test
    public void inferredLambdaTest() {
        List<String> checked = new ArrayList<>();
        var diagnostics = getDiagnostics("""
                import java.util.Optional;
                Optional::of("a").map(x => intStorage.last());
                """, method -> {
            if (method.getDeclaringClass() == IntStorage.class) {
                checked.add(method.getName());
                return Optional.of("Restricted method");
            }
            return Optional.empty();
        });
        Assertions.assertEquals(List.of("last"), checked);
        Assertions.assertEquals(List.of(BinderErrors.MethodUsageNotAllowed.code()),
                diagnostics.stream().map(d -> d.code).toList());
    }

    @Test
    public void nestedInferenceTest() {
        List<String> checked = new ArrayList<>();
        var diagnostics = getDiagnostics("""
                import java.util.*;
                function read(names: List<string>): int = names.size();
                intStorage.add(read(Collections::emptyList()));
                """, method -> {
            if (method.getName().equals("emptyList")) {
                checked.add(method.getName());
                return Optional.of("Restricted method");
            }
            return Optional.empty();
        });
        Assertions.assertEquals(List.of("emptyList"), checked);
        Assertions.assertEquals(List.of(BinderErrors.MethodUsageNotAllowed.code()),
                diagnostics.stream().map(d -> d.code).toList());
    }

    @Test
    public void basicTest() {
        String code = """
                boolStorage.add(true);
                intStorage.add(1);
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(
                                BinderErrors.MethodUsageNotAllowed,
                                new SingleLineTextRange(2, 12, 34, 3),
                                "No use int storage add!")),
                getDiagnostics(code, new MethodUsagePolicy() {
                    @NullMarked
                    @Override
                    public Optional<String> validate(Method method) {
                        if (method.getDeclaringClass() == IntStorage.class && method.getName().equals("add")) {
                            return Optional.of("No use int storage add!");
                        } else {
                            return Optional.empty();
                        }
                    }
                }));
    }

    private static List<DiagnosticMessage> getDiagnostics(String code, MethodUsagePolicy policy) {
        Compiler compiler = new Compiler(new CompilationParametersBuilder().setRoot(ApiRoot.class).setPolicy(policy).build());
        InstanceCompilationResult result = compiler.compileInstance(code);
        Assertions.assertFalse(result.isSuccess());
        return result.getDiagnostics();
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage = new BoolStorage();
        public static IntStorage intStorage = new IntStorage();
    }
}