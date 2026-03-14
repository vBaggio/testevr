package com.vinib.orderclient;

import com.vinib.orderclient.config.AppConfig;
import com.vinib.orderclient.controller.OrderController;
import com.vinib.orderclient.service.OrderService;
import com.vinib.orderclient.view.MainFrame;

import javax.swing.*;

public class Main {

    public static void main(String[] args) {
        AppConfig config = new AppConfig();
        OrderService orderService = new OrderService(config);

        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            new OrderController(frame, orderService, config);
        });
    }
}
