package com.vinda.vinda.service.exception.strategy;

import com.vinda.vinda.model.enums.ScheduleExceptionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Factory for creating validation strategies based on schedule exception type.
 * Implements Factory Pattern to provide the appropriate strategy.
 */
@Component
@RequiredArgsConstructor
public class ScheduleExceptionValidationStrategyFactory {

    private final Map<ScheduleExceptionType, ScheduleExceptionValidationStrategy> strategies;

    /**
     * Gets the appropriate validation strategy for the given exception type.
     * 
     * @param type The schedule exception type
     * @return The validation strategy
     * @throws IllegalArgumentException if no strategy is found for the type
     */
    public ScheduleExceptionValidationStrategy getStrategy(ScheduleExceptionType type) {
        ScheduleExceptionValidationStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new com.vinda.vinda.exception.StrategyNotFoundException("ScheduleExceptionValidation", type.name());
        }
        return strategy;
    }
}











