package ru.helpdesk.support;

import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Подменяет системные часы приложения управляемыми (интеграционные и сквозные тесты). */
@TestConfiguration(proxyBeanMethods = false)
public class TestClockConfig {

    /** Начальный момент времени каждого теста. */
    public static final Instant START = Instant.parse("2026-03-10T10:00:00Z");

    @Bean
    @Primary
    public MutableClock testClock() {
        return new MutableClock(START);
    }
}
