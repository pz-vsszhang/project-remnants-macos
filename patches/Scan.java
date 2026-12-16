import java.lang.classfile.*;
import java.lang.classfile.constantpool.*;
import java.lang.classfile.instruction.*;
import java.io.IOException;
import java.util.*;
import java.util.jar.*;
import java.util.regex.Pattern;
import java.lang.reflect.Modifier;

public class Scan {
    static JarFile game, mod;
    static final Map<String,ClassModel> cache = new HashMap<>();
    static final Set<String> errors = new TreeSet<>(), refs = new HashSet<>();
    static final Pattern type = Pattern.compile("L((?:zombie|se/krka/kahlua|fmod|org/joml)/[^;<>]+);");

    static ClassModel load(String name) throws IOException {
        if (cache.containsKey(name)) return cache.get(name);
        String path = name + ".class";
        JarFile jar = mod.getEntry(path) != null ? mod : game;
        var entry = jar.getEntry(path);
        try (var stream = entry == null ? ClassLoader.getPlatformClassLoader().getResourceAsStream(path) : jar.getInputStream(entry)) {
            var c = stream == null ? null : ClassFile.of().parse(stream.readAllBytes());
            cache.put(name,c);
            return c;
        }
    }
    static Integer resolve(String owner,String name,String desc,boolean field) throws IOException {
        var c = load(owner);
        if (c == null) return null;
        if (field) {
            for (var f:c.fields()) if (f.fieldName().equalsString(name) && f.fieldType().equalsString(desc)) return f.flags().flagsMask();
        } else {
            for (var m:c.methods()) if (m.methodName().equalsString(name) && m.methodType().equalsString(desc)) return m.flags().flagsMask();
        }
        if (name.equals("<init>")) return null;
        if (c.superclass().isPresent()) {
            var flags=resolve(c.superclass().get().asInternalName(),name,desc,field);
            if (flags!=null) return flags;
        }
        for (var i:c.interfaces()) {
            var flags=resolve(i.asInternalName(),name,desc,field);
            if (flags!=null) return flags;
        }
        return null;
    }
    static boolean gameType(String s) {
        return s.startsWith("zombie/") || s.startsWith("se/krka/kahlua/") || s.startsWith("fmod/") || s.startsWith("org/joml/");
    }
    static boolean subclass(String caller, String owner) throws IOException {
        for (var c=load(caller); c!=null && c.superclass().isPresent();) {
            String parent=c.superclass().get().asInternalName();
            if (parent.equals(owner)) return true;
            c=load(parent);
        }
        return false;
    }
    static void check(String caller,String owner,String name,String desc,boolean field,Boolean isStatic) throws IOException {
        if (!gameType(owner) && !owner.startsWith("npcfw/") && game.getEntry(owner+".class")==null) return;
        var key=owner+"."+name+desc;
        refs.add(key);
        Integer flags=resolve(owner,name,desc,field);
        if (flags==null) errors.add("missing "+key+" in "+caller);
        else if (isStatic!=null && Modifier.isStatic(flags)!=isStatic) errors.add("static mismatch "+key+" in "+caller);
        else if (gameType(owner) && !Modifier.isPublic(flags) && !(Modifier.isProtected(flags) && subclass(caller,owner)))
            errors.add("check access "+key+" in "+caller);
    }
    public static void main(String[] args) throws Exception {
        mod=new JarFile(args[0]);
        game=new JarFile(args[1]);
        int classes=0;
        for (var e:Collections.list(mod.entries())) {
            if (!e.getName().endsWith(".class")) continue;
            classes++;
            var caller=e.getName().replace(".class","");
            var c=load(caller);
            for (var cp:c.constantPool()) {
                if (cp instanceof MemberRefEntry r)
                    check(caller,r.owner().asInternalName(),r.name().stringValue(),r.type().stringValue(),r instanceof FieldRefEntry,null);
                if (cp instanceof ClassEntry t && gameType(t.asInternalName()) && load(t.asInternalName())==null)
                    errors.add("class "+t.asInternalName()+" in "+caller);
                if (cp instanceof Utf8Entry u) {
                    var match=type.matcher(u.stringValue());
                    while (match.find()) if (load(match.group(1))==null) errors.add("type "+match.group(1)+" in "+caller);
                }
            }
            for (var m:c.methods()) if (m.code().isPresent()) for (var x:m.code().get()) {
                if (x instanceof InvokeInstruction i)
                    check(caller,i.owner().asInternalName(),i.name().stringValue(),i.type().stringValue(),false,i.opcode()==Opcode.INVOKESTATIC);
                if (x instanceof FieldInstruction i)
                    check(caller,i.owner().asInternalName(),i.name().stringValue(),i.type().stringValue(),true,i.opcode()==Opcode.GETSTATIC || i.opcode()==Opcode.PUTSTATIC);
            }
        }
        System.out.println(classes+" classes, "+refs.size()+" unique member references, "+errors.size()+" findings");
        errors.forEach(System.out::println);
        if (!errors.isEmpty()) System.exit(1);
    }
}
