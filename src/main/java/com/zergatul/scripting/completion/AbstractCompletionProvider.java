package com.zergatul.scripting.completion;

import com.zergatul.scripting.HideObjectMethods;
import com.zergatul.scripting.ScriptApi;
import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.compiler.JavaInteropPolicy;
import com.zergatul.scripting.type.MethodReference;
import com.zergatul.scripting.type.NativeMethodReference;
import com.zergatul.scripting.type.SClassType;
import com.zergatul.scripting.type.SCustomType;
import com.zergatul.scripting.type.SDeclaredType;
import com.zergatul.scripting.type.SType;

import java.util.List;

public abstract class AbstractCompletionProvider<T> {

    protected final SuggestionFactory<T> factory;

    protected AbstractCompletionProvider(SuggestionFactory<T> factory) {
        this.factory = factory;
    }

    protected static boolean suggestMethod(CompilationParameters parameters, SType receiver, MethodReference method) {
        if (!(method instanceof NativeMethodReference nativeMethod)) {
            return true;
        }
        if (nativeMethod.getUnderlying().getDeclaringClass() == Object.class && hideObjectMethods(receiver)) {
            return false;
        }
        JavaInteropPolicy policy = parameters.getInteropPolicy();
        return policy == null || policy.isMethodVisible(nativeMethod.getUnderlying());
    }

    private static boolean hideObjectMethods(SType receiver) {
        while (receiver instanceof SDeclaredType declared) {
            receiver = declared.getBaseType();
        }
        if (receiver instanceof SClassType || receiver instanceof SCustomType) {
            Class<?> clazz = receiver.getJavaClass();
            return clazz.isAnnotationPresent(HideObjectMethods.class) || clazz.isAnnotationPresent(ScriptApi.class);
        }
        // Built-in types expose a curated set of suggestions.
        return true;
    }

    public abstract List<T> provide(CompilationParameters parameters, BinderOutput output, CompletionContext context);
}