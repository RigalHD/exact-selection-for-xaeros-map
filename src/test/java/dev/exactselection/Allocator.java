package dev.exactselection;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Creates objects without running their constructors, as the fake game objects of the checks need. It reaches
 * {@code sun.misc.Unsafe} by reflection: naming the type is a compiler warning since Java 25, and the build fails on
 * warnings.
 */
final class Allocator {
    private final Object unsafe;
    private final Method allocate;

    private Allocator(Object unsafe, Method allocate) {
        this.unsafe = unsafe;
        this.allocate = allocate;
    }

    static Allocator get() throws ReflectiveOperationException {
        Class<?> type = Class.forName("sun.misc.Unsafe");
        Field instance = type.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return new Allocator(instance.get(null), type.getMethod("allocateInstance", Class.class));
    }

    Object allocateInstance(Class<?> type) throws ReflectiveOperationException {
        return allocate.invoke(unsafe, type);
    }
}
