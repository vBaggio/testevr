package com.vinib.orderclient.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class AppConfig {

    private final Properties properties = new Properties();

    public AppConfig() {
        try (InputStream input = getClass().getResourceAsStream("/application.properties")) {
            if (input == null) {
                throw new RuntimeException("application.properties não encontrado no classpath");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new RuntimeException("Falha ao carregar application.properties", e);
        }
    }

    public String getApiBaseUrl() {
        return properties.getProperty("api.base.url");
    }

    public int getPollingIntervalMs() {
        return Integer.parseInt(properties.getProperty("polling.interval.ms", "4000"));
    }
}
