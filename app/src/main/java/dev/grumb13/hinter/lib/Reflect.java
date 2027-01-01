package dev.grumb13.hinter.lib;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Java, because Kotlin can only pass a ready-made argument array to a vararg method by copying it. */
final class Reflect {
    private Reflect() {
    }

    static Object call(Method method, Object target, Object[] args)
            throws IllegalAccessException, InvocationTargetException {
        return method.invoke(target, args);
    }
}
