package compatcheck;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Runs before the game starts, writes a list of problems and ends the process. An empty list means that all mixins
 * apply and that everything the mod uses exists.
 */
public final class CompatCheck implements PreLaunchEntrypoint {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private final Set<String> problems = new TreeSet<>();
    private int applied;
    private int references;

    @Override
    public void onPreLaunch() {
        String mod = System.getProperty("compat.mod");
        try {
            List<ClassNode> classes = new ArrayList<>();
            for (Path root : FabricLoader.getInstance().getModContainer(mod).orElseThrow().getRootPaths()) {
                try (Stream<Path> files = Files.walk(root)) {
                    for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                        ClassNode node = new ClassNode();
                        new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_DEBUG);
                        classes.add(node);
                    }
                }
            }
            Set<String> mixins = new HashSet<>();
            for (ClassNode node : classes) {
                applyMixin(node, mixins);
            }
            for (ClassNode node : classes) {
                checkReferences(node, mixins);
            }
            if (applied == 0 || references == 0) {
                problems.add("The check found no mixins or no references, so it did not test anything");
            }
        } catch (Throwable error) {
            problems.add(describe(error));
        }
        int code = 0;
        try {
            Files.writeString(Path.of(System.getProperty("compat.report")), toJson());
        } catch (IOException error) {
            error.printStackTrace();
            code = 1;
        }
        System.out.println("Loaded " + applied + " mixin targets and looked up " + references + " references");
        System.out.flush();
        Runtime.getRuntime().halt(code);
    }

    /** Loading a class makes Mixin change it. A mixin that does not fit throws an error. */
    private void applyMixin(ClassNode node, Set<String> mixins) {
        List<AnnotationNode> annotations = new ArrayList<>();
        if (node.invisibleAnnotations != null) {
            annotations.addAll(node.invisibleAnnotations);
        }
        if (node.visibleAnnotations != null) {
            annotations.addAll(node.visibleAnnotations);
        }
        for (AnnotationNode annotation : annotations) {
            if (!annotation.desc.equals(MIXIN)) {
                continue;
            }
            mixins.add(node.name);
            for (int i = 0; i < annotation.values.size(); i += 2) {
                if (annotation.values.get(i).equals("value") || annotation.values.get(i).equals("targets")) {
                    for (Object target : (List<?>) annotation.values.get(i + 1)) {
                        String name = target instanceof Type type ? type.getClassName() : target.toString().replace('/', '.');
                        try {
                            load(name);
                            applied++;
                        } catch (Throwable error) {
                            problems.add(node.name + " does not apply to " + name + "\n" + describe(error));
                        }
                    }
                }
            }
        }
    }

    private void checkReferences(ClassNode node, Set<String> mixins) {
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                String owner;
                String member = null;
                String descriptor = null;
                if (instruction instanceof MethodInsnNode call) {
                    owner = call.owner;
                    member = call.name;
                    descriptor = call.desc;
                } else if (instruction instanceof FieldInsnNode access) {
                    owner = access.owner;
                    member = access.name;
                    descriptor = access.desc;
                } else if (instruction instanceof TypeInsnNode type) {
                    owner = type.desc;
                } else {
                    continue;
                }
                // Mixin itself checks what a mixin class says about its target.
                if (owner.startsWith("[") || owner.startsWith("java/") || mixins.contains(owner)) {
                    continue;
                }
                references++;
                String place = node.name + "." + method.name + " uses " + owner
                    + (member == null ? "" : "." + member + " " + descriptor);
                try {
                    Class<?> type = load(owner.replace('/', '.'));
                    boolean isField = instruction instanceof FieldInsnNode;
                    if (member != null && !has(type, member, descriptor, isField)) {
                        problems.add(place + ", which does not exist");
                    } else if (instruction.getOpcode() == Opcodes.INVOKEINTERFACE && !type.isInterface()) {
                        problems.add(place + ", which is no longer an interface");
                    } else if (instruction.getOpcode() == Opcodes.INVOKEVIRTUAL && type.isInterface()) {
                        problems.add(place + ", which is an interface now");
                    }
                } catch (Throwable error) {
                    problems.add(place + ": " + error);
                }
            }
        }
    }

    private static Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name, false, CompatCheck.class.getClassLoader());
    }

    private static boolean has(Class<?> type, String name, String descriptor, boolean isField) {
        if (isField) {
            for (var field : type.getDeclaredFields()) {
                if (field.getName().equals(name) && Type.getDescriptor(field.getType()).equals(descriptor)) {
                    return true;
                }
            }
        } else if (name.equals("<init>")) {
            for (var constructor : type.getDeclaredConstructors()) {
                if (Type.getConstructorDescriptor(constructor).equals(descriptor)) {
                    return true;
                }
            }
            return false;
        } else {
            for (var method : type.getDeclaredMethods()) {
                if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(descriptor)) {
                    return true;
                }
            }
        }
        for (Class<?> parent : type.getInterfaces()) {
            if (has(parent, name, descriptor, isField)) {
                return true;
            }
        }
        Class<?> parent = type.isInterface() ? Object.class : type.getSuperclass();
        return parent != null && has(parent, name, descriptor, isField);
    }

    private static String describe(Throwable error) {
        StringWriter text = new StringWriter();
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            new PrintWriter(text, true).println(cause);
        }
        return text.toString();
    }

    private String toJson() {
        StringBuilder text = new StringBuilder("[");
        for (String problem : problems) {
            text.append(text.length() > 1 ? "," : "").append('"');
            for (char c : problem.toCharArray()) {
                if (c == '"' || c == '\\' || c < ' ') {
                    text.append(String.format("\\u%04x", (int) c));
                } else {
                    text.append(c);
                }
            }
            text.append('"');
        }
        return text.append(']').toString();
    }
}
