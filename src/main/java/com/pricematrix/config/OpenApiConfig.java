package com.pricematrix.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI priceMatrixOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("PriceMatrix API")
                        .version("0.1.0")
                        .description("B2B Commercial Pricing & Quotation Engine"));
    }
}
