import java.nio.file.*;
import org.objectweb.asm.*;

/** Patch.java utils|thread|notify <scheduler package> <class file>: see build.py. */
public class Patch {
    static String P;
    static int hits;

    public static void main(String[] a) throws Exception {
        P = a[1];
        Path f = Path.of(a[2]);
        ClassReader r = new ClassReader(Files.readAllBytes(f));
        ClassWriter w = new ClassWriter(0);
        boolean utils = a[0].equals("utils"), notify = a[0].equals("notify");
        r.accept(new ClassVisitor(Opcodes.ASM9, w) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                if (!utils && !notify && name.equals("<init>")) { hits++; return super.visitMethod(access & ~Opcodes.ACC_PRIVATE, name, desc, sig, ex); }
                MethodVisitor m = super.visitMethod(access, name, desc, sig, ex);
                if (notify) return new MethodVisitor(Opcodes.ASM9, m) {
                    @Override public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                        if (owner.equals(P + "SchedulerThread") && n.equals("notifyPriorityChange")) {
                            hits++;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, P + "Schedulers", "notifyPriorityChange", "(L" + P + "SchedulerThread;)V", false);
                        } else super.visitMethodInsn(op, owner, n, d, itf);
                    }
                };
                if (!utils || !name.equals("runChunkGenWithLock")) return m;
                int slot = 0, at = -1; // where the dimension's chunk lock is among the parameters
                for (Type t : Type.getArgumentTypes(desc)) { if (t.getClassName().endsWith(".AsyncNamedLock")) at = slot; slot += t.getSize(); }
                if (at < 0) throw new IllegalStateException("no chunk lock in " + desc);
                int lock = at;
                return new MethodVisitor(Opcodes.ASM9, m) {
                    @Override public void visitFieldInsn(int op, String owner, String n, String d) {
                        if (op == Opcodes.GETSTATIC && owner.equals(P + "SchedulerThread") && n.equals("INSTANCE")) {
                            hits++;
                            super.visitVarInsn(Opcodes.ALOAD, lock);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, P + "Schedulers", "of", "(Ljava/lang/Object;)L" + P + "SchedulerThread;", false);
                        } else super.visitFieldInsn(op, owner, n, d);
                    }
                };
            }
        }, 0);
        if (hits != (utils ? 2 : 1)) throw new IllegalStateException(a[2] + ": found " + hits + " places");
        Files.write(f, w.toByteArray());
    }
}
