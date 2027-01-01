package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.FloatStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.Run;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compileAsync;

public class FunctionTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.floatStorage = new FloatStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.run = new Run();
    }

    @Test
    public void implicitVoidTest() {
        compile(ApiRoot.class, """
                function func1() { intStorage.add(1); }
                function func2() = func1();
                function log(x: int): int {
                    intStorage.add(x);
                    return x;
                }
                function discard() = log(2);
                function grouped(): void = (log(4));
                function increment(x: ref int) = x++;

                let callback: () => void = func2;
                callback();
                discard();
                let n = 2;
                increment(ref n);
                intStorage.add(n);
                grouped();
                """).run();
        Assertions.assertEquals(List.of(1, 2, 3, 4), ApiRoot.intStorage.list);
    }

    @Test
    public void implicitVoidMethodsTest() {
        compile(ApiRoot.class, """
                class Base {
                    virtual run(): void {}
                }
                class Child : Base {
                    private value: int;
                    set(x: int) = value = x;
                    override run() { value.log(); }
                }
                extension(int) {
                    log() = intStorage.add(this);
                }
                let child = new Child();
                child.set(42);
                let baseValue: Base = child;
                baseValue.run();
                """).run();
        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void implicitVoidAsyncTest() {
        compileAsync(ApiRoot.class, """
                async function first() { intStorage.add(1); }
                async function second() = await first();
                class Worker {
                    async run() { await second(); }
                }
                extension(Worker) {
                    async start() = await this.run();
                }
                await new Worker().start();
                """).run().join();
        Assertions.assertEquals(List.of(1), ApiRoot.intStorage.list);
    }

    @Test
    public void voidBodyRequiresStatementTest() {
        for (String body : List.of("42", "1 + 2", "x => x", "[]", "intStorage.add", "f", "true ? (42).toString() : \"text\"")) {
            for (String annotation : List.of("", ": void")) {
                comparator.assertDiagnostics(ApiRoot.class,
                        "function f()" + annotation + " = ⟦" + body + "⟧;",
                        new MarkedDiagnostic("⟦⟧", ParserErrors.NotAStatement));
            }
        }
        for (String declaration : List.of(
                "class C { f() = ⟦42⟧; }",
                "class C { constructor() = ⟦42⟧; }",
                "extension(int) { f(): void = ⟦42⟧; }")) {
            comparator.assertDiagnostics(ApiRoot.class, declaration, new MarkedDiagnostic("⟦⟧", ParserErrors.NotAStatement));
        }
    }

    @Test
    public void voidBodyConditionalAndThrowTest() {
        for (String annotation : List.of("", ": void")) {
            String declarations = """
                    type Failure = Java::java.lang.IllegalArgumentException;
                    function require(value: string)%1$s = value ?? throw new Failure("missing");
                    function fail()%1$s = throw new Failure("failed");
                    function choose(flag: boolean)%1$s = flag ? require("ok") : fail();
                    """.formatted(annotation);
            Runnable choose = compile(ApiRoot.class, declarations + "choose(true); choose(false);");
            Runnable require = compile(ApiRoot.class, declarations + "require(null);");
            Assertions.assertEquals("failed", Assertions.assertThrows(IllegalArgumentException.class, choose::run).getMessage());
            Assertions.assertEquals("missing", Assertions.assertThrows(IllegalArgumentException.class, require::run).getMessage());
        }

        Runnable program = compile(ApiRoot.class, """
                class C { constructor() = throw new Java::java.lang.IllegalArgumentException(); }
                new C();
                """);
        Assertions.assertThrows(IllegalArgumentException.class, program::run);
    }

    @Test
    public void implicitVoidReturnValueTest() {
        comparator.assertDiagnostics(ApiRoot.class, "function f() { return ⟦42⟧; }",
                new MarkedDiagnostic("⟦⟧", BinderErrors.CannotImplicitlyConvert, "int", "void"));
    }

    @Test
    public void voidFunctionTest() {
        String code = """
                static x: int;
                
                function simple(): void {
                    x++;
                }
                
                x = 123;
                for (let i: int = 0; i < 3; i++) {
                    simple();
                    intStorage.add(x);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(124, 125, 126));
    }

    @Test
    public void intFunctionTest() {
        String code = """
                static x: int = 123;
                static y: int = 23;
                
                function func1(): int {
                    if (x > y) {
                        x = x - y;
                        return x;
                    } else {
                        y = y - x;
                        return y;
                    }
                    return 0;
                }
                
                for (let i: int = 0; i < 8; i++) {
                    intStorage.add(func1());
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(100, 77, 54, 31, 8, 15, 7, 1));
    }

    @Test
    public void booleanFunctionTest() {
        String code = """
                function func1(): boolean {
                    return true;
                }
                
                intStorage.add(func1() ? 3 : 2);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(3));
    }

    @Test
    public void floatFunctionTest() {
        String code = """
                function func1(): float {
                    return 123;
                }
                
                intStorage.add(func1() == 123 ? 3 : 2);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(3));
    }

    @Test
    public void stringFunctionTest() {
        String code = """
                function func1(): string {
                    return "abc";
                }
                
                intStorage.add(func1() == "abc" ? 3 : 2);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(3));
    }

    @Test
    public void arrayFunctionTest() {
        String code = """
                function func1(): string[] {
                    let result: string[] = new string[3];
                    result[0] = "a";
                    result[1] = "b";
                    result[2] = "c";
                    return result;
                }
                
                let array: string[] = func1();
                intStorage.add(array.length);
                intStorage.add(array[0] == "a" ? 5 : 0);
                intStorage.add(array[1] == "b" ? 4 : 0);
                intStorage.add(array[2] == "c" ? 3 : 0);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(3, 5, 4, 3));
    }

    @Test
    public void singleParamTest() {
        String code = """
                function func(x: int): void {
                    intStorage.add(x + 1);
                }
                
                for (let i: int = 0; i < 5; i++) {
                    func(i);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(1, 2, 3, 4, 5));
    }

    @Test
    public void doubleParamTest() {
        String code = """
                function sum(x: int, y: int): int {
                    return x + y;
                }
                
                intStorage.add(sum(10, 10));
                intStorage.add(sum(25, 15));
                intStorage.add(sum(22, 12));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(20, 40, 34));
    }

    @Test
    public void implicitCastParamTest() {
        String code = """
                function sum(x: float, y: float): float {
                    return x + y;
                }
                
                let a: int = 100;
                floatStorage.add(sum(a, 10.5));
                floatStorage.add(sum(25.5, a));
                floatStorage.add(sum(22, 12));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.floatStorage.list,
                List.of(110.5, 125.5, 34.0));
    }

    @Test
    public void recursiveTest() {
        String code = """
                function factorial(x: int): int {
                    if (x <= 1) {
                        return 1;
                    }
                    return x * factorial(x - 1);
                }
                
                intStorage.add(factorial(0));
                intStorage.add(factorial(1));
                intStorage.add(factorial(2));
                intStorage.add(factorial(5));
                intStorage.add(factorial(10));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(1, 1, 2, 120, 3628800));
    }

    @Test
    public void crossRecursionTest() {
        String code = """
                function strange(x: int): int {
                    if (x <= 1) {
                        return 1;
                    }
                    return 2 * func1(x - 1) + 3 * func2(x - 1);
                }
                
                function func1(x: int): int {
                    return strange(x - 2) + 2;
                }
                
                function func2(x: int): int {
                    return strange(x - 1) + 1;
                }
                
                intStorage.add(strange(1));
                intStorage.add(strange(2));
                intStorage.add(strange(3));
                intStorage.add(strange(4));
                intStorage.add(strange(5));
                intStorage.add(strange(6));
                intStorage.add(strange(7));
                intStorage.add(strange(8));
                intStorage.add(strange(20));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(1, 12, 12, 45, 67, 166, 298, 639, 2563221));
    }

    @Test
    public void asLambdaTest1() {
        String code = """
                function func(): void {
                    intStorage.add(25);
                }
                
                run.once(func);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(25));
    }

    @Test
    public void asLambdaTest2() {
        String code = """
                function func(s: string): void {
                    stringStorage.add(s + "!");
                }
                
                run.onString(func);
                run.triggerString("a");
                run.triggerString("b");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("a!", "b!"));
    }

    @Test
    public void asLambdaTest3() {
        String code = """
                function func(i: int, s: string): void {
                    intStorage.add(i + 1);
                    stringStorage.add(s + "!");
                }
                
                run.onIntString(func);
                run.triggerIntString(10, "a");
                run.triggerIntString(20, "b");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(11, 21));
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("a!", "b!"));
    }

    @Test
    public void asLambdaTest4() {
        String code = """
                function max(i1: int, i2: int): int = i1 > i2 ? i1 : i2;
                function max(i1: int, i2: int, i3: int): int = max(max(i1, i2), i3);
                function max(i1: int, i2: int, i3: int, i4: int): int = max(max(i1, i2), max(i3, i4));
                function func1(i1: int, i2: int, callback: (int, int) => int): void = intStorage.add(callback(i1, i2));
                function func2(i1: int, i2: int, i3: int, callback: (int, int, int) => int): void = intStorage.add(callback(i1, i2, i3));
                
                func1(10, 9, max);
                func2(5, 6, 4, max);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 6));
    }

    @Test
    public void refParameterTest1() {
        String code = """
                function inc(x: ref int): void {
                    x++;
                }
                
                let a: int = 100;
                inc(ref a);
                intStorage.add(a);
                inc(ref a);
                intStorage.add(a);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(101, 102));
    }

    @Test
    public void refParameterTest2() {
        String code = """
                function ten(x: ref float): void {
                    x *= 10;
                }
                
                let x: float = 1.0625;
                for (let i: int = 0; i < 4; i++) {
                    ten(ref x);
                    floatStorage.add(x);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.floatStorage.list, List.of(10.625, 106.25, 1062.5, 10625.0));
    }

    @Test
    public void multiLayerRefTest() {
        String code = """
                function f1(x: ref int): void {
                    x += 10;
                }
                function f2(x: ref int): void {
                    x += 100;
                    f1(ref x);
                }
                function f3(x: ref int): void {
                    x += 1000;
                    f2(ref x);
                }
                
                let a: int = 1;
                f3(ref a);
                intStorage.add(a);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1111));
    }

    @Test
    public void parameterWithNameAsStaticConstantTest() {
        String code = """
                function f(run: int): int { return run * run; }
                
                intStorage.add(f(100));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10000));
    }

    @Test
    public void duplicateParameterTest() {
        String code = """
                function f(x: int, ⟦x⟧: string): void {}
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.SymbolAlreadyDeclared,
                "x");
    }

    @Test
    public void letParameterTest() {
        String code = """
                function f(x: ⟦let⟧): void {}
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                ParserErrors.TypeExpected,
                "let");
    }

    @Test
    public void arrowFunctionTest1() {
        String code = """
                function sum(i1: int, i2: int): int = i1 + i2;
                function f1(): void = sum(1, 2);
                function f2(): void = intStorage.add(120);
                
                intStorage.add(sum(100, 10));
                f1();
                f2();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(110, 120));
    }

    @Test
    public void arrowFunctionTest2() {
        String code = """
                function sum(i1: int, i2: int): int = ⟦intStorage.add(i1 + i2)⟧;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.CannotImplicitlyConvert,
                "void", "int");
    }

    @Test
    public void staticVariableConflictTest() {
        String code = """
                static func: int;
                function ⟦func⟧(): void{}
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.SymbolAlreadyDeclared,
                "func");
    }

    @Test
    public void externalNameOverrideTest() {
        String code = """
                function run(): void {
                    intStorage.add(123);
                }
                run();
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(123), ApiRoot.intStorage.list);
    }

    @Test
    public void typeAliasConflictTest() {
        String code = """
                type func = int;
                function ⟦func⟧(): void{}
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.SymbolAlreadyDeclared,
                "func");
    }

    @Test
    public void classConflictTest() {
        String code = """
                class func {}
                function ⟦func⟧(): void{}
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.SymbolAlreadyDeclared,
                "func");
    }

    @Test
    public void functionOverloadTest1() {
        String code = """
                function max(i1: int, i2: int): int = i1 > i2 ? i1 : i2;
                function max(i1: int, i2: int, i3: int): int = max(max(i1, i2), i3);
                function max(i1: int, i2: int, i3: int, i4: int): int = max(max(i1, i2), max(i3, i4));
                
                intStorage.add(max(1, 2));
                intStorage.add(max(1, 3, 2));
                intStorage.add(max(1, 4, 3, 2));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(2, 3, 4));
    }

    @Test
    public void functionOverloadTest2() {
        String code = """
                function max(i1: int, i2: int): int = i1 > i2 ? i1 : i2;
                function max(i1: int, i2: int, i3: int): int = max(max(i1, i2), i3);
                function max(i1: int, i2: int, i3: int, i4: int): int = max(max(i1, i2), max(i3, i4));
                
                intStorage.add(⟦max⟧(1));
                """;

        String candidates = """
                Candidates:
                max(i1: int, i2: int): int
                max(i1: int, i2: int, i3: int): int
                max(i1: int, i2: int, i3: int, i4: int): int""";

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.NoOverloadedFunctions,
                "max", 1, candidates);
    }

    @Test
    public void functionOverloadTest3() {
        String code = """
                function max(i1: int, i2: int): int = i1 > i2 ? i1 : i2;
                
                intStorage.add(⟦max⟧(1));
                """;

        String candidates = """
                Candidates:
                max(i1: int, i2: int): int""";

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.FunctionArgumentCountMismatch,
                "max", 2, candidates);
    }

    @Test
    public void functionOverloadTest4() {
        String code = """
                function func(i1: int, i2: int): void {}
                function ⟦func⟧(a1: int, a2: int): int = 0;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.FunctionAlreadyDeclared);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
        public static Run run;
    }
}