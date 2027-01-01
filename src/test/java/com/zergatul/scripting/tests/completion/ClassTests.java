package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import com.zergatul.scripting.type.SAliasType;
import com.zergatul.scripting.type.SJavaObject;
import com.zergatul.scripting.type.SType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.*;

public class ClassTests {

    @Test
    public void suggestClassAsTypeTest() {
        assertSuggestions("""
                class Class {}
                <cursor>
                """,
                context -> Lists.of(
                        unitMembers,
                        statements,
                        new KeywordSuggestion(TokenType.ASYNC),
                        new ClassSuggestion(context, "Class"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void fieldTypeTest() {
        assertSuggestions("class Class { Java:<cursor> }",
                context -> Lists.of(types, new ClassSuggestion(context, "Class")));
        assertSuggestions("class Class { value: <cursor>; }",
                context -> Lists.of(types, new ClassSuggestion(context, "Class")));
    }

    @Test
    public void methodReturnTypeTest() {
        assertSuggestions("class Class { getValue(): <cursor> {} }",
                context -> Lists.of(types, new ClassSuggestion(context, "Class"), new KeywordSuggestion(TokenType.VOID)));
    }

    @Test
    public void memberSuggestionsTest1() {
        assertSuggestions("""
                class Class {
                    <cursor>
                }
                """,
                context -> List.of(
                        new KeywordSuggestion(TokenType.ASYNC),
                        new KeywordSuggestion(TokenType.VIRTUAL),
                        new KeywordSuggestion(TokenType.OVERRIDE),
                        new KeywordSuggestion(TokenType.PUBLIC),
                        new KeywordSuggestion(TokenType.PROTECTED),
                        new KeywordSuggestion(TokenType.PRIVATE),
                        new KeywordSuggestion(TokenType.CONSTRUCTOR)));
    }

    @Test
    public void memberSuggestionsTest2() {
        assertSuggestions("""
                class Class {
                    x: int;
                    <cursor>
                }
                """,
                context -> List.of(
                        new KeywordSuggestion(TokenType.ASYNC),
                        new KeywordSuggestion(TokenType.VIRTUAL),
                        new KeywordSuggestion(TokenType.OVERRIDE),
                        new KeywordSuggestion(TokenType.PUBLIC),
                        new KeywordSuggestion(TokenType.PROTECTED),
                        new KeywordSuggestion(TokenType.PRIVATE),
                        new KeywordSuggestion(TokenType.CONSTRUCTOR)));
    }

    @Test
    public void memberSuggestionsTest3() {
        assertSuggestions("""
                class Class {
                    x: int;
                    <cursor>
                    constructor(){}
                }
                """,
                context -> List.of(
                        new KeywordSuggestion(TokenType.ASYNC),
                        new KeywordSuggestion(TokenType.VIRTUAL),
                        new KeywordSuggestion(TokenType.OVERRIDE),
                        new KeywordSuggestion(TokenType.PUBLIC),
                        new KeywordSuggestion(TokenType.PROTECTED),
                        new KeywordSuggestion(TokenType.PRIVATE),
                        new KeywordSuggestion(TokenType.CONSTRUCTOR)));
    }

    @Test
    public void constructorTest() {
        assertSuggestions("""
                class Class {
                    constructor(a: int, b: string) {<cursor>}
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        statements,
                        new ClassSuggestion(context, "Class"),
                        new ThisSuggestion(context, "Class"),
                        new BaseSuggestion(SJavaObject.instance),
                        new StaticConstantSuggestion(context, "intStorage"),
                        LocalVariableSuggestion.getParameter(context, "a"),
                        LocalVariableSuggestion.getParameter(context, "b")));
    }

    @Test
    public void methodTest() {
        assertSuggestions("""
                class Class {
                    method(x: int, y: int): void {<cursor>}
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        statements,
                        new ClassSuggestion(context, "Class"),
                        new ThisSuggestion(context, "Class"),
                        new BaseSuggestion(SJavaObject.instance),
                        MethodSuggestion.getInstance(context, "Class", "method"),
                        new StaticConstantSuggestion(context, "intStorage"),
                        LocalVariableSuggestion.getParameter(context, "x"),
                        LocalVariableSuggestion.getParameter(context, "y")));
    }

    @Test
    public void thisTest() {
        assertSuggestions("""
                class Class {
                    a: int;
                    b: float;
                    method1(x: int, y: int): void {}
                    method2(s: string): void {}
                    method3(): void {
                        this.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "a"),
                        PropertySuggestion.getInstance(context, "Class", "b"),
                        MethodSuggestion.getInstance(context, "Class", "method1"),
                        MethodSuggestion.getInstance(context, "Class", "method2"),
                        MethodSuggestion.getInstance(context, "Class", "method3")));
    }

    @Test
    public void fieldSuggestionTest() {
        assertSuggestions("""
                class Class {
                    a: int;
                    b: float;
                    method1(x: int, y: int): void {}
                    method2(s: string): void {}
                    method3(): void {
                        <cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new ClassSuggestion(context, "Class"),
                        new ThisSuggestion(context, "Class"),
                        new BaseSuggestion(SJavaObject.instance),
                        PropertySuggestion.getInstance(context, "Class", "a"),
                        PropertySuggestion.getInstance(context, "Class", "b"),
                        MethodSuggestion.getInstance(context, "Class", "method1"),
                        MethodSuggestion.getInstance(context, "Class", "method2"),
                        MethodSuggestion.getInstance(context, "Class", "method3")));
    }

    @Test
    public void arrowMethodTest() {
        assertSuggestions("""
                class Class {
                    a: int;
                    method(x: int): void = <cursor>
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new ClassSuggestion(context, "Class"),
                        new ThisSuggestion(context, "Class"),
                        new BaseSuggestion(SJavaObject.instance),
                        PropertySuggestion.getInstance(context, "Class", "a"),
                        MethodSuggestion.getInstance(context, "Class", "method"),
                        LocalVariableSuggestion.getParameter(context, "x")));
    }

    // TODO: constructor calls?

    @Test
    public void suggestTypesForBaseClassTest1() {
        assertSuggestions("""
                class ClassA {}
                class ClassB : <cursor>
                """,
                context -> List.of(
                        javaPrefix,
                        new ClassSuggestion(context, "ClassA")));
    }

    @Test
    public void suggestTypesForBaseClassTest2() {
        assertSuggestions("""
                class ClassA {}
                class ClassB : <cursor>
                let x = 123;
                """,
                context -> List.of(
                        javaPrefix,
                        new ClassSuggestion(context, "ClassA")));
    }

    @Test
    public void suggestTypesForBaseClassTest3() {
        assertSuggestions("""
                class ClassA {}
                class ClassB : C<cursor> {}
                """,
                context -> List.of(
                        javaPrefix,
                        new ClassSuggestion(context, "ClassA")));
    }

    @Test
    public void interfaceInheritanceTest() {
        assertSuggestions("""
                type Runnable = Java::java.lang.Runnable;
                class ClassA {}
                class ClassB : <cursor>
                """,
                context -> List.of(
                        javaPrefix,
                        new ClassSuggestion(context, "ClassA"),
                        new TypeAliasSuggestion(new SAliasType("Runnable", SType.fromJavaType(Runnable.class)))));
    }

    @Test
    public void multipleInheritanceTest() {
        assertSuggestions("""
                type Runnable = Java::java.lang.Runnable;
                class ClassA {}
                class ClassB : ClassA, <cursor>
                """,
                context -> List.of(
                        javaPrefix,
                        new ClassSuggestion(context, "ClassA"),
                        new TypeAliasSuggestion(new SAliasType("Runnable", SType.fromJavaType(Runnable.class)))));
    }

    @Test
    public void suggestBaseMethodsTest1() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        <cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        statements,
                        new ClassSuggestion(context, "ClassA"),
                        new ClassSuggestion(context, "ClassB"),
                        new ThisSuggestion(context, "ClassB"),
                        new BaseSuggestion(context, "ClassA"),
                        MethodSuggestion.getInstance(context, "ClassA", "method1"),
                        MethodSuggestion.getInstance(context, "ClassB", "method2"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void suggestBaseMethodsTest2() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        this.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "ClassA", "method1"),
                        MethodSuggestion.getInstance(context, "ClassB", "method2")));
    }

    @Test
    public void suggestBaseMethodsTest3() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        base.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "ClassA", "method1")));
    }

    @Test
    public void suggestBaseMethodsTest4() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        base.<cursor>a();
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "ClassA", "method1")));
    }

    @Test
    public void suggestBaseMethodsTest5() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        base.a<cursor>();
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "ClassA", "method1")));
    }

    @Test
    public void suggestBaseMethodsTest6() {
        assertSuggestions("""
                class ClassA {
                    method1(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        base.method1<cursor>();
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "ClassA", "method1")));
    }

    @Test
    public void constructorInitializerTest() {
        assertSuggestions("""
                class ClassA {
                    constructor(v: int) {}
                    constructor(x: int, y: int) : this(<cursor>)
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new ClassSuggestion(context, "ClassA"),
                        LocalVariableSuggestion.getParameter(context, "x"),
                        LocalVariableSuggestion.getParameter(context, "y"),
                        new BaseSuggestion(SJavaObject.instance),
                        new ThisSuggestion(context, "ClassA")));
    }

    @Test
    public void constructorArrowNameExpressionTest() {
        assertSuggestions("""
                class ClassA {
                    constructor() = t<cursor>
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        expressions,
                        new BaseSuggestion(SJavaObject.instance),
                        new ThisSuggestion(context, "ClassA"),
                        new ClassSuggestion(context, "ClassA"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void methodArrowNameExpressionTest() {
        assertSuggestions("""
                class ClassA {
                    method(): void = t<cursor>
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        expressions,
                        new BaseSuggestion(SJavaObject.instance),
                        new ThisSuggestion(context, "ClassA"),
                        new ClassSuggestion(context, "ClassA"),
                        MethodSuggestion.getInstance(context, "ClassA", "method"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void unaryOperatorOverloadTest1() {
        assertSuggestions("""
                class ClassA {
                    operator [+] (instance: ClassA): int = <cursor>
                }
                """,
                context -> Lists.of(
                        expressions,
                        new ClassSuggestion(context, "ClassA"),
                        LocalVariableSuggestion.getParameter(context, "instance"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void unaryOperatorOverloadTest2() {
        assertSuggestions("""
                class ClassA {
                    operator [+] (instance: ClassA): int {
                        return 10 + <cursor>
                    }
                }
                """,
                context -> Lists.of(
                        expressions,
                        new ClassSuggestion(context, "ClassA"),
                        LocalVariableSuggestion.getParameter(context, "instance"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void binaryOperatorOverloadTest1() {
        assertSuggestions("""
                class ClassA {
                    operator [+] (instance1: ClassA, instance2: ClassA): int = <cursor>
                }
                """,
                context -> Lists.of(
                        expressions,
                        new ClassSuggestion(context, "ClassA"),
                        LocalVariableSuggestion.getParameter(context, "instance1"),
                        LocalVariableSuggestion.getParameter(context, "instance2"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void binaryOperatorOverloadTest2() {
        assertSuggestions("""
                class ClassA {
                    operator [+] (instance1: ClassA, instance2: ClassA): int {
                        return 10 + <cursor>
                    }
                }
                """,
                context -> Lists.of(
                        expressions,
                        new ClassSuggestion(context, "ClassA"),
                        LocalVariableSuggestion.getParameter(context, "instance1"),
                        LocalVariableSuggestion.getParameter(context, "instance2"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void visibilityMembersOnThisTest() {
        assertSuggestions("""
                class Class {
                    public publicField: int;
                    protected protectedField: int;
                    private privateField: int;
                    public publicMethod(): void {}
                    protected protectedMethod(): void {}
                    private privateMethod(): void {}
                    test(): void {
                        this.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "publicField"),
                        PropertySuggestion.getInstance(context, "Class", "protectedField"),
                        PropertySuggestion.getInstance(context, "Class", "privateField"),
                        MethodSuggestion.getInstance(context, "Class", "publicMethod"),
                        MethodSuggestion.getInstance(context, "Class", "protectedMethod"),
                        MethodSuggestion.getInstance(context, "Class", "privateMethod"),
                        MethodSuggestion.getInstance(context, "Class", "test")));
    }

    @Test
    public void visibilityMembersOutsideClassTest() {
        assertSuggestions("""
                class Class {
                    public publicField: int;
                    protected protectedField: int;
                    private privateField: int;
                    public publicMethod(): void {}
                    protected protectedMethod(): void {}
                    private privateMethod(): void {}
                }
                new Class().<cursor>
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "publicField"),
                        MethodSuggestion.getInstance(context, "Class", "publicMethod")));
    }

    @Test
    public void inheritedVisibilityMembersTest() {
        assertSuggestions("""
                class Base {
                    public publicField: int;
                    protected protectedField: int;
                    private privateField: int;
                    public publicMethod(): void {}
                    protected protectedMethod(): void {}
                    private privateMethod(): void {}
                }
                class Child : Base {
                    test(): void {
                        this.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Child", "publicField"),
                        PropertySuggestion.getInstance(context, "Child", "protectedField"),
                        MethodSuggestion.getInstance(context, "Child", "test"),
                        MethodSuggestion.getInstance(context, "Child", "publicMethod"),
                        MethodSuggestion.getInstance(context, "Child", "protectedMethod")));
    }

    @Test
    public void protectedMembersTest1() {
        assertSuggestions("""
                class Class : Java::com.zergatul.scripting.tests.completion.ClassTests$TestClass {
                    constructor() {
                        <cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        statements,
                        new ThisSuggestion(context, "Class"),
                        new BaseSuggestion(SType.fromJavaType(TestClass.class)),
                        new ClassSuggestion(context, "Class"),
                        PropertySuggestion.getInstance(context, "Class", "field"),
                        MethodSuggestion.getInstance(context, "Class", "method"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void protectedMembersTest2() {
        assertSuggestions("""
                class Class : Java::com.zergatul.scripting.tests.completion.ClassTests$TestClass {
                    constructor() {
                        base.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        MethodSuggestion.getInstance(context, "Class", "method")));
    }

    @Test
    public void protectedMembersTest3() {
        assertSuggestions("""
                class Class : Java::com.zergatul.scripting.tests.completion.ClassTests$TestClass {
                    constructor() {
                        this.<cursor>
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "field"),
                        MethodSuggestion.getInstance(context, "Class", "method")));
    }

    @Test
    public void protectedMembersOnCapturedThisInLambdaTest() {
        assertSuggestions("""
                type Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class : Java::com.zergatul.scripting.tests.completion.ClassTests$TestClass {
                    execute(): void {
                        let run = new Run();
                        let self = this;
                        run.once(() => self.<cursor>);
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "field"),
                        MethodSuggestion.getInstance(context, "Class", "method"),
                        MethodSuggestion.getInstance(context, "Class", "execute")));
    }

    @Test
    public void privateMembersOnCapturedThisInLambdaTest() {
        assertSuggestions("""
                type Run = Java::com.zergatul.scripting.tests.compiler.helpers.Run;

                class Class {
                    private field: int;
                    private method(): void {}

                    execute(): void {
                        let run = new Run();
                        let self = this;
                        run.once(() => self.<cursor>);
                    }
                }
                """,
                context -> Lists.of(
                        objectMethods,
                        PropertySuggestion.getInstance(context, "Class", "field"),
                        MethodSuggestion.getInstance(context, "Class", "method"),
                        MethodSuggestion.getInstance(context, "Class", "execute")));
    }

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }

    @SuppressWarnings("unused")
    public static class TestClass {

        protected int field;

        protected int method() {
            return 123;
        }
    }
}