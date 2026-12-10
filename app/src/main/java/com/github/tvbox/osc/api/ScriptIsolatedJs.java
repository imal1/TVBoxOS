package com.github.tvbox.osc.api;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import com.github.tvbox.osc.base.App;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Each rule invocation gets a new isolated UID and a short-lived network capability. */
public final class ScriptIsolatedJs {
    static final int RUN = IBinder.FIRST_CALL_TRANSACTION, GET = RUN + 1, RESULT = RUN + 2;
    static final int MAX_BYTES = 384 * 1024;
    private static final Semaphore SLOTS = new Semaphore(3, true);
    private static final Set<String> RULE_HEADERS = Set.of("user-agent", "accept", "accept-language", "referer", "origin",
            "deviceid", "sign", "t", "content-type");
    private ScriptIsolatedJs() {}

    public static String run(String ruleSource, String argsJson) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IOException("脚本需要后台线程");
        byte[] source = ruleSource.getBytes(StandardCharsets.UTF_8), args = argsJson.getBytes(StandardCharsets.UTF_8);
        if (source.length + args.length > MAX_BYTES) throw new IOException("脚本参数超限");
        if (!SLOTS.tryAcquire(10, TimeUnit.SECONDS)) throw new IOException("站点运行器繁忙");
        CompletableFuture<IBinder> ready = new CompletableFuture<>();
        CompletableFuture<String> result = new CompletableFuture<>();
        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) { ready.complete(service); }
            @Override public void onServiceDisconnected(ComponentName name) { disconnected(); }
            @Override public void onBindingDied(ComponentName name) { disconnected(); }
            @Override public void onNullBinding(ComponentName name) { disconnected(); }
            private void disconnected() {
                IOException e = new IOException("站点隔离进程已退出");
                ready.completeExceptionally(e);
                result.completeExceptionally(e);
            }
        };
        Context context = App.getInstance();
        boolean bound = false;
        try {
            bound = context.bindIsolatedService(new Intent(context, ScriptSandboxService.class), Context.BIND_AUTO_CREATE,
                    "script" + UUID.randomUUID().toString().replace("-", ""), context.getMainExecutor(), connection);
            if (!bound) throw new IOException("无法绑定站点隔离服务");
            IBinder service = ready.get(12, TimeUnit.SECONDS);
            Parcel data = Parcel.obtain();
            try {
                data.writeByteArray(source);
                data.writeByteArray(args);
                data.writeStrongBinder(new Callback(result));
                if (!service.transact(RUN, data, null, IBinder.FLAG_ONEWAY)) throw new IOException("无法启动站点脚本");
            } finally { data.recycle(); }
            return result.get(25, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause().getMessage(), e.getCause());
        } finally {
            result.cancel(false);
            try { if (bound) context.unbindService(connection); }
            finally { SLOTS.release(); }
        }
    }

    private static final class Callback extends Binder {
        private final CompletableFuture<String> result;
        private final AtomicInteger requests = new AtomicInteger();
        Callback(CompletableFuture<String> result) { this.result = result; }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (result.isDone() || data.dataSize() > MAX_BYTES + 32 || data.hasFileDescriptors()) return false;
            if (code == RESULT) {
                boolean success = data.readInt() == 1;
                String text = new String(data.createByteArray(), StandardCharsets.UTF_8);
                if (success) result.complete(text);
                else result.completeExceptionally(new IOException(text));
                return true;
            }
            if (code != GET || reply == null || data.dataSize() > 32 * 1024 || requests.incrementAndGet() > 12) return false;
            try {
                String url = data.readString();
                JSONObject input = new JSONObject(data.readString());
                HashMap<String, String> headers = new HashMap<>();
                for (Iterator<String> it = input.keys(); it.hasNext();) {
                    String key = it.next();
                    if (!RULE_HEADERS.contains(key.toLowerCase(Locale.ROOT))) throw new IOException("脚本请求头不受支持");
                    headers.put(key, input.getString(key));
                }
                byte[] bytes = ScriptHttp.get(url, headers);
                if (bytes.length > MAX_BYTES) throw new IOException("脚本 GET 响应超限");
                reply.writeInt(1);
                reply.writeByteArray(bytes);
            } catch (Exception e) {
                reply.writeInt(0);
                reply.writeString(e.getMessage());
            }
            return true;
        }
    }
}
