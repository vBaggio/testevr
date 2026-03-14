package com.vinib.orderclient.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinib.orderclient.config.AppConfig;
import com.vinib.orderclient.model.OrderRequest;
import com.vinib.orderclient.model.OrderResponse;
import com.vinib.orderclient.model.OrderStatus;

import com.fasterxml.jackson.core.JsonProcessingException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

public class OrderService {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;

    // Timeout de conexão — evita bloquear indefinidamente se o backend não responder
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    public OrderService(AppConfig config) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.baseUrl = config.getApiBaseUrl();
    }

    /**
     * Envia novo pedido ao backend via POST /api/pedidos.
     * Lança ServiceException se servidor offline ou resposta inválida.
     */
    public OrderResponse sendOrder(OrderRequest request) throws ServiceException {
        try {
            String body = objectMapper.writeValueAsString(request);

            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/pedidos"))
                    .header("Content-Type", "application/json")
                    .timeout(REQUEST_TIMEOUT)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 400) {
                throw new ServiceException("Dados inválidos: " + extractErrorMessage(response.body()), false);
            }
            if (response.statusCode() != 202) {
                throw new ServiceException("Erro inesperado do servidor: HTTP " + response.statusCode(), true);
            }

            try {
                return objectMapper.readValue(response.body(), OrderResponse.class);
            } catch (JsonProcessingException e) {
                throw new ServiceException("Resposta do servidor em formato inesperado.", false, e);
            }

        } catch (java.net.http.HttpTimeoutException e) {
            throw new ServiceException("O servidor não respondeu no tempo esperado (timeout).", true, e);
        } catch (IOException e) {
            throw new ServiceException("Servidor offline ou inacessível. Verifique se o backend está rodando.", true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("Requisição interrompida.", false, e);
        }
    }

    /**
     * Consulta status de um pedido via GET /api/pedidos/status/{id}.
     * 404 = pedido não encontrado no backend (erro real, não estado transitório).
     */
    public OrderStatus getOrderStatus(UUID id) throws ServiceException {
        try {
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/pedidos/status/" + id))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 404) {
                throw new ServiceException("Pedido não encontrado no servidor: " + id, false);
            }
            if (response.statusCode() != 200) {
                throw new ServiceException("Erro ao consultar status: HTTP " + response.statusCode(), true);
            }

            try {
                return objectMapper.readValue(response.body(), OrderStatus.class);
            } catch (JsonProcessingException e) {
                throw new ServiceException("Resposta de status em formato inesperado.", false, e);
            }

        } catch (java.net.http.HttpTimeoutException e) {
            throw new ServiceException("Timeout ao consultar status do pedido.", true, e);
        } catch (IOException e) {
            throw new ServiceException("Backend inacessível ao consultar status.", true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("Consulta de status interrompida.", false, e);
        }
    }

    private String extractErrorMessage(String responseBody) {
        try {
            var node = objectMapper.readTree(responseBody);
            if (node.has("message")) return node.get("message").asText();
            if (node.has("error")) return node.get("error").asText();
        } catch (IOException ignored) {}
        // Body não é JSON (ex: HTML de proxy 502) — não expõe o conteúdo bruto
        return "Verifique os dados informados.";
    }

    /**
     * Exceção de serviço com flag de retentativa.
     * retryable=true  → falha transitória (offline, timeout, 5xx) — polling pode tentar novamente.
     * retryable=false → falha permanente (JSON inválido, 404) — retry não resolve, marca erro imediatamente.
     */
    public static class ServiceException extends Exception {
        private final boolean retryable;

        public ServiceException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public ServiceException(String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.retryable = retryable;
        }

        public boolean isRetryable() { return retryable; }
    }
}
