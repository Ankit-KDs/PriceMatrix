package com.pricematrix.repository;

import com.pricematrix.model.PricingRuleConfig;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PricingRuleRepository extends JpaRepository<PricingRuleConfig, Long> {

    List<PricingRuleConfig> findByActiveTrueOrderByPriorityOrderAsc();
}
