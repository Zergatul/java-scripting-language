package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.BinaryOperator;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.ObjectStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class ClassBinaryOperationTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.objectStorage = new ObjectStorage();
    }

    @Test
    public void incompatibleCompoundResultTest() {
        for (String statement : List.of(
                "a += a;", "a -= a;", "items[0] += a;", "holder.value -= a;",
                "let n = 1; n *= a;", "let n = 1L; n += a;", "let n = (1).toInt8(); n -= a;")) {
            var diagnostics = getDiagnostics(ApiRoot.class, """
                    class Foo {
                        operator [+](a: Foo, b: Foo): int = 1;
                        operator [-](a: Foo, b: Foo): string = "text";
                        operator [*](n: int, a: Foo): long = 1L;
                        operator [+](n: long, a: Foo): int = 1;
                        operator [-](n: int8, a: Foo): int = 1000;
                    }
                    class Holder { value: Foo; }
                    let a = new Foo();
                    let items = [a];
                    let holder = new Holder();
                    """ + statement);
            Assertions.assertEquals(List.of(BinderErrors.AugmentedAssignmentInvalidType.code()),
                    diagnostics.stream().map(d -> d.code).toList(), statement);
        }
    }

    @Test
    public void compoundResultIntegerWideningTest() {
        compile(ApiRoot.class, """
                class Foo {
                    operator [+](n: int, a: Foo): int8 = (7).toInt8();
                    operator [-](n: int, a: Foo): int16 = (300).toInt16();
                    operator [+](n: int16, a: Foo): int8 = (8).toInt8();
                }
                extension(int) {
                    operator [*](n: int, a: Foo): char = 'A';
                }
                let a = new Foo();
                let n = 1;
                n += a;
                intStorage.add(n);
                n -= a;
                intStorage.add(n);
                n *= a;
                intStorage.add(n);
                let small = (1).toInt16();
                small += a;
                intStorage.add(small);
                """).run();
        Assertions.assertEquals(List.of(7, 300, 65, 8), ApiRoot.intStorage.list);
    }

    @Test
    public void compoundResultNarrowIntegersTest() {
        compile(ApiRoot.class, """
                let a = (2).toInt8();
                let b = (3).toInt16();
                a += a;
                b *= b;
                intStorage.add(a);
                intStorage.add(b);
                """).run();
        Assertions.assertEquals(List.of(4, 9), ApiRoot.intStorage.list);
    }

    @Test
    public void compoundResultSubtypeTest() {
        compile(ApiRoot.class, """
                class Base {
                    operator [+](a: Base, b: Base): Child = new Child();
                }
                class Child : Base {}
                let value = new Base();
                value += value;
                boolStorage.add(value is Child);
                """).run();
        Assertions.assertEquals(List.of(true), ApiRoot.boolStorage.list);
    }

    @Test
    public void basicTest() {
        String code = """
                class Vec2 {
                    x: float;
                    y: float;
                
                    constructor(x: float, y: float) {
                        this.x = x;
                        this.y = y;
                    }
                
                    override toString(): string {
                        return "(" + x + "; " + y + ")";
                    }
                
                    operator [+] (left: Vec2, right: Vec2): Vec2 {
                        return new Vec2(left.x + right.x, left.y + right.y);
                    }
                
                    operator [-] (left: Vec2, right: Vec2): Vec2 {
                        return new Vec2(left.x - right.x, left.y - right.y);
                    }
                
                    operator [*] (factor: float, vec: Vec2): Vec2 {
                        return new Vec2(factor * vec.x, factor * vec.y);
                    }
                
                    operator [/] (vec: Vec2, divisor: float): Vec2 {
                        return new Vec2(vec.x / divisor, vec.y / divisor);
                    }
                
                    operator [%] (vec: Vec2, divisor: float): Vec2 {
                        return new Vec2(vec.x % divisor, vec.y % divisor);
                    }
                
                    operator [==] (left: Vec2, right: Vec2): boolean = left.x == right.x && left.y == right.y;
                    operator [!=] (left: Vec2, right: Vec2): boolean = left.x != right.x || left.y != right.y;
                }
                
                function log(v: Vec2): void = stringStorage.add(v.toString());
                
                let v1 = new Vec2(1, 2);
                let v2 = new Vec2(3, 4);
                log(v1 + v2);
                log(v1 - v2);
                log(2 * v1);
                log(v2 / 2);
                log(v1 % 2);
                boolStorage.add(v1 == v2);
                boolStorage.add(v1 != v2);
                boolStorage.add(v1 == new Vec2(1, 2));
                boolStorage.add(v1 != new Vec2(1, 2));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                List.of(
                        "(4.0; 6.0)",
                        "(-2.0; -2.0)",
                        "(2.0; 4.0)",
                        "(1.5; 2.0)",
                        "(1.0; 0.0)"));
        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        false, true,
                        true, false));
    }

    @Test
    public void canBeOverloadedTest() {
        String code = """
                class MyClass {
                    operator [&&] (left: MyClass, right: MyClass): boolean = true;
                    operator [||] (left: MyClass, right: MyClass): boolean = true;
                    operator [is] (left: MyClass, right: MyClass): boolean = true;
                    operator [as] (left: MyClass, right: MyClass): boolean = true;
                    operator [in] (left: MyClass, right: MyClass): boolean = true;
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCannotBeOverloaded, new SingleLineTextRange(2, 15, 30, 2), BinaryOperator.BOOLEAN_AND),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCannotBeOverloaded, new SingleLineTextRange(3, 15, 97, 2), BinaryOperator.BOOLEAN_OR),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCannotBeOverloaded, new SingleLineTextRange(4, 15, 164, 2), BinaryOperator.IS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCannotBeOverloaded, new SingleLineTextRange(5, 15, 231, 2), BinaryOperator.AS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCannotBeOverloaded, new SingleLineTextRange(6, 15, 298, 2), BinaryOperator.IN)),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void doubleOverloadTest() {
        String code = """
                class MyClass {
                    operator [*] (left: MyClass, right: int): boolean = true;
                    operator [*] (left: MyClass, right: int): boolean = false;
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.BinaryOperationAlreadyDeclared, new SingleLineTextRange(3, 18, 95, 27))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void booleanOnlyOverloadTest() {
        String code = """
                class MyClass {
                    operator [==] (left: MyClass, right: int): MyClass = null;
                    operator [!=] (left: MyClass, right: int): MyClass = null;
                    operator [>] (left: MyClass, right: int): MyClass = null;
                    operator [<] (left: MyClass, right: int): MyClass = null;
                    operator [>=] (left: MyClass, right: int): MyClass = null;
                    operator [<=] (left: MyClass, right: int): MyClass = null;
                }
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(2, 48, 63, 7), BinaryOperator.EQUALS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(3, 48, 126, 7), BinaryOperator.NOT_EQUALS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(4, 47, 188, 7), BinaryOperator.GREATER),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(5, 47, 250, 7), BinaryOperator.LESS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(6, 48, 313, 7), BinaryOperator.GREATER_EQUALS),
                        new DiagnosticMessage(BinderErrors.BinaryOperatorCanReturnBooleanOnly, new SingleLineTextRange(7, 48, 376, 7), BinaryOperator.LESS_EQUALS)),
                getDiagnostics(ApiRoot.class, code));
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static ObjectStorage objectStorage;
    }
}