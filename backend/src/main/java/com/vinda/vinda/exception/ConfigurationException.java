package com.vinda.vinda.exception;

/**
 * Exception thrown when application configuration is invalid or missing.
 * Replaces generic IllegalStateException for configuration errors.
 */
public class ConfigurationException extends RuntimeException {
    
    private final String configurationKey;
    private final String component;

    public ConfigurationException(String component, String configurationKey, String message) {
        super(message);
        this.component = component;
        this.configurationKey = configurationKey;
    }

    public ConfigurationException(String component, String configurationKey, String message, Throwable cause) {
        super(message, cause);
        this.component = component;
        this.configurationKey = configurationKey;
    }

    public String getConfigurationKey() {
        return configurationKey;
    }

    public String getComponent() {
        return component;
    }
}

