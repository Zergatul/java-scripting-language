package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class GenericFunctionTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
    }

    @Test
    public void groupedFunctionTypesTest() {
        compile(ApiRoot.class, """
                (int => int) => int apply = f => f(10);
                (int => int)[] operations = new (int => int)[] { x => x + 1, x => x * 2 };
                int => int[] pair = x => [x, x + 1];
                intStorage.add(apply(operations[0]));
                intStorage.add(operations[1](6));
                intStorage.add(pair(12)[1]);
                """).run();

        Assertions.assertEquals(List.of(11, 12, 13), ApiRoot.intStorage.list);
    }

    @Test
    public void parameterNamesDoNotAffectFunctionIdentityTest() {
        compile(ApiRoot.class, """
                typealias Mapper = (value: Number) => Number;
                typealias Number = (int);

                Mapper increment = x => x + 1;
                (n: int) => int named = increment;
                int => int unnamed = named;
                (int) => int grouped = unnamed;
                (f: int => int, arg: int) => int apply = (f, x) => f(x);
                intStorage.add(apply(grouped, 41));
                """).run();

        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void conversionFromFunctionTest() {
        String code = """
                int f1() => 10;
                int f2() => 20;
                int f3() => 30;
                () => int func(int p) {
                    if (p == 1) return f1;
                    if (p == 2) return f2;
                    return f3;
                }
                
                let g1 = func(1);
                let g2 = func(2);
                let g3 = func(3);
                intStorage.add(g1());
                intStorage.add(g2());
                intStorage.add(g3());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20, 30));
    }

    @Test
    public void argumentTest() {
        String code = """
                int f1() => 10;
                int f2() => 20;
                int f3() => 30;
                int sqr(() => int func) {
                    return func() * func();
                }
                
                intStorage.add(sqr(f1));
                intStorage.add(sqr(f2));
                intStorage.add(sqr(f3));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(100, 400, 900));
    }

    @Test
    public void voidTest() {
        String code = """
                void f1() => intStorage.add(1);
                void f2() => intStorage.add(2);
                void f3() => intStorage.add(3);
                void run(() => void func) => func();
                
                run(f3);
                run(f2);
                run(f1);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(3, 2, 1));
    }

    @Test
    public void returnLambdaTest() {
        String code = """
                int sum(int x1, int x2) => x1 + x2;
                int => int add(int x) => y => sum(x, y);
                
                let add1 = add(1);
                let add5 = add(5);
                let add8 = add(8);
                intStorage.add(add1(10));
                intStorage.add(add5(20));
                intStorage.add(add8(30));
                intStorage.add(add1(40));
                intStorage.add(add5(50));
                intStorage.add(add8(60));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 25, 38, 41, 55, 68));
    }

    @Test
    public void returnInnerLambdaTest1() {
        String code = """
                int => int => int func(int a) =>
                    x => y => (x + y) * a;
                
                intStorage.add(func(9)(8)(7));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of((8 + 7) * 9));
    }

    @Test
    public void returnInnerLambdaTest2() {
        String code = """
                int => int => int => int func(int a) =>
                    x => y => z => (x * y + z) * a;
                
                intStorage.add(func(9)(8)(7)(6));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of((8 * 7 + 6) * 9));
    }

    @Test
    public void variableDeclarationTest1() {
        String code = """
                (int, int, int) => int func = (a, b, c) => a * b + c;
                intStorage.add(func(7, 8, 9));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(65));
    }

    @Test
    public void variableDeclarationTest2() {
        String code = """
                let func = (a, b, c) => a * b + c;
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.LetUnboundLambda, new SingleLineTextRange(1, 1, 0, 3))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void inferFunctionAndMethodTest() {
        String code = """
                int twice(int value) => value * 2;
                let transform = twice;
                let add = intStorage.add;
                add(transform(6));
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(12), ApiRoot.intStorage.list);
    }

    @Test
    public void inferredMethodCapturesReceiverOnceTest() {
        String code = """
                class Counter {
                    int value;
                    int next() {
                        value++;
                        return value;
                    }
                }
                Counter create() {
                    intStorage.add(0);
                    return new Counter();
                }
                let next = (create().next);
                intStorage.add(next());
                intStorage.add(next());
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(0, 1, 2), ApiRoot.intStorage.list);
    }

    @Test
    public void inferStaticAndBuiltInMethodsTest() {
        String code = """
                let toInt = Java::java.lang.Math::toIntExact;
                let contains = "abc".contains;
                intStorage.add(toInt(123));
                boolStorage.add(contains("ab"));
                boolStorage.add(contains("cd"));
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(123), ApiRoot.intStorage.list);
        Assertions.assertIterableEquals(List.of(true, false), ApiRoot.boolStorage.list);
    }

    @Test
    public void inferFunctionWithScriptClassTest() {
        String code = """
                class Data { int value; }
                Data identity(Data data) => data;
                let copy = identity;
                let item = new Data();
                item.value = 42;
                intStorage.add(copy(item).value);
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void inferInterfaceAndPrivateMethodsTest() {
        String code = """
                typealias List = Java::java.util.List;
                List list = new Java::java.util.ArrayList();
                let count = list.size;
                let read = new Java::com.zergatul.scripting.tests.compiler.GenericFunctionTests$Data().#read;
                list.add("one");
                intStorage.add(count());
                intStorage.add(read());
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(1, 42), ApiRoot.intStorage.list);
    }

    @Test
    public void overloadedReferencesRequireExplicitTypeTest() {
        String code = """
                int f() => 1;
                int f(int x) => x;
                ⟦let⟧ func = f;
                ⟪let⟫ method = "abc".substring;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                new MarkedDiagnostic("⟦⟧", BinderErrors.LetOverloadedReference, "f"),
                new MarkedDiagnostic("⟪⟫", BinderErrors.LetOverloadedReference, "substring"));
    }

    @Test
    public void invalidFunctionConversionsTest() {
        String code = """
                class Data {
                    int value;
                }
                let data = new Data();
                () => int invalid = ⟦data.value⟧;
                () => int func = () => 1;
                string text = ⟪func⟫;
                int => int other = ⟨func⟩;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                new MarkedDiagnostic("⟦⟧", BinderErrors.CannotImplicitlyConvert, "int", "() => int"),
                new MarkedDiagnostic("⟪⟫", BinderErrors.CannotImplicitlyConvert, "() => int", "string"),
                new MarkedDiagnostic("⟨⟩", BinderErrors.CannotImplicitlyConvert, "() => int", "int => int"));
    }

    @Test
    public void functionReferenceConversionsTest() {
        String code = """
                () => int func = null;
                func = () => 42;
                () => int copy = func;
                Java::java.lang.Object obj = copy;
                boolStorage.add(obj != null);
                intStorage.add(copy());
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(true), ApiRoot.boolStorage.list);
        Assertions.assertIterableEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void classMethodAsFunctionSimpleTest() {
        String code = """
                class MyClass {
                    int delta;
                    constructor(int delta) { this.delta = delta; }
                    void add(int x) { intStorage.add(this.delta + x); }
                }
                
                int => void func = new MyClass(10).add;
                func(1); func(3); func(5);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 13, 15));
    }

    @Test
    public void classMethodAsFunctionOverloadTest() {
        String code = """
                class MyClass {
                    int delta;
                    constructor(int delta) { this.delta = delta; }
                    void add(int x) { intStorage.add(this.delta + x); }
                    void add(int x, int y) { intStorage.add(this.delta + x + y); }
                    void add(int x, int y, int z) { intStorage.add(this.delta + x + y * z); }
                }
                
                int => void func1 = new MyClass(10).add;
                (int, int) => void func2 = new MyClass(10).add;
                (int, int, int) => void func3 = new MyClass(10).add;
                
                func1(8);
                func2(9, 9);
                func3(15, 3, 8);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(18, 28, 49));
    }

    @Test
    public void classMethodAsFunctionNoOverloadTest() {
        String code = """
                class MyClass {
                    int delta;
                    constructor(int delta) { this.delta = delta; }
                    void add(int x, int y) { intStorage.add(this.delta + x + y); }
                }
                
                int => void func1 = new MyClass(10).add;
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.CannotImplicitlyConvert, new SingleLineTextRange(7, 21, 172, 19),
                        "<MethodGroup>", "int => void")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void classFieldTest() {
        String code = """
                class MyClass {
                    int => int func;
                }
                
                let c = new MyClass();
                c.func = x => x * x;
                intStorage.add(c.func(3));
                intStorage.add(c.func(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(9, 25));
    }

    @Test
    public void localFunctionCaptureTest() {
        String code = """
                int x = 3;
                int => int add = a => a + x;
                intStorage.add(add(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(8));
    }

    @Test
    public void defaultValueTest() {
        String code = """
                ⟪static int => int add;⟫
                ⟦int => boolean sub;⟧
                """;

        comparator.assertDiagnostics(
                ApiRoot.class,
                code,
                new MarkedDiagnostic("⟪⟫", BinderErrors.NoDefaultValue, "int => int"),
                new MarkedDiagnostic("⟦⟧", BinderErrors.NoDefaultValue, "int => boolean"));
    }

    public static class Data {
        private int read() {
            return 42;
        }
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
    }
}