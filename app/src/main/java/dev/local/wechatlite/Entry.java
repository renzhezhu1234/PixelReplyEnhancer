package dev.local.wechatlite;

import android.app.Application;
import android.content.Context;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Entry implements IXposedHookLoadPackage {
    private static final AtomicBoolean started = new AtomicBoolean();

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p) throws Throwable {
        if (!Target.PKG.equals(p.packageName) || !Target.PKG.equals(p.processName)) return;
        XposedBridge.hookMethod(Application.class.getDeclaredMethod("attach", Context.class),
                new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam call) {
                        if (call.hasThrowable() || !(call.thisObject instanceof Application)) return;
                        Application app = (Application) call.thisObject;
                        if (!Target.PKG.equals(app.getPackageName()) || !started.compareAndSet(false, true)) return;
                        new Thread(() -> configure(app), "PixelReply-verify").start();
                    }
                });
    }

    private static void configure(Application app) {
        try {
            if (!Target.OK.equals(Target.inspect(app))) {
                XposedBridge.log("PixelReply: target mismatch");
                return;
            }
        } catch (Exception | LinkageError e) {
            XposedBridge.log("PixelReply: target unavailable");
            return;
        }
        WatchDiag.start(XposedBridge::log);
        ClassLoader loader = app.getClassLoader();
        try {
            Recall.install(loader);
            XposedBridge.log("PixelReply: recall hook registered");
        } catch (Exception | LinkageError e) {
            XposedBridge.log("PixelReply: recall unavailable");
        }
        try {
            ManualReply.install(app, loader);
            XposedBridge.log("PixelReply: watch reply hooks registered");
        } catch (Exception | LinkageError e) {
            XposedBridge.log("PixelReply: reply unavailable");
        }
    }
}


