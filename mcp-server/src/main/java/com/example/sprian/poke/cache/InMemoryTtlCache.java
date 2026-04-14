package com.example.sprian.poke.cache;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis 없이도 당장 쓸 수 있는 단순 TTL 캐시.
 * - 값은 만료 시간(expiresAtMs)과 함께 저장
 * - get 시 만료면 제거 후 miss 처리
 * - put 시 용량을 넘기면 만료된 엔트리부터 정리(간단한 best-effort)
 */
public class InMemoryTtlCache<K, V> {
    private final Map<K, Entry<V>> store = new ConcurrentHashMap<>();
    private final Clock clock;
    private final long ttlMs;
    private final int maxSize;

    public InMemoryTtlCache(Clock clock, long ttlMs, int maxSize) {
        this.clock = clock;
        this.ttlMs = ttlMs;
        this.maxSize = maxSize;
    }

    public Optional<V> get(K key) {
        Entry<V> entry = store.get(key);
        if (entry == null) return Optional.empty();
        if (isExpired(entry.expiresAtMs)) {
            store.remove(key);
            return Optional.empty();
        }
        return Optional.ofNullable(entry.value);
    }

    public void put(K key, V value) {
        cleanupIfNeeded();
        store.put(key, new Entry<>(value, nowMs() + ttlMs));
    }

    private void cleanupIfNeeded() {
        if (store.size() < maxSize) return;
        // best-effort: 만료된 것부터 제거
        for (Map.Entry<K, Entry<V>> e : store.entrySet()) {
            if (isExpired(e.getValue().expiresAtMs)) {
                store.remove(e.getKey());
            }
        }
        // 아직도 크면 더 이상 강하게 제거하지는 않음(단순 구현 유지)
    }

    private boolean isExpired(long expiresAtMs) {
        return nowMs() >= expiresAtMs;
    }

    private long nowMs() {
        return clock.millis();
    }

    private record Entry<V>(V value, long expiresAtMs) {}
}

