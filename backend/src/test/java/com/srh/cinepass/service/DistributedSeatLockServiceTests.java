package com.srh.cinepass.service;

import com.srh.cinepass.service.DistributedSeatLockService.Mode;
import com.srh.cinepass.service.DistributedSeatLockService.SeatLockHandle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DistributedSeatLockServiceTests {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Test
    @SuppressWarnings("unchecked")
    void acquiresAllSeatsAtomicallyInSortedDeduplicatedOrderAndReleasesWithSameToken() {
        DistributedSeatLockService service = new DistributedSeatLockService(15, 100, 10);
        service.setRedisTemplate(redisTemplate);

        when(redisTemplate.execute(eq(DistributedSeatLockService.ACQUIRE_ALL_SCRIPT), anyList(), any(), any()))
                .thenReturn(1L);
        when(redisTemplate.execute(eq(DistributedSeatLockService.RELEASE_IF_OWNER_SCRIPT), anyList(), any()))
                .thenReturn(2L);

        SeatLockHandle handle = service.tryAcquire(42L, List.of(9L, 3L, 9L));

        assertThat(handle.isAcquired()).isTrue();
        assertThat(handle.mode()).isEqualTo(Mode.REDIS);

        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Object> tokenCaptor = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<Object> ttlCaptor = ArgumentCaptor.forClass(Object.class);
        verify(redisTemplate).execute(
                eq(DistributedSeatLockService.ACQUIRE_ALL_SCRIPT),
                keysCaptor.capture(),
                tokenCaptor.capture(),
                ttlCaptor.capture());

        assertThat(keysCaptor.getValue()).containsExactly(
                "cinepass:seat-lock:show:42:seat:3",
                "cinepass:seat-lock:show:42:seat:9");
        assertThat(ttlCaptor.getValue()).isEqualTo("15000");

        handle.close();
        // Second close must be a no-op.
        handle.close();

        verify(redisTemplate).execute(
                eq(DistributedSeatLockService.RELEASE_IF_OWNER_SCRIPT),
                eq(List.of(
                        "cinepass:seat-lock:show:42:seat:3",
                        "cinepass:seat-lock:show:42:seat:9")),
                eq(tokenCaptor.getValue()));
    }

    @Test
    void returnsContendedWhenRedisReportsLockAlreadyHeldThroughRetryBudget() {
        DistributedSeatLockService service = new DistributedSeatLockService(15, 30, 10);
        service.setRedisTemplate(redisTemplate);

        when(redisTemplate.execute(eq(DistributedSeatLockService.ACQUIRE_ALL_SCRIPT), anyList(), any(), any()))
                .thenReturn(0L);

        SeatLockHandle handle = service.tryAcquire(10L, List.of(5L));

        assertThat(handle.isAcquired()).isFalse();
        assertThat(handle.mode()).isEqualTo(Mode.CONTENDED);
    }

    @Test
    void degradesGracefullyToDbOnlyWhenRedisIsDisabledOrUnavailable() {
        DistributedSeatLockService disabled = new DistributedSeatLockService(15, 100, 10);
        SeatLockHandle disabledHandle = disabled.tryAcquire(10L, List.of(1L, 2L));
        assertThat(disabledHandle.isAcquired()).isTrue();
        assertThat(disabledHandle.mode()).isEqualTo(Mode.DB_ONLY);

        DistributedSeatLockService failing = new DistributedSeatLockService(15, 100, 10);
        failing.setRedisTemplate(redisTemplate);
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(), any()))
                .thenThrow(new RuntimeException("Redis connection refused"));

        SeatLockHandle fallbackHandle = failing.tryAcquire(10L, List.of(1L, 2L));
        assertThat(fallbackHandle.isAcquired()).isTrue();
        assertThat(fallbackHandle.mode()).isEqualTo(Mode.DB_ONLY);
    }

    @Test
    void tryAcquireOnceDoesNotRetryOnContention() {
        DistributedSeatLockService service = new DistributedSeatLockService(15, 500, 20);
        service.setRedisTemplate(redisTemplate);

        when(redisTemplate.execute(eq(DistributedSeatLockService.ACQUIRE_ALL_SCRIPT), anyList(), any(), any()))
                .thenReturn(0L);

        SeatLockHandle handle = service.tryAcquireOnce(7L, List.of(11L));

        assertThat(handle.isAcquired()).isFalse();
        assertThat(handle.mode()).isEqualTo(Mode.CONTENDED);
        verify(redisTemplate).execute(eq(DistributedSeatLockService.ACQUIRE_ALL_SCRIPT), anyList(), any(), any());
    }
}
