package com.zergatul.scripting.tests.formatting;

import com.zergatul.scripting.formatting.MethodSignatureFormatter;
import com.zergatul.scripting.formatting.TypeDisplayFormatter;
import com.zergatul.scripting.type.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DisplayFormatterTests {

    private final TypeDisplayFormatter typeFormatter = new TypeDisplayFormatter(Class::getSimpleName);

    @Test
    public void typeTest() {
        SType javaType = SClassType.create(JavaType.class);

        Assertions.assertEquals("JavaType", typeFormatter.format(javaType));
        Assertions.assertEquals("JavaType[]", typeFormatter.format(new SArrayType(javaType)));
        Assertions.assertEquals("Future<JavaType>", typeFormatter.format(new SFuture(javaType)));
        Assertions.assertEquals(
                "JavaType => JavaType",
                typeFormatter.format(new SStaticFunction(
                        javaType,
                        new MethodParameter[] { new MethodParameter("value", javaType) })));
    }

    @Test
    public void parameterizedTypeTest() throws Exception {
        SType type = SType.fromJavaType(JavaType.class.getField("items").getGenericType());
        Assertions.assertEquals("Map<string, List<? extends JavaType[]>>", typeFormatter.format(type));
    }

    @Test
    public void functionPrecedenceTest() {
        SType mapper = new SGenericFunction(SInt.instance, new SType[] { SInt.instance });
        SType higherOrder = new SGenericFunction(mapper, new SType[] { mapper });
        SType array = new SArrayType(mapper);
        SType returnsArray = new SGenericFunction(new SArrayType(SInt.instance), new SType[] { SInt.instance });

        Assertions.assertEquals("(int => int) => int => int", typeFormatter.format(higherOrder));
        Assertions.assertEquals("(int => int)[]", typeFormatter.format(array));
        Assertions.assertEquals("int => int[]", typeFormatter.format(returnsArray));
        for (SType type : new SType[] { higherOrder, array, returnsArray }) {
            Assertions.assertEquals(typeFormatter.format(type), type.toString());
        }
    }

    @Test
    public void methodSignatureTest() {
        MethodReference method = MemberLookup.getMethods(SType.fromJavaType(JavaType.class)).stream()
                .filter(candidate -> !candidate.isStatic())
                .filter(candidate -> candidate.getName().equals("convert"))
                .findFirst()
                .orElseThrow();
        MethodSignatureFormatter formatter = new MethodSignatureFormatter(typeFormatter);

        Assertions.assertEquals(
                "JavaType.convert(value: JavaType): JavaType",
                formatter.format(method));
        Assertions.assertEquals(
                "(value: JavaType)",
                formatter.formatParameters(method.getParameters()));
    }

    @Test
    public void syntheticInterfaceTest() {
        Assertions.assertEquals(
                "{ toString(): string }",
                typeFormatter.format(SStringConvertible.instance));
    }

    @Test
    public void functionalInterfaceTest() {
        Assertions.assertEquals(
                "() => void",
                typeFormatter.format(SType.fromJavaType(Runnable.class)));

        Assertions.assertEquals(
                "JavaInterface => JavaInterface",
                typeFormatter.format(SType.fromJavaType(JavaInterface.class)));

        Assertions.assertEquals(
                "() => () => JavaInterfaceA",
                typeFormatter.format(SType.fromJavaType(JavaInterfaceA.class)));
    }

    @SuppressWarnings("unused")
    public static class JavaType {
        public java.util.Map<String, java.util.List<? extends JavaType[]>> items;

        public JavaType convert(JavaType value) {
            return value;
        }
    }

    @SuppressWarnings("unused")
    public interface JavaInterface {
        JavaInterface convert(JavaInterface value);
    }

    @SuppressWarnings("unused")
    public interface JavaInterfaceA {
        JavaInterfaceB convert();
    }

    @SuppressWarnings("unused")
    public interface JavaInterfaceB {
        JavaInterfaceA convert();
    }
}