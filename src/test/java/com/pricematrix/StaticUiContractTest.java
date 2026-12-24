package com.pricematrix;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StaticUiContractTest {

    @Test
    void staticIndexPageMeetsRedesignedEnterpriseUiSecurityAndApiContract() throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("static/index.html")) {
            assertThat(is).as("static/index.html must exist").isNotNull();
            String html = new String(is.readAllBytes(), StandardCharsets.UTF_8);

            assertThat(html)
                    .contains("cdn.tailwindcss.com")
                    .contains("Inter")
                    .contains("JetBrains Mono")
                    .contains("lucide")
                    .contains("/actuator/health")
                    .contains("/swagger-ui.html")
                    .contains("/api/pricing/calculate")
                    .contains("/api/pricing/checkout")
                    .contains("/api/coupons")
                    .contains("Coupon Max Uses")
                    .contains("Concurrent Requests")
                    .contains("5 / 50")
                    .contains("15 / 50")
                    .contains("25 / 100")
                    .contains("Request Concurrency Blast")
                    .contains("Request Execution Matrix")
                    .contains("200 OK")
                    .contains("409 Locked")
                    .contains("Oversells")
                    .contains("Hide Blast Test Codes")
                    .contains("max-h-[360px]")
                    .contains("sticky top-0")
                    .contains("Scroll to view more")
                    .contains("New Promo")
                    .contains("Enterprise Bulk (120 units)")
                    .contains("VIP + Promo (250 units)")
                    .contains("BLAST-")
                    .contains("Promise.allSettled")
                    .contains("STANDARD")
                    .contains("VIP")
                    .contains("textContent")
                    .doesNotContain("innerHTML")
                    .doesNotContain("outerHTML")
                    .doesNotContain("document.write");
        }
    }
}
