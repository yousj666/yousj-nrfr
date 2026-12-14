package cc.yousj.nrfr;

import android.app.Instrumentation;
import android.os.Bundle;

/** 免重启 Instrumentation 入口：工作线程执行 PrivRunner，避免阻塞主线程。 */
public class PrivInstrumentation extends Instrumentation {
    @Override
    public void onCreate(final Bundle arguments) {
        super.onCreate(arguments);
        final Bundle argsCopy = arguments != null ? new Bundle(arguments) : new Bundle();
        new Thread(() -> {
            Bundle result;
            try {
                result = PrivRunner.run(getContext(), argsCopy);
            } catch (Throwable t) {
                result = new Bundle();
                result.putBoolean("ok", false);
                result.putString("msg", String.valueOf(t));
                result.putString("detail", String.valueOf(t));
            }
            finish(-1, result);
        }, "YousjNrfr-PrivWorker").start();
    }
}
