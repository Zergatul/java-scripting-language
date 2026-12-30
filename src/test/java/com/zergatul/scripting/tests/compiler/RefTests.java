package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static org.junit.jupiter.api.Assertions.assertEquals;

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

    @Test
    public void nestedCallWriteBackTest() {
        ApiRoot.ints = new IntStorage();
        compile(ApiRoot.class, """
                function add(x: ref int, y: int): int { x += y; return x; }
                let a = 1;
                let b = 2;
                ints.add(add(ref a, add(ref b, 3)));
                ints.add(a);
                ints.add(b);
                """).run();
        assertEquals(List.of(6, 6, 5), ApiRoot.ints.list);
    }

    @Test
    public void capturedRefWriteBackTest() {
        ApiRoot.ints = new IntStorage();
        compile(ApiRoot.class, """
                function add(x: ref int, y: int): int { x += y; return x; }
                let x = 1;
                ints.add(add(ref x, api.make(() => { x += 5; return x; })));
                ints.add(x);
                let y = 3;
                add(ref y, 2);
                ints.add(api.make(() => y));
                """).run();
        assertEquals(List.of(7, 7, 5), ApiRoot.ints.list);
    }

    public static class ApiRoot {
        public static IntStorage ints;
        public static Api api = new Api();
    }

    public static class Api {
        public <T> T make(Supplier<T> supplier) { return supplier.get(); }
    }
}