package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class JREUtils {
    public static String LD_LIBRARY_PATH;
    public static String jvmLibraryPath;

    private JREUtils() {}

    public static native int chdir(String path);
    public static native boolean dlopen(String libPath);
    public static native void setLdLibraryPath(String ldLibraryPath);
    public static native void setupBridgeWindow(Object surface);
    public static native void releaseBridgeWindow();
    public static native void initializeHooks();
    public static native void setupExitMethod(Context context);

    static {
        System.loadLibrary("exithook");
        System.loadLibrary("pojavexec");
        System.loadLibrary("pojavexec_awt");
    }

    private static File findLib(File dir, String name) {
        if (dir == null || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File file : files) {
            if (file.isDirectory()) {
                File found = findLib(file, name);
                if (found != null) return found;
            } else if (file.getName().equals(name)) {
                return file;
            }
        }
        return null;
    }

    private static void setenv(String key, String value) {
        try {
            Os.setenv(key, value, true);
        } catch (Throwable e) {
            Log.w("WaveJRE", "setenv " + key + " failed: " + e);
        }
    }

    private static void tryDlopen(String path) {
        if (path == null) return;
        File file = new File(path);
        if (!file.isFile()) return;
        if (!dlopen(file.getAbsolutePath())) {
            Log.w("WaveJRE", "dlopen failed: " + path);
        }
    }

    public static void prepare(Context context, String jreHome, String gameHome, String cacheDir,
                               int width, int height, String renderer) {
        String nativeDir = context.getApplicationInfo().nativeLibraryDir;
        File jreLibDir = findLib(new File(jreHome, "lib"), "libjava.so");
        if (jreLibDir == null) jreLibDir = new File(jreHome, "lib");
        File jli = findLib(new File(jreHome, "lib"), "libjli.so");
        File jvm = findLib(new File(jreHome, "lib"), "libjvm.so");
        String jliDir = jli != null ? jli.getParent() : jreLibDir.getAbsolutePath();

        LD_LIBRARY_PATH = jliDir + ":" + jreLibDir.getAbsolutePath() + ":" + nativeDir
                + ":/system/lib64:/vendor/lib64:/system/lib:/vendor/lib";
        setenv("JAVA_HOME", jreHome);
        setenv("HOME", gameHome);
        setenv("TMPDIR", cacheDir);
        setenv("PATH", jreHome + "/bin:/system/bin:/system/xbin:/vendor/bin");
        setenv("LD_LIBRARY_PATH", LD_LIBRARY_PATH);
        setenv("POJAV_NATIVEDIR", nativeDir);
        setenv("LIBGL_ES", "2");
        setenv("LIBGL_GL", "21");
        setenv("LIBGL_MIPMAP", "3");
        setenv("LIBGL_NOERROR", "1");
        setenv("LIBGL_NOINTOVLHACK", "1");
        setenv("LIBGL_NORMALIZE", "1");
        setenv("LIBGL_FASTMATH", "1");
        setenv("LIBGL_RELOC", "1");
        setenv("FORCE_VSYNC", "false");
        String mapped = "zink".equals(renderer) ? "zink" : "opengles2";
        setenv("POJAV_RENDERER", mapped);
        setenv("AWTSTUB_WIDTH", String.valueOf(width));
        setenv("AWTSTUB_HEIGHT", String.valueOf(height));

        setLdLibraryPath(LD_LIBRARY_PATH);
        jvmLibraryPath = jvm != null ? jvm.getParent() : jreLibDir.getAbsolutePath();
        tryDlopen(jli != null ? jli.getAbsolutePath() : null);
        tryDlopen(jvm != null ? jvm.getAbsolutePath() : null);
        for (String name : new String[]{"libverify.so", "libjava.so", "libnet.so", "libnio.so",
                "libawt.so", "libawt_headless.so", "libfreetype.so", "libfontmanager.so"}) {
            File lib = findLib(new File(jreHome, "lib"), name);
            tryDlopen(lib != null ? lib.getAbsolutePath() : null);
        }
        List<File> all = new ArrayList<>();
        collectLibs(new File(jreHome, "lib"), all);
        for (File lib : all) {
            if (lib.getName().endsWith(".so")) dlopen(lib.getAbsolutePath());
        }
        initializeHooks();
        try {
            setupExitMethod(context.getApplicationContext());
        } catch (Throwable e) {
            Log.w("WaveJRE", "setupExitMethod failed: " + e);
        }
        tryDlopen(nativeDir + "/libopenal.so");
        tryDlopen(nativeDir + "/libgl4es_114.so");
    }

    private static void collectLibs(File dir, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) collectLibs(file, out);
            else if (file.getName().endsWith(".so")) out.add(file);
        }
    }
}
