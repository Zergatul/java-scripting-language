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
    public void expressionBodiesReturningLambdasTest() {
        compile(ApiRoot.class, """
                static factor: int = 2;
                function add(offset: int): int => int = x => x + offset;
                class Transform {
                    private mapper: int => int;
                    constructor(mapper: int => int) = this.mapper = mapper;
                    scaled(f: int => int): int => int = x => f(x) * factor;
                    getMapper(): int => int = this.scaled(this.mapper);
                }

                let transform = new Transform(add(3));
                let apply: int => int = transform.getMapper();
                foreach (let value: int in [1, 2]) {
                    intStorage.add(apply(value));
                }
                """).run();

        Assertions.assertEquals(List.of(8, 10), ApiRoot.intStorage.list);
    }

    @Test
    public void groupedFunctionTypesTest() {
        compile(ApiRoot.class, """
                let apply: (int => int) => int = f => f(10);
                let operations: (int => int)[] = new (int => int)[] { x => x + 1, x => x * 2 };
                let pair: int => int[] = x => [x, x + 1];
                intStorage.add(apply(operations[0]));
                intStorage.add(operations[1](6));
                intStorage.add(pair(12)[1]);
                """).run();

        Assertions.assertEquals(List.of(11, 12, 13), ApiRoot.intStorage.list);
    }

    @Test
    public void parameterNamesDoNotAffectFunctionIdentityTest() {
        compile(ApiRoot.class, """
                type Mapper = (value: Number) => Number;
                type Number = (int);

                let increment: Mapper = x => x + 1;
                let named: (n: int) => int = increment;
                let unnamed: int => int = named;
                let grouped: (int) => int = unnamed;
                let apply: (f: int => int, arg: int) => int = (f, x) => f(x);
                intStorage.add(apply(grouped, 41));
                """).run();

        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void conversionFromFunctionTest() {
        String code = """
                function f1(): int = 10;
                function f2(): int = 20;
                function f3(): int = 30;
                function func(p: int): () => int {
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
                function f1(): int = 10;
                function f2(): int = 20;
                function f3(): int = 30;
                function sqr(func: () => int): int {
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
                function f1(): void = intStorage.add(1);
                function f2(): void = intStorage.add(2);
                function f3(): void = intStorage.add(3);
                function run(func: () => void): void = func();
                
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
                function sum(x1: int, x2: int): int = x1 + x2;
                function add(x: int): int => int = y => sum(x, y);
                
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
                function func(a: int): int => int => int =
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
                function func(a: int): int => int => int => int =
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
                let func: (int, int, int) => int = (a, b, c) => a * b + c;
                intStorage.add(func(7, 8, 9));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(65));
    }

    @Test
    public void variableDeclarationTest2() {
        for (String code : List.of("let func = (a, b, c) => a * b + c;", "let func = (x => x);")) {
            comparator.assertEquals(List.of(
                    new DiagnosticMessage(BinderErrors.LetUnboundLambda, new SingleLineTextRange(1, 1, 0, 3))),
                    getDiagnostics(ApiRoot.class, code));
        }
    }

    @Test
    public void inferFunctionAndMethodTest() {
        String code = """
                function twice(value: int): int = value * 2;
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
                    value: int;
                    next(): int {
                        value++;
                        return value;
                    }
                }
                function create(): Counter {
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
                class Data { value: int; }
                function identity(data: Data): Data = data;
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
                type List = Java::java.util.List;
                let list: List = new Java::java.util.ArrayList();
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
                function f(): int = 1;
                function f(x: int): int = x;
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
                    value: int;
                }
                let data = new Data();
                let invalid: () => int = ⟦data.value⟧;
                let func: () => int = () => 1;
                let text: string = ⟪func⟫;
                let other: int => int = ⟨func⟩;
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
                let func: () => int = null;
                func = () => 42;
                let copy: () => int = func;
                let obj: Java::java.lang.Object = copy;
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
                    delta: int;
                    constructor(delta: int) { this.delta = delta; }
                    add(x: int): void { intStorage.add(this.delta + x); }
                }
                
                let func: int => void = new MyClass(10).add;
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
                    delta: int;
                    constructor(delta: int) { this.delta = delta; }
                    add(x: int): void { intStorage.add(this.delta + x); }
                    add(x: int, y: int): void { intStorage.add(this.delta + x + y); }
                    add(x: int, y: int, z: int): void { intStorage.add(this.delta + x + y * z); }
                }
                
                let func1: int => void = new MyClass(10).add;
                let func2: (int, int) => void = new MyClass(10).add;
                let func3: (int, int, int) => void = new MyClass(10).add;
                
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
                    delta: int;
                    constructor(delta: int) { this.delta = delta; }
                    add(x: int, y: int): void { intStorage.add(this.delta + x + y); }
                }
                
                let func1: int => void = new MyClass(10).add;
                """;

        comparator.assertEquals(List.of(
                new DiagnosticMessage(BinderErrors.CannotImplicitlyConvert, new SingleLineTextRange(7, 26, 182, 19),
                        "<MethodGroup>", "int => void")),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void classFieldTest() {
        String code = """
                class MyClass {
                    func: int => int;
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
                let x: int = 3;
                let add: int => int = a => a + x;
                intStorage.add(add(5));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(8));
    }

    @Test
    public void defaultValueTest() {
        String code = """
                ⟪static add: int => int;⟫
                ⟦let sub: int => boolean;⟧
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