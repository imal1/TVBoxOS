package com.github.tvbox.osc.api;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.SystemClock;

import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/** No app UID, app data or network permission. One invocation per bindIsolatedService instance. */
public final class ScriptSandboxService extends Service {
    private final AtomicBoolean started = new AtomicBoolean();

    @Override public IBinder onBind(Intent intent) {
        if (!Process.isIsolated()) throw new SecurityException("脚本服务需要隔离 UID");
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                if (code != ScriptIsolatedJs.RUN || data.dataSize() > ScriptIsolatedJs.MAX_BYTES + 128
                        || !started.compareAndSet(false, true)) return false;
                String source = new String(data.createByteArray(), StandardCharsets.UTF_8);
                String args = new String(data.createByteArray(), StandardCharsets.UTF_8);
                IBinder callback = data.readStrongBinder();
                new Thread(() -> execute(source, args, callback), "site-rule").start();
                return true;
            }
        };
    }

    private void execute(String source, String args, IBinder callback) {
        // Also bounds time spent in a blocking HTTP transaction, native regexp, or parser.
        Thread watchdog = new Thread(() -> {
            SystemClock.sleep(24000);
            Process.killProcess(Process.myPid());
        }, "site-deadline");
        watchdog.start();
        long deadline = SystemClock.elapsedRealtime() + 22000;
        ContextFactory factory = new ContextFactory() {
            @Override protected void observeInstructionCount(Context cx, int count) {
                if (SystemClock.elapsedRealtime() >= deadline) throw new IllegalStateException("站点脚本超时");
            }
        };
        Parcel result = Parcel.obtain();
        try {
            try {
                String output = factory.call(cx -> evaluate(cx, source, args, callback));
                byte[] bytes = output.getBytes(StandardCharsets.UTF_8);
                if (bytes.length > ScriptIsolatedJs.MAX_BYTES) throw new IOException("站点脚本结果超限");
                result.writeInt(1);
                result.writeByteArray(bytes);
            } catch (Throwable error) {
                String message = String.valueOf(error.getMessage());
                result.writeInt(0);
                result.writeByteArray(message.substring(0, Math.min(512, message.length())).getBytes(StandardCharsets.UTF_8));
            }
            Parcel ack = Parcel.obtain();
            try { callback.transact(ScriptIsolatedJs.RESULT, result, ack, 0); }
            finally { ack.recycle(); }
        } catch (android.os.RemoteException ignored) {
            // The caller released its binding.
        } finally {
            result.recycle();
            Process.killProcess(Process.myPid());
        }
    }

    private String evaluate(Context cx, String source, String args, IBinder callback) {
        cx.setOptimizationLevel(-1);
        cx.setLanguageVersion(Context.VERSION_ES6);
        cx.setMaximumInterpreterStackDepth(256);
        cx.setInstructionObserverThreshold(10000);
        cx.setClassShutter(name -> false);
        ScriptableObject scope = cx.initSafeStandardObjects();
        BaseFunction get = new BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
            @Override public Object call(Context context, Scriptable scope, Scriptable self, Object[] values) {
                if (values.length != 2) throw Context.reportRuntimeError("无效 GET 参数");
                String url = Context.toString(values[0]), headers = Context.toString(values[1]);
                if (url.length() + headers.length() > 15000) throw Context.reportRuntimeError("脚本 GET 参数超限");
                Parcel request = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    request.writeString(url);
                    request.writeString(headers);
                    if (!callback.transact(ScriptIsolatedJs.GET, request, reply, 0)) throw Context.reportRuntimeError("脚本 GET 已关闭");
                    if (reply.readInt() != 1) throw Context.reportRuntimeError("脚本 GET 失败 " + reply.readString());
                    return new String(reply.createByteArray(), StandardCharsets.UTF_8);
                } catch (android.os.RemoteException error) {
                    throw Context.reportRuntimeError("脚本 GET 通道断开");
                } finally {
                    request.recycle();
                    reply.recycle();
                }
            }
        };
        scope.defineProperty("drpyGet", get, ScriptableObject.READONLY | ScriptableObject.PERMANENT);
        scope.defineProperty("siteArgs", args, ScriptableObject.READONLY | ScriptableObject.PERMANENT);
        loadAsset(cx, scope, "js/lib/crypto-js.js");
        loadAsset(cx, scope, "js/drpy2.js");
        // Keep lexical declarations (including const rule) in the same script as the call.
        return Context.toString(cx.evaluateString(scope, source + "\n;drpyCall(rule, JSON.parse(siteArgs))", "site-rule", 1, null));
    }

    private void loadAsset(Context cx, Scriptable scope, String path) {
        try (InputStream stream = getAssets().open(path);
             InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            cx.evaluateReader(scope, reader, path, 1, null);
        } catch (IOException e) { throw new IllegalStateException("无法加载内置 drpy2 资源", e); }
    }
}
