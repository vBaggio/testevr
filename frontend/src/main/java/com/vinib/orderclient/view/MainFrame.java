package com.vinib.orderclient.view;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

public class MainFrame extends JFrame {

    private final JTextField productField = new JTextField(20);
    private final JTextField quantityField = new JTextField(5);
    private final JButton sendButton = new JButton("Enviar Pedido");
    private final DefaultTableModel tableModel;
    private final JTable ordersTable;

    public MainFrame() {
        super("Sistema de Pedidos");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(700, 500);
        setLocationRelativeTo(null);

        tableModel = new DefaultTableModel(new String[]{"ID", "Produto", "Quantidade", "Status"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        ordersTable = new JTable(tableModel);
        ordersTable.getColumnModel().getColumn(0).setPreferredWidth(250);
        ordersTable.getColumnModel().getColumn(1).setPreferredWidth(150);
        ordersTable.getColumnModel().getColumn(2).setPreferredWidth(80);
        ordersTable.getColumnModel().getColumn(3).setPreferredWidth(150);

        setLayout(new BorderLayout(10, 10));
        add(buildFormPanel(), BorderLayout.NORTH);
        add(new JScrollPane(ordersTable), BorderLayout.CENTER);

        setVisible(true);
    }

    private JPanel buildFormPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Novo Pedido"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0;
        panel.add(new JLabel("Produto:"), gbc);
        gbc.gridx = 1;
        panel.add(productField, gbc);

        gbc.gridx = 0; gbc.gridy = 1;
        panel.add(new JLabel("Quantidade:"), gbc);
        gbc.gridx = 1;
        panel.add(quantityField, gbc);

        gbc.gridx = 1; gbc.gridy = 2;
        gbc.anchor = GridBagConstraints.EAST;
        panel.add(sendButton, gbc);

        return panel;
    }

    // --- Getters para o Controller ---

    public JButton getSendButton() {
        return sendButton;
    }

    public String getProductInput() {
        return productField.getText().trim();
    }

    public String getQuantityInput() {
        return quantityField.getText().trim();
    }

    public void clearForm() {
        productField.setText("");
        quantityField.setText("");
    }

    public DefaultTableModel getTableModel() {
        return tableModel;
    }

    public JTable getOrdersTable() {
        return ordersTable;
    }

    public void setSendButtonEnabled(boolean enabled) {
        sendButton.setEnabled(enabled);
    }

    public void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Erro", JOptionPane.ERROR_MESSAGE);
    }
}
