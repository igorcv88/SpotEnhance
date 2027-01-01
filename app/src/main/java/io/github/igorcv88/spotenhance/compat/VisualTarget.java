package io.github.igorcv88.spotenhance.compat;

import java.lang.reflect.Array;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Exact Dalvik/JVM method, constructor, and field descriptors with fail-closed resolution. */
public final class VisualTarget {
    private VisualTarget() {}

    public static final class MethodTarget {
        private final String descriptor;
        private final String ownerClassName;
        private final String memberName;
        private final List<String> paramDescriptors;
        private final String returnDescriptor;

        public MethodTarget(String descriptor) {
            if (descriptor == null) throw new IllegalArgumentException("Null method descriptor");
            int arrow = descriptor.indexOf("->");
            int open = descriptor.indexOf('(', arrow + 2);
            int close = descriptor.indexOf(')', open + 1);
            if (!descriptor.startsWith("L") || arrow <= 1 || !descriptor.substring(0, arrow).endsWith(";")
                    || open <= arrow + 2 || close < open + 1 || close >= descriptor.length() - 1) {
                throw new IllegalArgumentException("Malformed method descriptor: " + descriptor);
            }
            this.descriptor = descriptor;
            this.ownerClassName = descriptor.substring(1, arrow - 1).replace('/', '.');
            this.memberName = descriptor.substring(arrow + 2, open);
            this.paramDescriptors = parseParamList(descriptor.substring(open + 1, close));
            this.returnDescriptor = descriptor.substring(close + 1);
        }

        public String descriptor() { return descriptor; }
        public String ownerClassName() { return ownerClassName; }
        public String memberName() { return memberName; }

        public Executable resolve(ClassLoader loader) throws ReflectiveOperationException {
            Objects.requireNonNull(loader, "ClassLoader is required");
            Class<?> owner = Class.forName(ownerClassName, false, loader);
            Class<?>[] params = new Class<?>[paramDescriptors.size()];
            for (int i = 0; i < paramDescriptors.size(); i++) {
                params[i] = loadTypeDescriptor(paramDescriptors.get(i), loader);
            }
            if ("<init>".equals(memberName)) {
                if (!"V".equals(returnDescriptor)) {
                    throw new NoSuchMethodException("Constructor must return V: " + descriptor);
                }
                Executable ctor = owner.getDeclaredConstructor(params);
                ctor.setAccessible(true);
                return ctor;
            }
            Method method = owner.getDeclaredMethod(memberName, params);
            Class<?> expectedReturn = loadTypeDescriptor(returnDescriptor, loader);
            if (!method.getReturnType().equals(expectedReturn)) {
                throw new NoSuchMethodException("Return type mismatch for " + descriptor
                        + ": actual=" + method.getReturnType().getName());
            }
            method.setAccessible(true);
            return method;
        }

        private static List<String> parseParamList(String raw) {
            List<String> out = new ArrayList<>();
            int i = 0;
            while (i < raw.length()) {
                int start = i;
                while (i < raw.length() && raw.charAt(i) == '[') i++;
                if (i >= raw.length()) throw new IllegalArgumentException("Truncated array descriptor: " + raw);
                char c = raw.charAt(i);
                if (c == 'L') {
                    int semi = raw.indexOf(';', i);
                    if (semi < 0) throw new IllegalArgumentException("Unterminated class descriptor: " + raw);
                    i = semi + 1;
                } else {
                    i++;
                }
                out.add(raw.substring(start, i));
            }
            return out;
        }
    }

    public static final class FieldTarget {
        private final String ownerClassName;
        private final String fieldName;
        private final String fieldTypeName;
        private final boolean expectStatic;

        public FieldTarget(String ownerClassName, String fieldName, String fieldTypeName, boolean expectStatic) {
            this.ownerClassName = Objects.requireNonNull(ownerClassName, "ownerClassName");
            this.fieldName = Objects.requireNonNull(fieldName, "fieldName");
            this.fieldTypeName = Objects.requireNonNull(fieldTypeName, "fieldTypeName");
            this.expectStatic = expectStatic;
        }

        public String ownerClassName() { return ownerClassName; }
        public String fieldName() { return fieldName; }
        public String fieldTypeName() { return fieldTypeName; }
        public boolean isStatic() { return expectStatic; }

        public Field resolve(ClassLoader loader) throws ReflectiveOperationException {
            Objects.requireNonNull(loader, "ClassLoader is required");
            Class<?> owner = Class.forName(ownerClassName, false, loader);
            Field field = owner.getDeclaredField(fieldName);
            Class<?> expectedType = loadJavaTypeName(fieldTypeName, loader);
            if (!field.getType().equals(expectedType)) {
                throw new NoSuchFieldException("Field type mismatch on " + ownerClassName + "." + fieldName
                        + ": expected=" + expectedType.getName() + " actual=" + field.getType().getName());
            }
            if (Modifier.isStatic(field.getModifiers()) != expectStatic) {
                throw new NoSuchFieldException("Static modifier mismatch on " + ownerClassName + "." + fieldName);
            }
            field.setAccessible(true);
            return field;
        }
    }

    static Class<?> loadTypeDescriptor(String desc, ClassLoader loader) throws ClassNotFoundException {
        if (desc.startsWith("[")) {
            Class<?> component = loadTypeDescriptor(desc.substring(1), loader);
            return Array.newInstance(component, 0).getClass();
        }
        return switch (desc) {
            case "V" -> void.class;
            case "Z" -> boolean.class;
            case "B" -> byte.class;
            case "C" -> char.class;
            case "S" -> short.class;
            case "I" -> int.class;
            case "J" -> long.class;
            case "F" -> float.class;
            case "D" -> double.class;
            default -> {
                if (desc.startsWith("L") && desc.endsWith(";")) {
                    yield Class.forName(desc.substring(1, desc.length() - 1).replace('/', '.'), false, loader);
                }
                throw new ClassNotFoundException("Invalid descriptor: " + desc);
            }
        };
    }

    static Class<?> loadJavaTypeName(String name, ClassLoader loader) throws ClassNotFoundException {
        return switch (name) {
            case "boolean" -> boolean.class;
            case "byte" -> byte.class;
            case "char" -> char.class;
            case "short" -> short.class;
            case "int" -> int.class;
            case "long" -> long.class;
            case "float" -> float.class;
            case "double" -> double.class;
            default -> Class.forName(name, false, loader);
        };
    }
}
