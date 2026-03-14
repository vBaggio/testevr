package com.vinib.orderclient.controller;

import com.vinib.orderclient.model.OrderStatus;
import com.vinib.orderclient.service.OrderService;
import com.vinib.orderclient.service.OrderService.ServiceException;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Polling periódico de status via javax.swing.Timer.
 *
 * Timer dispara na EDT, mas o HTTP roda em SwingWorker para não bloquear.
 * Atualiza a JTable apenas quando status muda para SUCESSO ou FALHA.
 */
public class StatusPollingWorker {

    private static final Logger log = Logger.getLogger(StatusPollingWorker.class.getName());

    private static final String STATUS_ENVIADO = "ENVIADO, AGUARDANDO PROCESSO";
    private static final String STATUS_RECEBIDO = "RECEBIDO";
    private static final int COL_ID = 0;
    private static final int COL_STATUS = 3;

    private final DefaultTableModel tableModel;
    private final OrderService orderService;
    private final Timer timer;

    public StatusPollingWorker(DefaultTableModel tableModel, OrderService orderService, int intervalMs) {
        this.tableModel = tableModel;
        this.orderService = orderService;

        /*
         * Timer do Swing: callback executa na EDT.
         * HTTP é delegado a SwingWorkers individuais por pedido.
         */
        this.timer = new Timer(intervalMs, e -> pollPendingOrders());
        this.timer.setInitialDelay(intervalMs);
    }

    public void start() {
        timer.start();
        log.info("Polling de status iniciado (intervalo: " + timer.getDelay() + "ms)");
    }

    public void stop() {
        timer.stop();
        log.info("Polling de status encerrado.");
    }

    /**
     * Chamado na EDT pelo Timer. Itera linhas pendentes e dispara
     * um SwingWorker por linha para consultar o backend em paralelo.
     */
    private void pollPendingOrders() {
        int rowCount = tableModel.getRowCount();
        for (int row = 0; row < rowCount; row++) {
            String status = (String) tableModel.getValueAt(row, COL_STATUS);
            if (!STATUS_ENVIADO.equals(status) && !STATUS_RECEBIDO.equals(status)) continue;

            String idStr = (String) tableModel.getValueAt(row, COL_ID);
            UUID orderId = UUID.fromString(idStr);
            final int targetRow = row;

            log.info("Consultando status do pedido: " + orderId);
            fetchStatusAsync(orderId, targetRow);
        }
    }

    /**
     * Consulta o status de um pedido em background e atualiza a tabela na EDT.
     */
    private void fetchStatusAsync(UUID orderId, int row) {
        new SwingWorker<OrderStatus, Void>() {
            @Override
            protected OrderStatus doInBackground() throws Exception {
                return orderService.getOrderStatus(orderId);
            }

            @Override
            protected void done() {
                try {
                    OrderStatus orderStatus = get();
                    if (orderStatus == null) {
                        // HTTP 404 — backend ainda não registrou o pedido, aguarda próximo ciclo
                        return;
                    }

                    String novoStatus = orderStatus.status();

                    if (row < tableModel.getRowCount()) {
                        tableModel.setValueAt(novoStatus, row, COL_STATUS);
                        log.info("Status atualizado — pedido " + orderId + ": " + novoStatus);
                        // "RECEBIDO" = backend confirmou recebimento, consumer ainda não processou
                        // polling continua até chegar "SUCESSO" ou "FALHA"
                    }
                } catch (Exception ex) {
                    // Backend offline durante polling — loga e continua sem travar a UI
                    Throwable cause = ex.getCause();
                    String msg = cause instanceof ServiceException ? cause.getMessage() : ex.getMessage();
                    log.warning("Falha no polling do pedido " + orderId + ": " + msg);
                }
            }
        }.execute();
    }
}
