package ru.helpdesk.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Общая конфигурация приложения. */
@Configuration(proxyBeanMethods = false)
public class AppConfig {

    /**
     * Единственный источник времени в приложении. Все сервисы получают текущее время через {@link Clock},
     * поэтому в тестах время полностью управляемо (подменяется тестовым Clock).
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
