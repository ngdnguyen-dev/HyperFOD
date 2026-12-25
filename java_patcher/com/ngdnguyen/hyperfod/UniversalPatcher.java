package com.ngdnguyen.hyperfod;

import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.builder.BuilderInstruction;
import org.jf.dexlib2.builder.Label;
import org.jf.dexlib2.builder.MutableMethodImplementation;
import org.jf.dexlib2.builder.instruction.BuilderInstruction10x;
import org.jf.dexlib2.builder.instruction.BuilderInstruction11x;
import org.jf.dexlib2.builder.instruction.BuilderInstruction21t;
import org.jf.dexlib2.builder.instruction.BuilderInstruction35c;
import org.jf.dexlib2.builder.instruction.BuilderInstruction3rc;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.DexFile;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.MethodImplementation;
import org.jf.dexlib2.iface.instruction.Instruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.formats.Instruction35c;
import org.jf.dexlib2.iface.reference.FieldReference;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.immutable.ImmutableMethod;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;
import org.jf.dexlib2.rewriter.DexRewriter;
import org.jf.dexlib2.rewriter.Rewriter;
import org.jf.dexlib2.rewriter.RewriterModule;
import org.jf.dexlib2.rewriter.Rewriters;
import org.jf.dexlib2.writer.io.MemoryDataStore;
import org.jf.dexlib2.writer.pool.DexPool;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * HyperFOD Universal On-Device APK Patcher (by ngdnguyen).
 * Dynamically scans classes*.dex in any HyperOS MiuiSystemUI.apk, applies
 * version-agnostic dexlib2 bytecode hooks, injects hyperfod_engine.dex,
 * and writes a 4-byte/4096-byte zipaligned APK in pure Java.
 */
public final class UniversalPatcher {
    private static final String MGR = "Lcom/ngdnguyen/hyperfod/HyperFodManager;";
    private static final String QOV = "Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;";
    private static final String FOD_PREFIX = "Lcom/miui/keyguard/biometrics/fod/";
    private static final String GXZW_MGR = "Lcom/miui/keyguard/biometrics/fod/MiuiGxzwManager;";
    private static final String ITEM_TYPE = "Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;";
    private static final String HAPTIC_IFACE = "Lcom/miui/interfaces/IHapticFeedBack;";

    private static final MethodReference REF_HANDLE_TOUCH = new ImmutableMethodReference(
            MGR, "handleTouchUp", Arrays.asList(QOV, ITEM_TYPE), "Z");
    private static final MethodReference REF_APPLY_METRICS = new ImmutableMethodReference(
            MGR, "applyMetrics", Collections.singletonList(QOV), "V");
    private static final MethodReference REF_BEGIN_ANIM = new ImmutableMethodReference(
            MGR, "beginAnimation", Collections.singletonList(QOV), "V");
    private static final MethodReference REF_BLUR_RATIO = new ImmutableMethodReference(
            MGR, "getBlurRatio", Collections.singletonList(QOV), "F");
    private static final MethodReference REF_ADD_ALL_INTERCEPT = new ImmutableMethodReference(
            MGR, "addAllIntercepted", Arrays.asList("Ljava/util/List;", "Ljava/util/Collection;"), "Z");
    private static final MethodReference REF_SET_EXPAND_DUR = new ImmutableMethodReference(
            MGR, "setExpandDurationHook", Arrays.asList("Landroid/animation/AnimatorSet;", "J"), "Landroid/animation/AnimatorSet;");
    private static final MethodReference REF_POST_DELAYED = new ImmutableMethodReference(
            MGR, "postDelayedHook", Arrays.asList("Landroid/os/Handler;", "Ljava/lang/Runnable;", "J"), "Z");
    private static final MethodReference REF_SET_LOAD_DUR = new ImmutableMethodReference(
            MGR, "setLoadingDurationHook", Arrays.asList("Landroid/animation/ObjectAnimator;", "J"), "Landroid/animation/ObjectAnimator;");
    private static final MethodReference REF_PROXY_HAPTIC = new ImmutableMethodReference(
            MGR, "proxyHaptic", Arrays.asList(HAPTIC_IFACE, "I", "Ljava/lang/String;", "I", "I"), "V");

    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: UniversalPatcher <stock_apk> <out_apk> <engine_dex>");
            System.exit(2);
        }
        try {
            patchApk(new File(args[0]), new File(args[1]), new File(args[2]));
            System.out.println("HYPERFOD_PATCH_OK");
        } catch (Throwable t) {
            System.err.println("HYPERFOD_PATCH_FAIL: " + t.getMessage());
            t.printStackTrace(System.err);
            System.exit(1);
        }
        System.exit(0);
    }

    public static void patchApk(File stockApk, File outApk, File engineDexFile) throws Exception {
        long t0 = System.currentTimeMillis();
        byte[] engineBytes = readAllBytes(engineDexFile);

        Map<String, byte[]> patchedDexMap = new HashMap<>();
        String existingEngineDexName = null;
        int maxDexIdx = 1;
        Pattern dexPat = Pattern.compile("^classes(\\d*)\\.dex$");

        AtomicInteger hooksTouch = new AtomicInteger();
        AtomicInteger hooksMetrics = new AtomicInteger();
        AtomicInteger hooksItems = new AtomicInteger();
        AtomicInteger hooksBlur = new AtomicInteger();
        AtomicInteger hooksExpand = new AtomicInteger();
        AtomicInteger hooksDelay = new AtomicInteger();
        AtomicInteger hooksLoad = new AtomicInteger();
        AtomicInteger hooksHaptic = new AtomicInteger();

        try (ZipFile zf = new ZipFile(stockApk)) {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry ze = entries.nextElement();
                String name = ze.getName();
                Matcher m = dexPat.matcher(name);
                if (!m.matches()) continue;
                int idx = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
                if (idx > maxDexIdx) maxDexIdx = idx;

                byte[] dexBytes = readStream(zf.getInputStream(ze));
                // Detect existing HyperFOD engine DEX for clean in-place upgrade
                if (containsAscii(dexBytes, "Lcom/ngdnguyen/hyperfod/HyperFodConfig;")) {
                    existingEngineDexName = name;
                    System.out.println("- Found existing engine DEX (" + name + "), will replace in-place.");
                    continue;
                }
                // Quick byte scan before full dexlib2 parse (saves RAM & time!)
                if (!containsAscii(dexBytes, "MiuiGxzwQuickOpenView")
                        && !containsAscii(dexBytes, "MiuiGxzwManager")
                        && !containsAscii(dexBytes, "mCurrentSelectItem")) {
                    continue;
                }

                System.out.println("- Inspecting " + name + " (" + (dexBytes.length / 1024) + " KB)...");
                Opcodes opcodes = Opcodes.forApi(35);
                DexBackedDexFile dexFile = DexBackedDexFile.fromInputStream(
                        opcodes, new BufferedInputStream(new ByteArrayInputStream(dexBytes)));

                int beforeTotal = hooksTouch.get() + hooksMetrics.get() + hooksItems.get()
                        + hooksBlur.get() + hooksExpand.get() + hooksDelay.get() + hooksLoad.get() + hooksHaptic.get();

                List<ClassDef> outClasses = new java.util.ArrayList<>();
                for (ClassDef cd : dexFile.getClasses()) {
                    if (!cd.getType().startsWith(FOD_PREFIX)) {
                        outClasses.add(cd);
                        continue;
                    }
                    List<Method> newMethods = new java.util.ArrayList<>();
                    boolean classChanged = false;
                    for (Method mth : cd.getMethods()) {
                        Method rm = rewriteMethod(
                                mth, hooksTouch, hooksMetrics, hooksItems,
                                hooksBlur, hooksExpand, hooksDelay, hooksLoad, hooksHaptic);
                        newMethods.add(rm);
                        if (rm != mth) classChanged = true;
                    }
                    if (classChanged) {
                        outClasses.add(new org.jf.dexlib2.immutable.ImmutableClassDef(
                                cd.getType(),
                                cd.getAccessFlags(),
                                cd.getSuperclass(),
                                cd.getInterfaces(),
                                cd.getSourceFile(),
                                cd.getAnnotations(),
                                cd.getFields(),
                                newMethods));
                    } else {
                        outClasses.add(cd);
                    }
                }

                int afterTotal = hooksTouch.get() + hooksMetrics.get() + hooksItems.get()
                        + hooksBlur.get() + hooksExpand.get() + hooksDelay.get() + hooksLoad.get() + hooksHaptic.get();

                if (afterTotal > beforeTotal) {
                    System.out.println("- Rebuilding " + name + " (" + (afterTotal - beforeTotal) + " hooks applied)...");
                    DexFile rewritten = new org.jf.dexlib2.immutable.ImmutableDexFile(opcodes, outClasses);
                    MemoryDataStore mds = new MemoryDataStore(dexBytes.length + 65536);
                    DexPool.writeTo(mds, rewritten);
                    patchedDexMap.put(name, Arrays.copyOf(mds.getData(), mds.getSize()));
                    mds.close();
                }
            }

            // Verify critical hooks succeeded!
            System.out.println("- Hooks summary: touch=" + hooksTouch.get()
                    + " metrics=" + hooksMetrics.get()
                    + " items=" + hooksItems.get()
                    + " blur=" + hooksBlur.get()
                    + " expand=" + hooksExpand.get()
                    + " delay=" + hooksDelay.get()
                    + " load=" + hooksLoad.get()
                    + " haptic=" + hooksHaptic.get());

            if (hooksTouch.get() == 0 && hooksItems.get() == 0 && existingEngineDexName == null) {
                throw new IllegalStateException("Required QuickOpen hooks not found in this MiuiSystemUI.apk!");
            }

            // Write aligned output APK
            File parent = outApk.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();

            String targetEngineName = (existingEngineDexName != null) ? existingEngineDexName : ("classes" + (maxDexIdx + 1) + ".dex");
            if (existingEngineDexName != null) {
                patchedDexMap.put(existingEngineDexName, engineBytes);
            }
            System.out.println("- Repacking & 4-byte aligning APK (engine=" + targetEngineName + ")...");

            CountingOutputStream cos = new CountingOutputStream(new FileOutputStream(outApk));
            try (ZipOutputStream zos = new ZipOutputStream(cos)) {
                Enumeration<? extends ZipEntry> all = zf.entries();
                while (all.hasMoreElements()) {
                    ZipEntry in = all.nextElement();
                    String name = in.getName();
                    byte[] data = patchedDexMap.containsKey(name)
                            ? patchedDexMap.get(name)
                            : readStream(zf.getInputStream(in));
                    boolean isStored = (in.getMethod() == ZipEntry.STORED) || patchedDexMap.containsKey(name);
                    int align = name.endsWith(".so") ? 4096 : 4;
                    writeAlignedEntry(zos, cos, name, data, isStored, align, in.getTime());
                }
                if (existingEngineDexName == null) {
                    writeAlignedEntry(zos, cos, targetEngineName, engineBytes, true, 4, 1230768000000L);
                }
            }
        }
        System.out.println("- Patched successfully in " + (System.currentTimeMillis() - t0) + " ms!");
    }

    private static Method rewriteMethod(
            Method method,
            AtomicInteger hooksTouch,
            AtomicInteger hooksMetrics,
            AtomicInteger hooksItems,
            AtomicInteger hooksBlur,
            AtomicInteger hooksExpand,
            AtomicInteger hooksDelay,
            AtomicInteger hooksLoad,
            AtomicInteger hooksHaptic) {
        MethodImplementation origImpl = method.getImplementation();
        if (origImpl == null) return method;

        String cls = method.getDefiningClass();
        String name = method.getName();
        if (!cls.startsWith(FOD_PREFIX)) return method;

        boolean modified = false;
        MutableMethodImplementation impl = null;

        // 1. handleQucikOpenItemTouchUp / handleQuickOpenItemTouchUp
        if (QOV.equals(cls) && ("handleQucikOpenItemTouchUp".equals(name) || "handleQuickOpenItemTouchUp".equals(name))
                && !callsMethod(origImpl, MGR, "handleTouchUp")) {
            impl = new MutableMethodImplementation(origImpl);
            int p0 = impl.getRegisterCount() - 2;
            if (p0 >= 1) {
                Label stockStart = impl.newLabelForIndex(0);
                impl.addInstruction(0, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, p0, 2, REF_HANDLE_TOUCH));
                impl.addInstruction(1, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
                impl.addInstruction(2, new BuilderInstruction21t(Opcode.IF_EQZ, 0, stockStart));
                impl.addInstruction(3, new BuilderInstruction10x(Opcode.RETURN_VOID));
                hooksTouch.incrementAndGet();
                modified = true;
            }
        }

        // 2. updatePixelSize
        if (QOV.equals(cls) && "updatePixelSize".equals(name) && !callsMethod(origImpl, MGR, "applyMetrics")) {
            impl = impl != null ? impl : new MutableMethodImplementation(origImpl);
            int p0 = impl.getRegisterCount() - 1;
            List<BuilderInstruction> insns = impl.getInstructions();
            for (int i = insns.size() - 1; i >= 0; i--) {
                if (insns.get(i).getOpcode() == Opcode.RETURN_VOID) {
                    impl.addInstruction(i, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, p0, 1, REF_APPLY_METRICS));
                    hooksMetrics.incrementAndGet();
                    modified = true;
                }
            }
        }

        // 3. startShowQuickOpenItemAnimation
        if (QOV.equals(cls) && "startShowQuickOpenItemAnimation".equals(name)) {
            boolean hasBlur = callsMethod(origImpl, MGR, "getBlurRatio");
            boolean hasItems = callsMethod(origImpl, MGR, "addAllIntercepted") || callsMethod(origImpl, MGR, "buildItems");
            boolean hasExpand = callsMethod(origImpl, MGR, "setExpandDurationHook") || callsMethod(origImpl, MGR, "applyExpandAnimator");
            boolean hasBegin = callsMethod(origImpl, MGR, "beginAnimation");
            impl = impl != null ? impl : new MutableMethodImplementation(origImpl);
            int p0 = impl.getRegisterCount() - 1;
            List<BuilderInstruction> insns = impl.getInstructions();
            for (int i = insns.size() - 1; i >= 0; i--) {
                BuilderInstruction bi = insns.get(i);
                if (!(bi instanceof ReferenceInstruction)) continue;
                Object ref = ((ReferenceInstruction) bi).getReference();
                if (!(ref instanceof MethodReference)) continue;
                MethodReference mr = (MethodReference) ref;

                // 3a. blurRadiusOfRatio(F)F
                if (!hasBlur && "blurRadiusOfRatio".equals(mr.getName()) && bi instanceof Instruction35c) {
                    int regF = ((Instruction35c) bi).getRegisterD();
                    impl.addInstruction(i, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, p0, 1, REF_BLUR_RATIO));
                    impl.addInstruction(i + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT, regF));
                    hooksBlur.incrementAndGet();
                    modified = true;
                }
                // 3b. 1-for-1 replace List.addAll(Collection)Z -> preserves :goto_1f3 label!
                else if (!hasItems && "Ljava/util/List;".equals(mr.getDefiningClass()) && "addAll".equals(mr.getName()) && bi instanceof Instruction35c) {
                    Instruction35c c = (Instruction35c) bi;
                    impl.replaceInstruction(i, new BuilderInstruction35c(
                            Opcode.INVOKE_STATIC, 2, c.getRegisterC(), c.getRegisterD(), 0, 0, 0, REF_ADD_ALL_INTERCEPT));
                    hooksItems.incrementAndGet();
                    modified = true;
                }
                // 3c. 1-for-1 replace AnimatorSet.setDuration(J) -> preserves any label!
                else if (!hasExpand && "Landroid/animation/AnimatorSet;".equals(mr.getDefiningClass()) && "setDuration".equals(mr.getName()) && bi instanceof Instruction35c) {
                    Instruction35c c = (Instruction35c) bi;
                    impl.replaceInstruction(i, new BuilderInstruction35c(
                            Opcode.INVOKE_STATIC, 3, c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), 0, 0, REF_SET_EXPAND_DUR));
                    hooksExpand.incrementAndGet();
                    modified = true;
                }
                // 3d. 1-for-1 replace IHapticFeedBack.extExtHapticFeedback
                else if (HAPTIC_IFACE.equals(mr.getDefiningClass()) && "extExtHapticFeedback".equals(mr.getName()) && bi instanceof Instruction35c) {
                    Instruction35c c = (Instruction35c) bi;
                    impl.replaceInstruction(i, new BuilderInstruction35c(
                            Opcode.INVOKE_STATIC, 5,
                            c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(), c.getRegisterG(),
                            REF_PROXY_HAPTIC));
                    hooksHaptic.incrementAndGet();
                    modified = true;
                }
            }
            if (modified && !hasBegin) {
                impl.addInstruction(0, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, p0, 1, REF_BEGIN_ANIM));
            }
        }

        // 4. MiuiGxzwManager: 1-for-1 replace Handler.postDelayed(Runnable, J)Z -> preserves :goto_ef label!
        if (GXZW_MGR.equals(cls) && accessesField(origImpl, QOV, "mShowRunnable")
                && !callsMethod(origImpl, MGR, "postDelayedHook")
                && !callsMethod(origImpl, MGR, "getTriggerDelayMs")) {
            impl = impl != null ? impl : new MutableMethodImplementation(origImpl);
            List<BuilderInstruction> insns = impl.getInstructions();
            for (int i = insns.size() - 1; i >= 0; i--) {
                BuilderInstruction bi = insns.get(i);
                if (bi instanceof Instruction35c && bi instanceof ReferenceInstruction) {
                    Object ref = ((ReferenceInstruction) bi).getReference();
                    if (ref instanceof MethodReference) {
                        MethodReference mr = (MethodReference) ref;
                        if ("Landroid/os/Handler;".equals(mr.getDefiningClass()) && "postDelayed".equals(mr.getName())) {
                            Instruction35c c = (Instruction35c) bi;
                            if (c.getRegisterCount() == 4) {
                                impl.replaceInstruction(i, new BuilderInstruction35c(
                                        Opcode.INVOKE_STATIC, 4,
                                        c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(), 0,
                                        REF_POST_DELAYED));
                                hooksDelay.incrementAndGet();
                                modified = true;
                            }
                        }
                    }
                }
            }
        }

        // 5. Loading circle duration: 1-for-1 replace ObjectAnimator.setDuration(J)
        if (accessesField(origImpl, QOV, "mLoadingAnimator")
                && !callsMethod(origImpl, MGR, "setLoadingDurationHook")
                && !callsMethod(origImpl, MGR, "getLoadingDurationMs")) {
            impl = impl != null ? impl : new MutableMethodImplementation(origImpl);
            List<BuilderInstruction> insns = impl.getInstructions();
            for (int i = insns.size() - 1; i >= 0; i--) {
                BuilderInstruction bi = insns.get(i);
                if (bi instanceof Instruction35c && bi instanceof ReferenceInstruction) {
                    Object ref = ((ReferenceInstruction) bi).getReference();
                    if (ref instanceof MethodReference) {
                        MethodReference mr = (MethodReference) ref;
                        if ("Landroid/animation/ObjectAnimator;".equals(mr.getDefiningClass()) && "setDuration".equals(mr.getName())) {
                            Instruction35c c = (Instruction35c) bi;
                            if (c.getRegisterCount() == 3) {
                                impl.replaceInstruction(i, new BuilderInstruction35c(
                                        Opcode.INVOKE_STATIC, 3,
                                        c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), 0, 0,
                                        REF_SET_LOAD_DUR));
                                hooksLoad.incrementAndGet();
                                modified = true;
                            }
                        }
                    }
                }
            }
        }

        // 6. Hover selection haptic (any class under fod/ referencing mCurrentSelectItem + IHapticFeedBack.extExtHapticFeedback)
        if (!QOV.equals(cls) && accessesField(origImpl, QOV, "mCurrentSelectItem")) {
            impl = impl != null ? impl : new MutableMethodImplementation(origImpl);
            List<BuilderInstruction> insns = impl.getInstructions();
            for (int i = insns.size() - 1; i >= 0; i--) {
                BuilderInstruction bi = insns.get(i);
                if (bi instanceof Instruction35c && bi instanceof ReferenceInstruction) {
                    Object ref = ((ReferenceInstruction) bi).getReference();
                    if (ref instanceof MethodReference) {
                        MethodReference mr = (MethodReference) ref;
                        if (HAPTIC_IFACE.equals(mr.getDefiningClass()) && "extExtHapticFeedback".equals(mr.getName())) {
                            Instruction35c c = (Instruction35c) bi;
                            impl.replaceInstruction(i, new BuilderInstruction35c(
                                    Opcode.INVOKE_STATIC, 5,
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(), c.getRegisterG(),
                                    REF_PROXY_HAPTIC));
                            hooksHaptic.incrementAndGet();
                            modified = true;
                        }
                    }
                }
            }
        }

        if (!modified) return method;
        return new ImmutableMethod(
                method.getDefiningClass(),
                method.getName(),
                method.getParameters(),
                method.getReturnType(),
                method.getAccessFlags(),
                method.getAnnotations(),
                method.getHiddenApiRestrictions(),
                impl);
    }

    private static boolean accessesField(MethodImplementation impl, String defClass, String fieldName) {
        for (Instruction ins : impl.getInstructions()) {
            if (ins instanceof ReferenceInstruction) {
                Object ref = ((ReferenceInstruction) ins).getReference();
                if (ref instanceof FieldReference) {
                    FieldReference fr = (FieldReference) ref;
                    if (defClass.equals(fr.getDefiningClass()) && fieldName.equals(fr.getName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean callsMethod(MethodImplementation impl, String defClass, String methodName) {
        for (Instruction ins : impl.getInstructions()) {
            if (ins instanceof ReferenceInstruction) {
                Object ref = ((ReferenceInstruction) ins).getReference();
                if (ref instanceof MethodReference) {
                    MethodReference mr = (MethodReference) ref;
                    if (defClass.equals(mr.getDefiningClass()) && methodName.equals(mr.getName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void writeAlignedEntry(
            ZipOutputStream zos, CountingOutputStream cos,
            String name, byte[] data, boolean stored, int align, long time) throws Exception {
        ZipEntry ze = new ZipEntry(name);
        ze.setTime(time);
        if (stored) {
            ze.setMethod(ZipEntry.STORED);
            ze.setSize(data.length);
            ze.setCompressedSize(data.length);
            CRC32 crc = new CRC32();
            crc.update(data);
            ze.setCrc(crc.getValue());

            // Local file header size = 30 + nameBytes.length + extraBytes.length
            int nameLen = name.getBytes(StandardCharsets.UTF_8).length;
            long headerEnd = cos.count + 30L + nameLen;
            int rem = (int) (headerEnd % align);
            if (rem != 0) {
                int pad = align - rem;
                ze.setExtra(new byte[pad]);
            }
        } else {
            ze.setMethod(ZipEntry.DEFLATED);
        }
        zos.putNextEntry(ze);
        zos.write(data);
        zos.closeEntry();
    }

    private static boolean containsAscii(byte[] haystack, String needle) {
        byte[] n = needle.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i <= haystack.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (haystack[i + j] != n[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    private static byte[] readAllBytes(File f) throws Exception {
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(f))) {
            return readStream(in);
        }
    }

    private static byte[] readStream(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private static final class CountingOutputStream extends OutputStream {
        private final OutputStream out;
        long count = 0L;

        CountingOutputStream(OutputStream out) {
            this.out = out;
        }

        @Override
        public void write(int b) throws java.io.IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws java.io.IOException {
            out.write(b, off, len);
            count += len;
        }

        @Override
        public void flush() throws java.io.IOException {
            out.flush();
        }

        @Override
        public void close() throws java.io.IOException {
            out.close();
        }
    }
}
