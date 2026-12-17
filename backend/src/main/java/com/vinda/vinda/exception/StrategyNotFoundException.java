package com.vinda.vinda.exception;

/**
 * Exception thrown when a strategy is not found in a factory.
 * Replaces generic IllegalArgumentException for strategy lookup errors.
 */
public class StrategyNotFoundException extends InvalidEntityException {
    
    private final String strategyType;
    private final String requestedValue;

    public StrategyNotFoundException(String strategyType, String requestedValue) {
        super("Strategy", String.format("No %s strategy found for: %s", strategyType, requestedValue));
        this.strategyType = strategyType;
        this.requestedValue = requestedValue;
    }

    public String getStrategyType() {
        return strategyType;
    }

    public String getRequestedValue() {
        return requestedValue;
    }
}

