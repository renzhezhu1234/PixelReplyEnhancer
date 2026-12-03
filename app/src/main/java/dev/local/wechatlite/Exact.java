package dev.local.wechatlite;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

final class Exact {
    static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    static Method method(Class<?> owner, boolean isStatic, Class<?> result, String name,
                         Class<?>... parameters) throws ReflectiveOperationException {
        Method match = null;
        for (Method m : owner.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getReturnType() != result ||
                    isStatic != Modifier.isStatic(m.getModifiers()) ||
                    !Arrays.equals(parameters, m.getParameterTypes())) continue;
            if (match != null) throw new NoSuchMethodException("ambiguous member");
            match = m;
        }
        if (match == null) throw new NoSuchMethodException("missing member");
        match.setAccessible(true);
        return match;
    }
    private Exact() {}
}
