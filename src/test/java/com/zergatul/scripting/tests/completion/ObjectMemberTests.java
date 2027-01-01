package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.HideObjectMethods;
import com.zergatul.scripting.ScriptApi;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import com.zergatul.scripting.type.SFloat;
import com.zergatul.scripting.type.SInt;
import com.zergatul.scripting.type.SType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.expressions;
import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.objectMethods;

public class ObjectMemberTests {

    @Test
    public void beforeDotTest() {
        assertSuggestions("""
                let x: int = 123;
                x<cursor>.
                x.toString();
                """,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "api"),
                        new LocalVariableSuggestion(context, "x")));
    }

    @Test
    public void intVariableNoSymbolsTest() {
        assertSuggestions("""
                let x: int = 123;
                x.<cursor>
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SInt.instance, "toInt8"),
                        MethodSuggestion.getInstance(SInt.instance, "toInt16"),
                        MethodSuggestion.getInstance(SInt.instance, "toString"),
                        MethodSuggestion.getInstance(SInt.instance, "toStandardString")));
    }

    @Test
    public void intVariableWithSymbolsTest() {
        assertSuggestions("""
                let x: int = 123;
                x.<cursor>a
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SInt.instance, "toInt8"),
                        MethodSuggestion.getInstance(SInt.instance, "toInt16"),
                        MethodSuggestion.getInstance(SInt.instance, "toString"),
                        MethodSuggestion.getInstance(SInt.instance, "toStandardString")));
    }

    @Test
    public void intVariableValidMethodTest() {
        assertSuggestions("""
                let x: int = 123;
                x.toString<cursor>();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SInt.instance, "toInt8"),
                        MethodSuggestion.getInstance(SInt.instance, "toInt16"),
                        MethodSuggestion.getInstance(SInt.instance, "toString"),
                        MethodSuggestion.getInstance(SInt.instance, "toStandardString")));
    }

    @Test
    public void staticReferenceNoSymbolsTest() {
        assertSuggestions("""
                let x: int = 123;
                int.<cursor>
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getStatic(SInt.instance, "tryParse"),
                        PropertySuggestion.getStatic(SInt.instance, "MIN_VALUE"),
                        PropertySuggestion.getStatic(SInt.instance, "MAX_VALUE")));
    }

    @Test
    public void staticReferenceDoubleColonTest() {
        assertSuggestions("int::<cursor>",
                context -> List.of(
                        MethodSuggestion.getStatic(SInt.instance, "tryParse"),
                        PropertySuggestion.getStatic(SInt.instance, "MIN_VALUE"),
                        PropertySuggestion.getStatic(SInt.instance, "MAX_VALUE")));
    }

    @Test
    public void staticReferenceWithSymbolsTest() {
        assertSuggestions("""
                let x: int = 123;
                let y: int = 456;
                int.abc<cursor>
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getStatic(SInt.instance, "tryParse"),
                        PropertySuggestion.getStatic(SInt.instance, "MIN_VALUE"),
                        PropertySuggestion.getStatic(SInt.instance, "MAX_VALUE")));
    }

    @Test
    public void staticConstantSimpleTest1() {
        assertSuggestions("""
                api.<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest2() {
        assertSuggestions("""
                api.abc<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest3() {
        assertSuggestions("""
                api.<cursor>();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest4() {
        assertSuggestions("""
                api.abc<cursor>();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest5() {
        assertSuggestions("""
                let x = 1;
                api.<cursor>
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest6() {
        assertSuggestions("""
                let x = 1;
                api.abc<cursor>
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest7() {
        assertSuggestions("""
                let x = 1;
                api.<cursor>()
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void staticConstantSimpleTest8() {
        assertSuggestions("""
                let x = 1;
                api.abc<cursor>()
                x.toString();
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SType.fromJavaType(SomeApi.class), "doSomething")));
    }

    @Test
    public void integerLiteralTest() {
        assertSuggestions("""
                let a = 1.<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SInt.instance, "toInt8"),
                        MethodSuggestion.getInstance(SInt.instance, "toInt16"),
                        MethodSuggestion.getInstance(SInt.instance, "toString"),
                        MethodSuggestion.getInstance(SInt.instance, "toStandardString")));
    }

    @Test
    public void floatLiteralTest() {
        assertSuggestions("""
                let a = 0.1.<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SFloat.instance, "toString"),
                        MethodSuggestion.getInstance(SFloat.instance, "toStandardString")));
    }

    @Test
    public void inheritedAnnotationKeepsOverrideVisibleTest() {
        assertSuggestions("""
                let api2 = new Java::com.zergatul.scripting.tests.completion.ObjectMemberTests$DerivedApi();
                api2.<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SomeApi.class, "doSomething"),
                        MethodSuggestion.getInstance(DerivedApi.class, "toString")));
    }

    @Test
    public void annotatedBaseClassTest() {
        assertSuggestions("""
                class Child : Java::com.zergatul.scripting.tests.completion.ObjectMemberTests$SomeApi {
                    test(): void { base.<cursor> }
                }
                """,
                context -> List.of(MethodSuggestion.getInstance(SomeApi.class, "doSomething")));
        assertSuggestions("""
                class Child : Java::com.zergatul.scripting.tests.completion.ObjectMemberTests$SomeApi {
                    override toString(): string = "child";
                }
                new Child().<cursor>
                """,
                context -> List.of(
                        MethodSuggestion.getInstance(SomeApi.class, "doSomething"),
                        MethodSuggestion.getInstance(context, "Child", "toString")));
    }

    @Test
    public void interfaceObjectMethodsTest() {
        assertSuggestions("""
                let task: Java::java.lang.Runnable = () => {};
                task.<cursor>
                """,
                context -> Lists.of(objectMethods, MethodSuggestion.getInstance(Runnable.class, "run")));
    }

    @Test
    public void builtInObjectMethodsHiddenTest() {
        assertSuggestions("let array = [1, 2]; array.<cursor>",
                context -> List.of(PropertySuggestion.getInstance(int[].class, "length")));
        assertSuggestions("let f: int => int = x => x; f.<cursor>", context -> List.of());
    }

    @Test
    public void inheritedScriptApiTest() {
        assertSuggestions("let obj = new Java::com.zergatul.scripting.tests.completion.ObjectMemberTests$ChildApi(); obj.<cursor>",
                context -> List.of(MethodSuggestion.getInstance(BaseApi.class, "work")));
    }

    @ScriptApi
    public static class BaseApi {
        public void work() {}
    }

    public static class ChildApi extends BaseApi {}

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    public static class ApiRoot {
        public static SomeApi api;
    }

    public static class DerivedApi extends SomeApi {
        @Override
        public String toString() {
            return "derived";
        }
    }

    @HideObjectMethods
    public static class SomeApi {
        public void doSomething() {}
    }
}