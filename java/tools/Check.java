import java.lang.classfile.*;
import java.util.*;
import java.util.jar.*;
import java.lang.reflect.Modifier;
import java.io.*;

public class Check {
    static ClassModel model(JarFile jar, String name) throws IOException {
        try (var input = jar.getInputStream(jar.getJarEntry(name))) {
            return ClassFile.of().parse(input.readAllBytes());
        }
    }
    // Anonymous visitor numbering and constructor captures depend on the compiler.
    // Compare their non-constructor surfaces as a multiset per enclosing class.
    static boolean anonymous(String name) {
        return name.matches(".*[$][0-9]+[.]class");
    }
    static Set<String> api(ClassModel c) {
        var result = new TreeSet<String>();
        for (var m : c.methods()) {
            if (m.methodName().equalsString("<init>") && anonymous(c.thisClass().asInternalName()+".class")) continue;
            int flags = m.flags().flagsMask();
            if (!Modifier.isPrivate(flags) && (flags & 4096)==0 && !m.methodName().equalsString("<clinit>"))
                result.add((Modifier.isStatic(flags)?"static ":"") + m.methodName().stringValue()+m.methodType().stringValue());
        }
        for (var f : c.fields()) {
            int flags = f.flags().flagsMask();
            if (!Modifier.isPrivate(flags) && (flags & 4096)==0)
                result.add((Modifier.isStatic(flags)?"static ":"") + f.fieldName().stringValue()+":"+f.fieldType().stringValue());
        }
        return result;
    }
    static Map<String,Integer> visitors(JarFile jar) throws IOException {
        var result = new TreeMap<String,Integer>();
        for (var e:Collections.list(jar.entries())) {
            String n=e.getName();
            if (!anonymous(n)) continue;
            var c=model(jar,n);
            if ((c.flags().flagsMask() & 4096)!=0) continue;
            String group=n.replaceAll("[$][0-9]+", "") + c.superclass().get().asInternalName() + api(c);
            result.merge(group,1,Integer::sum);
        }
        return result;
    }
    public static void main(String[] args) throws Exception {
        int checked=0, skipped=0, failures=0;
        try (var base=new JarFile(args[0]); var built=new JarFile(args[1])) {
            if (!visitors(base).equals(visitors(built)))
                throw new AssertionError("Anonymous class APIs changed");
            for (var e : Collections.list(base.entries())) {
                String n=e.getName();
                if (!n.endsWith(".class")) continue;
                var c=model(base,n);
                if (built.getEntry(n)==null) {
                    if ((c.flags().flagsMask() & 4096)!=0 && !c.fields().isEmpty() &&
                        c.fields().stream().allMatch(f->f.fieldName().stringValue().startsWith("$SwitchMap$"))) {
                        skipped++;
                        continue;
                    }
                    System.err.println("Missing class "+n);
                    failures++;
                    continue;
                }
                if (anonymous(n)) continue;
                var missing=api(c);
                missing.removeAll(api(model(built,n)));
                if (!missing.isEmpty()) {
                    System.err.println(n+" missing "+missing);
                    failures++;
                }
            }
            for (var e : Collections.list(built.entries())) {
                String n=e.getName();
                if (!n.endsWith(".class")) continue;
                var cls=Class.forName(n.substring(0,n.length()-6).replace('/','.'),false,Check.class.getClassLoader());
                cls.getDeclaredMethods();
                cls.getDeclaredConstructors();
                cls.getDeclaredFields();
                checked++;
            }
        }
        System.out.printf("Loaded %d classes, %d compiler switch helpers omitted, %d differences%n",checked,skipped,failures);
        if (failures!=0) System.exit(1);
    }
}
