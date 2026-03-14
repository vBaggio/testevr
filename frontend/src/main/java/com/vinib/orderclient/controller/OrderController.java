package com.vinib.orderclient.controller;

import com.vinib.orderclient.config.AppConfig;
import com.vinib.orderclient.model.OrderRequest;
import com.vinib.orderclient.model.OrderResponse;
import com.vinib.orderclient.service.OrderService;
import com.vinib.orderclient.service.OrderService.ServiceException;
import com.vinib.orderclient.view.MainFrame;

import javax.swing.*;

public class OrderController {

    private final MainFrame view;
    private final OrderService orderService;
    private final StatusPollingWorker pollingWorker;

    public OrderController(MainFrame view, OrderService orderService, AppConfig config) {
        this.view = view;
        this.orderService = orderService;
        this.pollingWorker = new StatusPollingWorker(
                view.getTableModel(),
                orderService,
                config.getPollingIntervalMs()
        );
        bindEvents();
        pollingWorker.start();
    }

    private void bindEvents() {
        view.getSendButton().addActionListener(e -> onSendOrder());
    }

    private void onSendOrder() {
        String product = view.getProductInput();
        String quantityText = view.getQuantityInput();

        // Validação client-side antes de ir ao backend
        if (product.isEmpty()) {
            view.showError("O campo Produto não pode ser vazio.");
            return;
        }

        int quantity;
        try {
            quantity = Integer.parseInt(quantityText);
            if (quantity <= 0) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            view.showError("Quantidade deve ser um número inteiro maior que zero.");
            return;
        }

        OrderRequest request = new OrderRequest(product, quantity);

        // Desabilita botão durante a requisição para evitar duplo-envio
        view.setSendButtonEnabled(false);

        /*
         * SwingWorker obrigatório: chamada HTTP não pode ocorrer na EDT.
         * doInBackground() → thread separada (HTTP)
         * done() → EDT automática (atualiza tabela)
         */
        new SwingWorker<OrderResponse, Void>() {
            @Override
            protected OrderResponse doInBackground() throws Exception {
                return orderService.sendOrder(request);
            }

            @Override
            protected void done() {
                view.setSendButtonEnabled(true);
                try {
                    OrderResponse response = get();
                    view.getTableModel().addRow(new Object[]{
                            response.id().toString(),
                            product,
                            quantity,
                            "ENVIADO, AGUARDANDO PROCESSO"
                    });
                    view.clearForm();
                } catch (Exception ex) {
                    String msg = ex.getCause() instanceof ServiceException
                            ? ex.getCause().getMessage()
                            : "Erro inesperado ao enviar pedido.";
                    view.showError(msg);
                }
            }
        }.execute();
    }
}
