package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.analysis.Analyzer;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.JavaInteropPolicy;
import com.zergatul.scripting.completion.CompletionProviderFactory;
import com.zergatul.scripting.completion.SuggestionInfoFactory;
import com.zergatul.scripting.completion.ClassSuggestion;
import com.zergatul.scripting.completion.ClassSuggestionType;
import com.zergatul.scripting.completion.JavaInteropSuggestionProvider;
import com.zergatul.scripting.runtime.RuntimeType;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.CustomTypeSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.JavaTypeNameSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.MethodSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.PropertySuggestion;
import com.zergatul.scripting.tests.completion.suggestions.Suggestion;
import com.zergatul.scripting.type.FieldPropertyReference;
import com.zergatul.scripting.type.NativeMethodReference;
import com.zergatul.scripting.type.SType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.expressions;
import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.javaPrefix;
import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.types;

public class JavaTypeTests {

    @Test
    public void importPackageTest() {
        assertJavaTypeSuggestions("import <cursor>", "");
        assertJavaTypeSuggestions("import java.util.function.<cursor>", "java.util.function");
        assertJavaTypeSuggestions("import java.lang.Str<cursor>ing;", "java.lang");
    }

    @Test
    public void importedTypeTest() {
        for (String usage : List.of("let m: Map<string, <cursor>>;", "let m: Map<<cursor>", "new Map<<cursor>",
                "Map::of<string, <cursor>>();", "Map::of<<cursor>, int>();")) {
            assertSuggestions("import java.util.Map; " + usage,
                    context -> Lists.of(types, new JavaTypeNameSuggestion(new ClassSuggestion("Map", ClassSuggestionType.CLASS))));
        }
        assertSuggestions("import java.util.ArrayList; let list: <cursor>;",
                context -> Lists.of(types, new JavaTypeNameSuggestion(new ClassSuggestion("ArrayList", ClassSuggestionType.CLASS))));
    }

    @Test
    public void explicitImportShadowsCustomTypeTest() {
        List<Suggestion> expected = new ArrayList<>(types);
        expected.remove(new CustomTypeSuggestion(RuntimeType.class));
        expected.add(new JavaTypeNameSuggestion(new ClassSuggestion("Type", ClassSuggestionType.CLASS)));
        assertSuggestions("import java.lang.reflect.Type; let t: <cursor>;", context -> expected);
    }

    @Test
    public void importedBaseTypeTest() {
        assertSuggestions("import java.util.ArrayList; class Items : <cursor> {}",
                context -> List.of(javaPrefix, new JavaTypeNameSuggestion(new ClassSuggestion("ArrayList", ClassSuggestionType.CLASS))));
    }

    @Test
    public void wildcardTypeTest() {
        ClassSuggestion date = new ClassSuggestion("Date", ClassSuggestionType.CLASS);
        ClassSuggestion list = new ClassSuggestion("ArrayList", ClassSuggestionType.CLASS);
        JavaInteropSuggestionProvider provider = prefix -> switch (prefix) {
            case "java.util" -> List.of(date, list, new ClassSuggestion("function", ClassSuggestionType.PACKAGE));
            case "java.sql" -> List.of(date);
            default -> throw new AssertionError(prefix);
        };
        CompletionTestHelper.assertSuggestions(
                ApiRoot.class, "import java.util.*; import java.sql.*; let x: <cursor>;", provider,
                context -> Lists.of(types, new JavaTypeNameSuggestion(list)));
    }

    @Test
    public void incompleteCreationTest() {
        assertJavaTypeSuggestions("let list = new Java::<cursor>", "");
        assertJavaTypeSuggestions("let list = new Java::java.util.<cursor>", "java.util");
        assertJavaTypeSuggestions("let list = new Java::java.util.Arr<cursor>;", "java.util");
        assertJavaTypeSuggestions("new Java::java.util.Arr<cursor><string>", "java.util");
        assertJavaTypeSuggestions("new Java::java.util.List<Java::java.lang.<cursor>>", "java.lang");
        assertJavaTypeSuggestions("new Java::java.util.<cursor>();", "java.util");
        assertSuggestions("new Java::java.util.List<<cursor>>", context -> types);
        assertSuggestions("let list = new <cursor>;", context -> types);
    }

    @Test
    public void newAfterWhitespaceTest() {
        for (String code : List.of(
                "let x = 1; x = new <cursor>;",
                "x = 1 + new <cursor>;",
                "x = new A <cursor>;",
                "x += new <cursor>;",
                "return new <cursor>;",
                "throw new <cursor>;",
                "if (new <cursor>) {}",
                "let y = true ? new <cursor> : 1;",
                "let y = (new <cursor>);",
                "let y = [new <cursor>];",
                "function f(): int = new <cursor>;",
                "{ let y = new <cursor> }")) {
            assertSuggestions(code, context -> types);
        }
    }

    @Test
    public void qualifiedDeclarationTest() {
        assertJavaTypeSuggestions("function f(): Java::java.util.<cursor>", "java.util");
        assertJavaTypeSuggestions("class C : Java::java.util.<cursor> {}", "java.util");
    }

    @Test
    public void incompleteDoubleColonTest() {
        for (String code : List.of(
                "Java:<cursor>",
                "int:<cursor>",
                "{ Java:<cursor> }",
                "if (int:<cursor>) {}",
                "let x = 1;\nint:<cursor>\nx.toString();",
                "type I = int; I:<cursor>",
                "let x = new Java:<cursor>",
                "let x: Java:<cursor>",
                "class C { field: Java:<cursor> }",
                "Java::java.lang.Math:<cursor>")) {
            CompletionTestHelper.assertSuggestions(ApiRoot.class, code, prefix -> {
                throw new AssertionError("Unexpected Java lookup: " + prefix);
            }, context -> List.of());
        }
    }

    @Test
    public void singleColonTest() {
        assertSuggestions("let Java:<cursor>", context -> types);
        CompletionTestHelper.assertSuggestions(Object.class, "let x = true ? Java:<cursor>;", context -> expressions);
    }

    @Test
    public void packageTest() {
        assertJavaTypeSuggestions("Java::<cursor>", "");
    }

    @Test
    public void partialRootPackageTest() {
        assertJavaTypeSuggestions("Java::a<cursor>", "");
    }

    @Test
    public void rootPackageTest() {
        assertJavaTypeSuggestions("Java::java.<cursor>", "java");
    }

    @Test
    public void nestedPackageTest() {
        assertJavaTypeSuggestions("Java::java.lang.<cursor>", "java.lang");
    }

    @Test
    public void functionParameterTest() {
        assertJavaTypeSuggestions("type Callback = (obj: Java::java.lang.<cursor>) => void;", "java.lang");
    }

    @Test
    public void partialClassNameTest() {
        assertJavaTypeSuggestions("Java::java.lang.Str<cursor>", "java.lang");
    }

    @Test
    public void cursorInMiddleOfNameTest() {
        assertJavaTypeSuggestions("Java::java.la<cursor>ng.String", "java");
    }

    @Test
    public void dollarIsNotSeparatorTest() {
        assertJavaTypeSuggestions("Java::com.example.Outer$In<cursor>", "com.example");
    }

    @Test
    public void disabledInteropTest() {
        var parameters = new CompilationParametersBuilder().setRoot(ApiRoot.class).setPolicy(new JavaInteropPolicy() {
            public boolean isMethodVisible(Method method) { return true; }
            public boolean isJavaTypeUsageAllowed() { return false; }
            public String getJavaTypeUsageError() { return "Disabled"; }
            public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
        }).build();
        var factory = new CompletionProviderFactory<>(new SuggestionInfoFactory(), prefix -> {
            throw new AssertionError("Unexpected Java lookup: " + prefix);
        });
        for (String code : List.of("let a = new ", "let a = new Java::java.util.", "let a: ", "import java.")) {
            var output = new Analyzer().analyze(code, parameters).binderOutput();
            var suggestions = factory.getSuggestions(parameters, output, 1, code.length() + 1);
            Assertions.assertFalse(suggestions.stream().anyMatch(item -> item.insertText().equals("Java::")));
        }
    }

    @Test
    public void noProviderTest() {
        assertSuggestions("Java::<cursor>", context -> List.of());
    }

    @Test
    public void publicInstanceMembersTest() {
        List<Suggestion> suggestions = Arrays.stream(Hashtable.class.getMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> !Modifier.isStatic(m.getModifiers()))
                .map(m -> (Suggestion) MethodSuggestion.getInstance(SType.fromJavaType(Hashtable.class), m))
                .toList();
        assertSuggestions("""
                let table = new Java::java.util.Hashtable();
                table.<cursor>
                """,
                context -> suggestions);
    }

    @Test
    public void publicStaticMembersTest() {
        List<Suggestion> suggestions = new ArrayList<>();
        for (Field field : System.class.getDeclaredFields()) {
            if (!Modifier.isPublic(field.getModifiers())) {
                continue;
            }
            if (!Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            suggestions.add(new PropertySuggestion(new FieldPropertyReference(field)));
        }
        for (Method method : System.class.getMethods()) {
            if (!Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            suggestions.add(new MethodSuggestion(new NativeMethodReference(method)));
        }
        assertSuggestions("""
                Java::java.lang.System::<cursor>
                """,
                context -> suggestions);
    }

    @Test
    public void privateInstanceMembersTest() {
        List<Suggestion> suggestions = new ArrayList<>();
        suggestions.add(PropertySuggestion.getInstance(MyClass.class, "field"));
        suggestions.add(MethodSuggestion.getInstance(MyClass.class, "getField"));
        suggestions.add(MethodSuggestion.getInstance(MyClass.class, "setField"));
        assertSuggestions("""
                let instance = new Java::com.zergatul.scripting.tests.completion.JavaTypeTests$MyClass();
                instance.#<cursor>
                """,
                context -> suggestions);
    }

    @Test
    public void privateStaticMembersTest() {
        List<Suggestion> suggestions = new ArrayList<>();
        suggestions.add(PropertySuggestion.getStatic(MyClass.class, "staticField"));
        suggestions.add(MethodSuggestion.getStatic(MyClass.class, "staticMethod"));
        assertSuggestions("""
                Java::com.zergatul.scripting.tests.completion.JavaTypeTests$MyClass::#<cursor>
                """,
                context -> suggestions);
    }

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    private void assertJavaTypeSuggestions(String code, String expectedPrefix) {
        List<String> prefixes = new ArrayList<>();
        List<ClassSuggestion> suggestions = List.of(
                new ClassSuggestion("reflect", ClassSuggestionType.PACKAGE),
                new ClassSuggestion("String", ClassSuggestionType.CLASS));
        JavaInteropSuggestionProvider provider = prefix -> {
            prefixes.add(prefix);
            return suggestions;
        };

        CompletionTestHelper.assertSuggestions(
                ApiRoot.class,
                code,
                provider,
                context -> suggestions.stream()
                        .map(JavaTypeNameSuggestion::new)
                        .map(suggestion -> (Suggestion) suggestion)
                        .toList());
        Assertions.assertEquals(List.of(expectedPrefix), prefixes);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }

    @SuppressWarnings("unused")
    public static class MyClass {

        private static int staticField;
        private int field = 100;

        private static void staticMethod() {}

        private int getField() {
            return field;
        }

        private void setField(int value) {
            field = value;
        }
    }
}