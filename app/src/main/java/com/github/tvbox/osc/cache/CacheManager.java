package com.github.tvbox.osc.cache;

import com.github.tvbox.osc.data.AppDataManager;
import com.github.tvbox.osc.data.RoomAccess;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.function.Consumer;

/**
 * 类描述:
 *
 * @author pj567
 * @since 2020/5/15
 */
public class CacheManager {
    //反序列,把二进制数据转换成java object对象
    private static Object toObject(byte[] data) {
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(data))) {
            return input.readObject();
        } catch (java.io.IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Unreadable cache record", e);
        }
    }

    //序列化存储数据需要转换成二进制
    private static <T> byte[] toByteArray(T body) {
        ByteArrayOutputStream baos = null;
        ObjectOutputStream oos = null;
        try {
            baos = new ByteArrayOutputStream();
            oos = new ObjectOutputStream(baos);
            oos.writeObject(body);
            oos.flush();
            return baos.toByteArray();
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            try {
                if (baos != null) {
                    baos.close();
                }
                if (oos != null) {
                    oos.close();
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return new byte[0];
    }

    public static <T> void delete(String key, T body) {
        Cache cache = new Cache();
        cache.key = key;
        RoomAccess.writeProgress(() -> AppDataManager.get().getCacheDao().delete(cache));
    }

    public static <T> void save(String key, T body) {
        Cache cache = new Cache();
        cache.key = key;
        cache.data = toByteArray(body);
        RoomAccess.writeProgress(() -> AppDataManager.get().getCacheDao().save(cache));
    }

    static long position(Cache cache) {
        return (Long) toObject(cache.data);
    }

    public static void preloadEpisodeProgress(String key, String legacyKey, String urlKey, boolean replay,
                                              Consumer<Long> onResult, Consumer<RuntimeException> onFailure) {
        RoomAccess.readProgressAsync(() -> {
            RoomAccess.requireDatabaseAvailable();
            return replay ? 0L : AppDataManager.get().getCacheDao().resolveEpisodeProgress(key, legacyKey, urlKey);
        }, onResult, onFailure);
    }

    public static Object getCache(String key) {
        Cache cache = RoomAccess.readProgress(() -> AppDataManager.get().getCacheDao().getCache(key));
        if (cache != null) {
            return toObject(cache.data);
        }
        return null;
    }
}
