package com.zergatul.scripting.tests.definition;

import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.analysis.Analyzer;
import com.zergatul.scripting.analysis.definition.DefinitionProvider;
import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Test;

public class DefinitionTests extends ComparatorTest {

    @Test
    public void variableTest() {
        checkDefinition("""
                let x: int = 123;
                x.toString();
                """,
                2, 1,
                new SingleLineTextRange(1, 1, 0, 10));
    }

    @Test
    public void functionTest() {
        checkDefinition("""
                function func(): void {}
                func();
                """,
                2, 1,
                new SingleLineTextRange(1, 1, 0, 21));
    }

    @Test
    public void implicitVoidFunctionTest() {
        checkDefinition("""
                function func() /* comment */ {}
                func();
                """,
                2, 1,
                new SingleLineTextRange(1, 1, 0, 15));
    }

    @Test
    public void functionParameterTest() {
        checkDefinition("""
                function func(value: int): int {
                    return value + 1;
                }
                """,
                2, 12,
                new SingleLineTextRange(1, 15, 14, 10));
    }

    @Test
    public void lambdaParameterTest() {
        checkDefinition("""
                function func(mapper: int => int): int {
                    return mapper(0);
                }
                func(x => x + 1);
                """,
                4, 11,
                new SingleLineTextRange(4, 6, 70, 1));
    }

    @Test
    public void classTest() {
        checkDefinition("""
                class MyClass {}
                let instance: MyClass = new MyClass();
                """,
                2, 16,
                new SingleLineTextRange(1, 1, 0, 13));
    }

    @Test
    public void declaredClassReferenceTest() {
        String code = """
                class Foo { x: int; }
                function f(x: ref int): void {}
                let a = Foo;
                let b = Foo.x;
                let c = #typeof(Foo);
                f(ref Foo);
                """;
        TextRange definition = new SingleLineTextRange(1, 1, 0, 9);
        checkDefinition(code, 3, 10, definition);
        checkDefinition(code, 4, 10, definition);
        checkDefinition(code, 5, 18, definition);
        checkDefinition(code, 6, 8, definition);
    }

    @Test
    public void aliasStaticReferenceTest() {
        checkDefinition("""
                type Num = int;
                let max = Num.MAX_VALUE;
                """,
                2, 12,
                new SingleLineTextRange(1, 1, 0, 8));
    }

    @Test
    public void fieldTest() {
        checkDefinition("""
                class MyClass {
                    value: int;
                }
                let instance: MyClass = new MyClass();
                instance.value = 3;
                """,
                5, 10,
                new SingleLineTextRange(2, 5, 20, 10));
    }

    @Test
    public void constructorTest1() {
        checkDefinition("""
                class MyClass {}
                let instance: MyClass = new MyClass();
                """,
                2, 30,
                new SingleLineTextRange(1, 1, 0, 13));
    }

    @Test
    public void constructorTest2() {
        checkDefinition("""
                class MyClass {
                    constructor() {}
                }
                let instance: MyClass = new MyClass();
                """,
                4, 30,
                new SingleLineTextRange(2, 5, 20, 13));
    }

    @Test
    public void constructorTest3() {
        checkDefinition("""
                class MyClass {
                    constructor() {}
                    constructor(x: int) : this() {}
                }
                """,
                3, 28,
                new SingleLineTextRange(2, 5, 20, 13));
    }

    @Test
    public void constructorTest4() {
        checkDefinition("""
                class BaseClass {
                    constructor(x: int) {}
                }
                class ChildClass : BaseClass {
                    constructor(x: int) : base(x) {}
                }
                """,
                5, 28,
                new SingleLineTextRange(2, 5, 22, 19));
    }

    @Test
    public void methodTest1() {
        checkDefinition("""
                class MyClass {
                    method(x: int): void {}
                }
                let instance: MyClass = new MyClass();
                instance.method(10);
                """,
                5, 12,
                new SingleLineTextRange(2, 5, 20, 20));
    }

    @Test
    public void methodTest2() {
        checkDefinition("""
                class BaseClass {
                    virtual method(x: int): void {}
                }
                class ChildClass : BaseClass {
                    override method(x: int): void {
                        base.method(x + 1);
                    }
                }
                """,
                6, 16,
                new SingleLineTextRange(2, 5, 22, 28));
    }

    @Test
    public void extensionMethodTest() {
        checkDefinition("""
                extension(int) {
                    next(): int = this + 1;
                }
                (0).next();
                """,
                4, 6,
                new SingleLineTextRange(2, 5, 21, 11));
    }

    @Test
    public void importedTypeTest() {
        checkDefinition("""
                import java.lang.Math;
                Math::abs(-10);
                """,
                2, 2,
                new SingleLineTextRange(1, 8, 7, 14));
        checkDefinition("""
                import java.util.*;
                let list: ArrayList;
                """,
                2, 12,
                new SingleLineTextRange(1, 8, 7, 9));
    }

    @Test
    public void typeAliasTest1() {
        checkDefinition("""
                type Int1 = Int2;
                type Int2 = int;
                let a: Int1;
                """,
                3, 9,
                new SingleLineTextRange(1, 1, 0, 9));
    }

    @Test
    public void typeAliasTest2() {
        checkDefinition("""
                type Int1 = Int2;
                type Int2 = int;
                """,
                1, 14,
                new SingleLineTextRange(2, 1, 18, 9));
    }

    private void checkDefinition(String code, int line, int column, TextRange expected) {
        CompilationParameters parameters = new CompilationParametersBuilder()
                .setRoot(ApiRoot.class)
                .build();

        BinderOutput binderOutput = new Analyzer().analyze(code, parameters).binderOutput();
        DefinitionProvider provider = new DefinitionProvider();
        TextRange actual = provider.get(binderOutput, line, column);

        comparator.assertEquals(expected, actual);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }
}