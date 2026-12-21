package com.amosquety.javacodecommenter.config;

/**
 * Raised when a {@code .javacodecommenter.yaml} file exists but cannot be read.
 */
public class ConfigException extends Exception {

    /**
     * Creates the exception.
     *
     * @param message what went wrong, including the file path and line
     */
    public ConfigException(String message) {
        super(message);
    }
}
