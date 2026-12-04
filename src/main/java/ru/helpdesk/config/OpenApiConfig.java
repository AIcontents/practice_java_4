package ru.helpdesk.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Описание API для Swagger UI (/swagger-ui.html) и OpenAPI-документа (/v3/api-docs). */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    public OpenAPI helpdeskOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Helpdesk Service API")
                .version("0.1.0")
                .description("Сервис обработки заявок технической поддержки: регистрация заявок, "
                        + "управление статусами с историей, поиск и статистика."));
    }
}
