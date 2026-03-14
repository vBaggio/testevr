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
                throw new ServiceException("Dados inválidos: " + extractErrorMessage(response.body()));
            }
            if (response.statusCode() != 202) {
                throw new ServiceException("Erro inesperado do servidor: HTTP " + response.statusCode());
            }

            try {
                return objectMapper.readValue(response.body(), OrderResponse.class);
            } catch (JsonProcessingException e) {
                throw new ServiceException("Resposta do servidor em formato inesperado.", e);
            }

        } catch (java.net.http.HttpTimeoutException e) {
            throw new ServiceException("O servidor não respondeu no tempo esperado (timeout).", e);
        } catch (IOException e) {
            throw new ServiceException("Servidor offline ou inacessível. Verifique se o backend está rodando.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("Requisição interrompida.", e);
        }
    }

    /**
     * Consulta status de um pedido via GET /api/pedidos/status/{id}.
     * Retorna null se o pedido ainda não foi processado (HTTP 404).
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
                // Pedido ainda sendo processado — status não disponível
                return null;
            }
            if (response.statusCode() != 200) {
                throw new ServiceException("Erro ao consultar status: HTTP " + response.statusCode());
            }

            try {
                return objectMapper.readValue(response.body(), OrderStatus.class);
            } catch (JsonProcessingException e) {
                throw new ServiceException("Resposta de status em formato inesperado.", e);
            }

        } catch (java.net.http.HttpTimeoutException e) {
            throw new ServiceException("Timeout ao consultar status do pedido.", e);
        } catch (IOException e) {
            throw new ServiceException("Backend inacessível ao consultar status.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("Consulta de status interrompida.", e);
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

    /** Exceção de serviço — erros HTTP ou de conectividade, sempre com mensagem amigável. */
    public static class ServiceException extends Exception {
        public ServiceException(String message) { super(message); }
        public ServiceException(String message, Throwable cause) { super(message, cause); }
    }
}
