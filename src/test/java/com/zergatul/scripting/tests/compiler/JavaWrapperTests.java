package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.ObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaWrapperTests {

    private static final String IMPORTS = """
            import java.lang.*;
            import java.util.*;
            """;

    @BeforeEach
    public void setup() {
        Root.results = new ObjectStorage();
        Root.api = new Api();
    }

    @Test
    public void integerArithmeticTest() {
        run("""
                let x: Integer = 20;
                let y: Integer = 6;
                let sum: int = x + y;
                results.add(sum);
                results.add(x - y);
                results.add(x * y);
                results.add(x / y);
                results.add(x % y);
                results.add(-x);
                results.add(+y);
                results.add(x & y);
                results.add(x | y);
                results.add(x + 1);
                results.add(1 + x);
                """);
        assertEquals(List.of(26, 14, 120, 3, 2, -20, 6, 4, 22, 21, 21), Root.results.list);
    }

    @Test
    public void unboxingAndJavaMembersTest() {
        run("""
                let a: Integer = Integer::valueOf(2000);
                let b: Integer = Integer::valueOf(2000);
                let n: int = a;
                let wide: long = a;
                results.add(n);
                results.add(wide);
                results.add(a.intValue());
                results.add(a.compareTo(b));
                results.add(a == b);
                results.add(a != b);
                results.add(a <= b);
                results.add(a > b);
                results.add((a ?? b).intValue());
                results.add(api.takeInt(a));
                """);
        assertEquals(List.of(2000, 2000L, 2000, 0, true, false, true, false, 2000, 2000), Root.results.list);
    }

    @Test
    public void preferExactJavaOverloadTest() {
        run("""
                let x: Integer = 2;
                results.add(api.select(x));
                results.add(api.select(x + x));
                """);
        assertEquals(List.of("boxed", "primitive"), Root.results.list);
    }

    @Test
    public void conditionalPreservesWrappersTest() {
        run("""
                import java.util.function.Function;
                let x: Integer = null;
                let a: Integer = true ? x : 0;
                let b = false ? 0 : x;
                results.add(a == null);
                results.add(b == null);
                let f: Function<Integer, Object> = value => true ? value : 0;
                results.add(f.apply(null) == null);
                results.add((true ? x : 0L) == null);
                results.add((false ? 0L : x) == null);
                x = 5;
                results.add((true ? x : 0).compareTo(5));
                results.add((true ? 1 : x).intValue());
                results.add((true ? api.id(2) : x).intValue());
                results.add((true ? x : api.id(1)).intValue());
                """);
        assertEquals(List.of(true, true, true, true, true, 0, 1, 2, 5), Root.results.list);
    }

    @Test
    public void asyncConditionalTest() {
        compileAsync(Root.class, IMPORTS + """
                let x: Integer = null;
                let flag = true;
                let r = flag ? x : 5;
                results.add(r == null);
                results.add((flag ? x : await api.next()) == null);
                """).run().join();
        assertEquals(List.of(true, true), Root.results.list);
        assertEquals(0, Root.api.calls);
    }

    @Test
    public void overloadsPreserveReferenceArgumentsTest() {
        run("""
                let x: Integer = null;
                results.add(api.pair(x, 1));
                results.add(api.objects(x, 1));
                results.add(api.supply(() => x));
                """);
        assertEquals(List.of("boxed", "objects", "boxed"), Root.results.list);
    }

    @Test
    public void preferExactUnboxingTest() {
        run("""
                import java.math.BigDecimal;
                function f(a: long): string = "long";
                function f(a: int): string = "int";
                let i: Integer = 3;
                let x: Long = 9007199254740993L;
                let c: Character = 'a';
                results.add(Math::abs(x));
                let maximum: long = Math::max(x, x);
                results.add(maximum);
                results.add(Character::toUpperCase(c));
                results.add(new BigDecimal(x).toString());
                results.add(f(i));
                results.add(f(api.id(3)));
                results.add(api.widen(i));
                results.add(api.exact(i));
                """);
        assertEquals(List.of(9007199254740993L, 9007199254740993L, 'A', "9007199254740993", "int", "int", "long", "int"), Root.results.list);
    }

    @Test
    public void otherWrappersTest() {
        run("""
                let b: Byte = (2).toInt8();
                let s: Short = (3).toInt16();
                let l: Long = 7L;
                let f: Float = 2;
                let d: Double = 2.5;
                let c: Character = 'A';
                let flag: Boolean = false;
                let missing: Boolean = null;
                results.add(b + b);
                results.add(s * s);
                results.add(l - l);
                results.add(f / f);
                results.add(d + d);
                results.add(c < 'B');
                results.add(!flag);
                results.add(flag && missing);
                results.add(!flag || missing);
                """);
        assertEquals(List.of(4, 9, 0L, 1.0f, 5.0, true, true, false, true), Root.results.list);
    }

    @Test
    public void mixedTypesTest() {
        run("""
                let i: Integer = 3;
                let l: Long = 8L;
                let d: Double = 2.5;
                let numbers = new ArrayList<int>();
                numbers.add(i);
                let explicit = new ArrayList<Integer>();
                explicit.add(i);
                results.add(i + l);
                results.add(l - i);
                results.add(i < l);
                results.add(d + l);
                results.add(numbers.get(0) + i);
                results.add(i + numbers.get(0));
                results.add(explicit.get(0) + explicit.get(0));
                results.add(i + api.id(1));
                """);
        assertEquals(List.of(11L, 5L, true, 10.5, 6, 6, 6, 4), Root.results.list);
    }

    @Test
    public void compoundAssignmentsTest() {
        run("""
                class Box { value: Long; }
                let x: Integer = null;
                x ??= 2;
                let y: Integer = 3;
                x += y;
                let box = new Box();
                box.value = 8L;
                box.value -= x;
                let items: Integer[] = [x];
                items[0] *= y;
                results.add(x.intValue());
                results.add(box.value.longValue());
                results.add(items[0].intValue());
                """);
        assertEquals(List.of(5, 3L, 15), Root.results.list);
    }

    @Test
    public void nullTest() {
        run("""
                let x: Integer = null;
                results.add(x == null);
                results.add(null != x);
                results.add(x ?? 42);
                """);
        assertEquals(List.of(true, false, 42), Root.results.list);
        for (String statement : List.of("let n: int = x;", "let n = 1 + x;", "let n = x + y;", "let n = y < x;", "let n = -x;")) {
            Runnable program = compile(Root.class, IMPORTS + "let x: Integer = null; let y: Integer = 1;" + statement);
            assertThrows(NullPointerException.class, program::run, statement);
        }
    }

    @Test
    public void literalNullCannotBeUnboxedByOperatorTest() {
        for (String code : List.of(
                "let x = 1 + null;",
                "let x = null + 1;",
                "let x = 'a' + null;",
                "let x = 1 - (null);",
                "let x = null * 1L;",
                "let x = 1.0 < null;",
                "let x = null >= 1;",
                "let x = 1 & null;",
                "let x = true && null;",
                "let x = false && null;",
                "let x = true || null;",
                "let n: Integer = 1; let x = n + null;",
                "let n: Long = 1L; let x = null - n;",
                "let x = api.id(1) < null;",
                "let n: Integer = 1; n += null;")) {
            var diagnostics = getDiagnostics(Root.class, IMPORTS + code);
            assertEquals(List.of(BinderErrors.BinaryOperatorNotDefined.code()),
                    diagnostics.stream().map(d -> d.code).toList(), code);
        }
    }

    @Test
    public void literalNullReferenceOperatorsTest() {
        run("""
                extension(Integer) {
                    operator [+](a: Integer, b: Integer): int = 100 + (a ?? 10) + (b ?? 20);
                }

                let n: Integer = 3;
                results.add(1 + null);
                results.add(null + 1);
                results.add(n + null);
                results.add(null + n);
                results.add(n + n);
                results.add(n ?? null);
                results.add(null ?? n);
                results.add(1 + (null as string));
                """);
        assertEquals(List.of(121, 111, 123, 113, 6, 3, 3, "1null"), Root.results.list);
    }

    @Test
    public void nullableWideningTest() {
        run("""
                let x: Integer = null;
                let y: Long = null;
                let values = new HashMap<string, int>();
                let n: long = values.get("missing") ?? 5L;
                results.add(n);
                results.add(values.get("missing") ?? api.id(6L));
                results.add(x ?? 7L);
                results.add((x ?? y) == null);
                results.add((y ?? x) == null);
                x = 4;
                results.add(x ?? 8L);
                results.add((x ?? y).longValue());
                results.add(y ?? x);
                """);
        assertEquals(List.of(5L, 6L, 7L, true, true, 4L, 4L, 4L), Root.results.list);
    }

    @Test
    public void nullableAssignmentTest() {
        run("""
                let x: Integer = null;
                let y: Long = x;
                results.add(y == null);
                y ??= x;
                results.add(y == null);
                x = 9;
                y ??= x;
                results.add(y.longValue());
                """);
        assertEquals(List.of(true, true, 9L), Root.results.list);
    }

    @Test
    public void asyncWideningTest() {
        compileAsync(Root.class, IMPORTS + """
                let x: Integer = 3;
                results.add(x ?? await api.next());
                x = null;
                results.add(x ?? await api.next());
                """).run().join();
        assertEquals(List.of(3L, 11L), Root.results.list);
        assertEquals(1, Root.api.calls);
    }

    @Test
    public void invalidConversionsTest() {
        var diagnostics = getDiagnostics(Root.class, IMPORTS + "let x: Long = 1L; let y: int = x;");
        assertEquals(BinderErrors.CannotImplicitlyConvert.code(), diagnostics.getFirst().code);
        for (String code : List.of(
                "let x: Integer = 1; x += \"s\"; x.intValue();",
                "let x = api.id(1); x += \"s\";",
                "let x = 1; x += \"s\";",
                "let b: Byte = (1).toInt8(); b += b;")) {
            assertEquals(BinderErrors.AugmentedAssignmentInvalidType.code(), getDiagnostics(Root.class, IMPORTS + code).getFirst().code, code);
        }
        for (String code : List.of(
                "let x: Integer = 1; x += 2L;",
                "let b: Boolean = true; let n = b + b;",
                "let n: Number = 1; let sum = n + n;")) {
            assertEquals(BinderErrors.BinaryOperatorNotDefined.code(), getDiagnostics(Root.class, IMPORTS + code).getFirst().code, code);
        }
    }

    private void run(String code) {
        compile(Root.class, IMPORTS + code).run();
    }

    public static class Root {
        public static ObjectStorage results;
        public static Api api;
    }

    public static class Api {
        private int calls;
        public String select(Integer value) { return "boxed"; }
        public String select(int value) { return "primitive"; }
        public String pair(int a, int b) { return "primitive"; }
        public String pair(Integer a, Integer b) { return "boxed"; }
        public String objects(int a, int b) { return "primitive"; }
        public String objects(Object a, Object b) { return "objects"; }
        public String supply(LongSupplier value) { return "primitive"; }
        public String supply(Supplier<Integer> value) { return "boxed"; }
        public String widen(double value) { return "double"; }
        public String widen(long value) { return "long"; }
        public String exact(Long value) { return "Long"; }
        public String exact(int value) { return "int"; }
        public CompletableFuture<Long> next() {
            calls++;
            return CompletableFuture.completedFuture(11L);
        }
        public int takeInt(int value) { return value; }
        public <T> T id(T value) { return value; }
    }
}