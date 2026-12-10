package com.tac5studios.elementseconomy.bridge;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

/**
 * Reflection helpers for the bridges. Other mods' classes are looked up by name and their interfaces are
 * answered with proxies, so Elements: Economy never links against another mod's classes.
 */
public final class Proxies {

    /** Returned by a {@link Calls} for a method it doesn't answer. */
    public static final Object UNHANDLED = new Object();

    /** Answers one proxy's method calls by name. */
    @FunctionalInterface
    public interface Calls {
        Object call(String method, Object[] args) throws Throwable;
    }

    private Proxies() {}

    public static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, true, Proxies.class.getClassLoader());
    }

    /**
     * A proxy for the named interfaces. {@code self} is what the proxy stands for: equals, hashCode and
     * toString use it, and {@link #self(Object)} gives it back.
     */
    public static Object make(Object self, Calls calls, String... interfaces) throws ClassNotFoundException {
        Class<?>[] types = new Class<?>[interfaces.length];
        for (int i = 0; i < interfaces.length; i++) types[i] = type(interfaces[i]);
        return Proxy.newProxyInstance(Proxies.class.getClassLoader(), types, new Handler(self, calls));
    }

    /** What one of our proxies stands for, or null when the object isn't ours. */
    public static Object self(Object proxy) {
        if (proxy == null || !Proxy.isProxyClass(proxy.getClass())) return null;
        return Proxy.getInvocationHandler(proxy) instanceof Handler h ? h.self : null;
    }

    public static Object call(Object target, String method, Object... args) throws ReflectiveOperationException {
        return find(target.getClass(), method, args, false).invoke(target, args);
    }

    public static Object callStatic(String type, String method, Object... args) throws ReflectiveOperationException {
        return find(type(type), method, args, true).invoke(null, args);
    }

    public static Object construct(String type, Object... args) throws ReflectiveOperationException {
        for (var c : type(type).getConstructors()) {
            if (fits(c.getParameterTypes(), args)) return c.newInstance(args);
        }
        throw new NoSuchMethodException(type + " constructor with " + args.length + " arguments");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object constant(String enumType, String name) throws ClassNotFoundException {
        return Enum.valueOf((Class) type(enumType), name);
    }

    /** A public method that takes these arguments, taken from a public type when the object's own class is hidden. */
    private static Method find(Class<?> type, String name, Object[] args, boolean isStatic) throws NoSuchMethodException {
        Method found = null;
        for (Method m : type.getMethods()) {
            if (!m.getName().equals(name) || Modifier.isStatic(m.getModifiers()) != isStatic || !fits(m.getParameterTypes(), args)) continue;
            if (Modifier.isPublic(m.getDeclaringClass().getModifiers())) return m;
            if (found == null) found = m;
        }
        if (found == null) throw new NoSuchMethodException(type.getName() + "." + name + " with " + args.length + " arguments");
        Method open = fromPublicType(type, found);
        return open != null ? open : found;
    }

    private static boolean fits(Class<?>[] params, Object[] args) {
        if (params.length != args.length) return false;
        for (int i = 0; i < params.length; i++) {
            Class<?> p = params[i].isPrimitive() ? boxed(params[i]) : params[i];
            if (args[i] == null ? params[i].isPrimitive() : !p.isInstance(args[i])) return false;
        }
        return true;
    }

    private static Class<?> boxed(Class<?> primitive) {
        return java.lang.invoke.MethodType.methodType(primitive).wrap().returnType();
    }

    private static Method fromPublicType(Class<?> type, Method m) {
        for (Class<?> t = type; t != null; t = t.getSuperclass()) {
            for (Class<?> i : t.getInterfaces()) {
                Method hit = fromInterface(i, m);
                if (hit != null) return hit;
            }
            if (t != type && Modifier.isPublic(t.getModifiers())) {
                try {
                    return t.getMethod(m.getName(), m.getParameterTypes());
                } catch (NoSuchMethodException ignored) {
                    // not on this class
                }
            }
        }
        return null;
    }

    private static Method fromInterface(Class<?> i, Method m) {
        if (Modifier.isPublic(i.getModifiers())) {
            try {
                return i.getMethod(m.getName(), m.getParameterTypes());
            } catch (NoSuchMethodException ignored) {
                // not declared here
            }
        }
        for (Class<?> sup : i.getInterfaces()) {
            Method hit = fromInterface(sup, m);
            if (hit != null) return hit;
        }
        return null;
    }

    private record Handler(Object self, Calls calls) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            Object[] a = args == null ? new Object[0] : args;
            switch (method.getName()) {
                case "equals" -> {
                    if (a.length == 1) return proxy == a[0] || self.equals(Proxies.self(a[0]));
                }
                case "hashCode" -> {
                    if (a.length == 0) return self.hashCode();
                }
                case "toString" -> {
                    if (a.length == 0) return self.toString();
                }
                default -> {}
            }
            Object out;
            try {
                out = calls.call(method.getName(), a);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
            if (out != UNHANDLED) return out;
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            throw new UnsupportedOperationException(method.getDeclaringClass().getSimpleName() + "." + method.getName());
        }
    }
}
