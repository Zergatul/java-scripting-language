package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Test;

public class RefTests extends ComparatorTest {

    @Test
    public void invalidRefVariableTest() {
        String code = """
                let a: long[] = new long[45];
                long.tryParse("123", ⟦ref a⟧);
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.RefTypeNotSupported,
                "long[]");
    }

    @Test
    public void refTypeMismatchTest() {
        String code = """
                let f: float32;
                float.tryParse⟦("123", ref f)⟧;
                """;

        String candidates = """
                Candidates:
                tryParse(str: string, result: ref float): boolean
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.MethodInvalidArguments,
                "tryParse",
                "string, ref float32",
                candidates.trim());
    }

    public static class ApiRoot {}
}