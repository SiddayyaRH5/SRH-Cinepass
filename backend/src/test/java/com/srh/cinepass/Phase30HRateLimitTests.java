package com.srh.cinepass;

import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit-level rate-limit behaviour (window recovery and identity isolation). */
class Phase30HRateLimitTests {

    @Test
    void loginLimitEnforcesRecoversAndKeepsIdentitiesIsolated() throws Exception {
        ActionRateLimiter limiter = new ActionRateLimiter(2, 2, 2, 1);

        limiter.checkLogin("alice@example.test|127.0.0.1");
        limiter.checkLogin("alice@example.test|127.0.0.1");
        assertThatThrownBy(() -> limiter.checkLogin("alice@example.test|127.0.0.1"))
                .isInstanceOf(RateLimitExceededException.class);

        // A different identity has its own allowance.
        limiter.checkLogin("bob@example.test|127.0.0.1");

        Thread.sleep(1200);
        limiter.checkLogin("alice@example.test|127.0.0.1");
    }

    @Test
    void cancellationLimitsArePerCustomer() {
        ActionRateLimiter limiter = new ActionRateLimiter(2, 2, 2, 60);

        limiter.checkCancellation(1L);
        limiter.checkCancellation(1L);
        assertThatThrownBy(() -> limiter.checkCancellation(1L))
                .isInstanceOf(RateLimitExceededException.class);

        limiter.checkCancellation(2L);
        assertThat(limiter).isNotNull();
    }
}
