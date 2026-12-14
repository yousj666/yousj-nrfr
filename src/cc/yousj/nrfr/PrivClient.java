package cc.yousj.nrfr;

import android.app.IInstrumentationWatcher;
import android.app.IUiAutomationConnection;
import android.app.UiAutomationConnection;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.lsposed.hiddenapibypass.HiddenApiBypass;
import rikka.shizuku.ShizukuBinderWrapper;

/**
 * 经 Shizuku（Shell 身份）调用 IActivityManager.startInstrumentation，
 * 以 INSTR_FLAG_NO_RESTART 免重启在本进程内拉起 PrivInstrumentation 执行覆写。
 */
public final class PrivClient {
    private static final String INSTRUMENTATION = "cc.yousj.nrfr.PrivInstrumentation";
    private static final int INSTR_FLAG_NO_RESTART = 8; // ActivityManager.INSTR_FLAG_NO_RESTART
    private static final Object LOCK = new Object();
    private static boolean bypassDone = false;

    private PrivClient() {}

    public static synchronized void ensureHiddenApiBypass() {
        if (bypassDone) return;
        try {
            HiddenApiBypass.addHiddenApiExemptions("L", "I");
        } catch (Throwable ignored) {
        }
        bypassDone = true;
    }

    static Object activityManager() throws Exception {
        ensureHiddenApiBypass();
        IBinder raw = SimReader.systemServiceBinder("activity");
        if (raw == null) throw new IllegalStateException("系统 activity 服务不可用");
        Class<?> stub = Class.forName("android.app.IActivityManager$Stub");
        Object am = stub.getMethod("asInterface", IBinder.class)
                .invoke(null, new ShizukuBinderWrapper(raw));
        if (am == null) throw new IllegalStateException("无法获取 IActivityManager");
        return am;
    }

    /** 同步执行一次覆写/还原，返回 PrivRunner 的结果 Bundle（失败也返回带 msg 的 Bundle）。 */
    public static Bundle run(Context context, Bundle args) {
        synchronized (LOCK) {
            final CountDownLatch latch = new CountDownLatch(1);
            final Bundle[] holder = new Bundle[1];
            IInstrumentationWatcher watcher = new IInstrumentationWatcher.Stub() {
                @Override
                public void instrumentationStatus(ComponentName name, int code, Bundle results) {}

                @Override
                public void instrumentationFinished(ComponentName name, int code, Bundle results) {
                    holder[0] = results;
                    latch.countDown();
                }
            };
            try {
                Object am = activityManager();
                Method startInstr = am.getClass().getMethod("startInstrumentation",
                        ComponentName.class, String.class, int.class, Bundle.class,
                        IInstrumentationWatcher.class, IUiAutomationConnection.class,
                        int.class, String.class);
                ComponentName cn = new ComponentName(context.getPackageName(), INSTRUMENTATION);
                boolean started = Boolean.TRUE.equals(startInstr.invoke(
                        am, cn, null, INSTR_FLAG_NO_RESTART, args, watcher,
                        new UiAutomationConnection(), 0, null));
                if (!started) {
                    started = Boolean.TRUE.equals(startInstr.invoke(
                            am, cn, null, 0, args, watcher,
                            new UiAutomationConnection(), 0, null));
                }
                if (!started) {
                    return error("startInstrumentation 被系统拒绝，请确认 Shizuku 正常运行并已授权");
                }
                if (!latch.await(25, TimeUnit.SECONDS)) {
                    return error("执行超时（25 秒），请检查 Shizuku 状态");
                }
                try { Thread.sleep(120); } catch (InterruptedException ignored) {}
                return holder[0] != null ? holder[0] : error("执行未返回结果");
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                return error(cause.getClass().getSimpleName() + ": " + cause.getMessage());
            }
        }
    }

    private static Bundle error(String msg) {
        Bundle b = new Bundle();
        b.putBoolean("ok", false);
        b.putString("msg", msg);
        b.putString("detail", msg);
        return b;
    }
}
