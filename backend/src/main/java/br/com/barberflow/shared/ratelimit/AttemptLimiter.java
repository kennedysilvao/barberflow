package br.com.barberflow.shared.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limitador de tentativas em memória (token bucket). Protege login, recuperação de
 * senha e rotas públicas contra força bruta e abuso. Chaves são prefixadas por finalidade.
 *
 * <p>Limitação: o estado é por instância. Com várias instâncias do backend, migrar
 * para um backend distribuído do Bucket4j (Redis/Postgres). Ver docs/security.md.
 */
@Component
public class AttemptLimiter {

    private record Entry(Bucket bucket, long capacity) {}

    private final Map<String, Entry> buckets = new ConcurrentHashMap<>();

    /** @return true se ainda há tentativas disponíveis para a chave. */
    public boolean hasCapacity(String key, int capacity, Duration window) {
        return entry(key, capacity, window).bucket().getAvailableTokens() > 0;
    }

    /** Consome uma tentativa; retorna false se já estava esgotado. */
    public boolean tryConsume(String key, int capacity, Duration window) {
        return entry(key, capacity, window).bucket().tryConsume(1);
    }

    public void reset(String key) {
        buckets.remove(key);
    }

    private Entry entry(String key, int capacity, Duration window) {
        return buckets.computeIfAbsent(key, k -> new Entry(Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, window).build())
                .build(), capacity));
    }

    /** Descarta buckets totalmente recarregados (equivalentes a "sem histórico"). */
    @Scheduled(fixedDelay = 10 * 60 * 1000)
    void evictIdle() {
        buckets.values().removeIf(e -> e.bucket().getAvailableTokens() >= e.capacity());
    }
}
