package com.kymissis.threeduino;

import com.dauphine.ccm.Utils;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.HexFormat;
import java.util.function.Consumer;

public class CartridgeDownloaderApp extends JFrame {
    private static final long SMDH_MAGIC = 0x534D4448L;
    private static final int SMDH_NAME_BYTES = 0x80;
    private static final int SMDH_LOCALE_SIZE = 0x200;
    private static final int SMDH_ICON_OFFSET = 0x1C40;
    private static final int SMDH_ICON_BYTES = 48 * 48 * 2;
    private static final int SMDH_IMAGE_END = SMDH_ICON_OFFSET + SMDH_ICON_BYTES;

    private final JComboBox<String> portBox = new JComboBox<>();
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton connectButton = new JButton("Connect");
    private final JButton readButton = new JButton("Read Cartridge");
    private final JButton browseButton = new JButton("Browse...");
    private final JTextField outputField = new JTextField(
            Path.of(System.getProperty("user.home"), "cartridge.3ds").toString(), 28);
    private final JProgressBar progress = new JProgressBar(0, 1000);
    private final JLabel transferStatus = new JLabel("Ready");
    private final JLabel nameLabel = new JLabel("Name: -");
    private final JLabel titleIdLabel = new JLabel("Title ID: -");
    private final JLabel productLabel = new JLabel("Product: -");
    private final JLabel sizeLabel = new JLabel("Size: -");
    private final JLabel iconLabel = new JLabel();
    private final JTextArea log = new JTextArea(8, 40);
    private CartridgeSerial serial;

    public CartridgeDownloaderApp() {
        super("3DS Cartridge Downloader");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(900, 560);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        JPanel controls = new JPanel(new GridLayout(2, 1, 4, 4));
        JPanel connectionControls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        connectionControls.add(new JLabel("USB device"));
        connectionControls.add(portBox);
        connectionControls.add(refreshButton);
        connectionControls.add(connectButton);
        JPanel outputControls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        outputControls.add(new JLabel("Output file"));
        outputControls.add(outputField);
        outputControls.add(browseButton);
        outputControls.add(readButton);
        controls.add(connectionControls);
        controls.add(outputControls);

        JPanel metadata = new JPanel();
        metadata.setLayout(new BoxLayout(metadata, BoxLayout.Y_AXIS));
        iconLabel.setPreferredSize(new Dimension(96, 96));
        iconLabel.setBorder(BorderFactory.createEtchedBorder());
        iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
        iconLabel.setText("Waiting for icon");
        metadata.add(iconLabel);
        metadata.add(nameLabel);
        metadata.add(titleIdLabel);
        metadata.add(productLabel);
        metadata.add(sizeLabel);

        progress.setStringPainted(true);
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.add(metadata, BorderLayout.WEST);
        JPanel progressPanel = new JPanel(new BorderLayout(4, 4));
        progressPanel.add(progress, BorderLayout.CENTER);
        progressPanel.add(transferStatus, BorderLayout.SOUTH);
        center.add(progressPanel, BorderLayout.CENTER);

        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        center.add(new JScrollPane(log), BorderLayout.SOUTH);

        add(controls, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);

        refreshPorts();
        refreshButton.addActionListener(e -> refreshPorts());
        connectButton.addActionListener(e -> connect());
        readButton.addActionListener(e -> startRead());
        browseButton.addActionListener(e -> chooseOutput());
        readButton.setEnabled(false);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent event) {
                closeConnection();
            }
        });
    }

    private void refreshPorts() {
        String selected = (String) portBox.getSelectedItem();
        portBox.removeAllItems();
        for (String name : CartridgeSerial.availablePorts()) {
            portBox.addItem(name);
        }
        if (selected != null) {
            portBox.setSelectedItem(selected);
        }
    }

    private void log(String message) {
        SwingUtilities.invokeLater(() -> {
            log.append(message + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }

    private void connect() {
        if (serial != null) {
            closeConnection();
            log("Disconnected");
            return;
        }
        String port = (String) portBox.getSelectedItem();
        if (port == null || port.isBlank()) {
            log("No serial port selected");
            return;
        }
        try {
            serial = new CartridgeSerial(port);
            serial.open();
            connectButton.setText("Disconnect");
            readButton.setEnabled(true);
            log("Connected to " + port);
        } catch (Exception ex) {
            closeConnection();
            log("Connection error: " + ex.getMessage());
        }
    }

    private void closeConnection() {
        if (serial != null) {
            serial.close();
            serial = null;
        }
        connectButton.setText("Connect");
        readButton.setEnabled(false);
    }

    private void chooseOutput() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose cartridge image output");
        try {
            chooser.setSelectedFile(Path.of(outputField.getText().trim()).toFile());
        } catch (RuntimeException ex) {
            log("Invalid output path: " + ex.getMessage());
            return;
        }
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            outputField.setText(chooser.getSelectedFile().toPath().toString());
        }
    }

    private void startRead() {
        if (serial == null) {
            log("Connect to a cartridge before starting a read");
            return;
        }
        Path output;
        try {
            output = Path.of(outputField.getText().trim());
        } catch (RuntimeException ex) {
            log("Invalid output path: " + ex.getMessage());
            return;
        }
        if (output.toString().isBlank()) {
            log("Choose an output file before starting");
            return;
        }
        boolean shouldResume = true;
        if (Files.exists(output)) {
            Object[] choices = {"Resume", "Restart", "Cancel"};
            int choice = JOptionPane.showOptionDialog(
                    this,
                    "This output file already exists.",
                    "Existing cartridge image",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null,
                    choices,
                    choices[0]);
            if (choice == 2 || choice == JOptionPane.CLOSED_OPTION) {
                return;
            }
            shouldResume = choice == 0;
        }
        boolean resume = shouldResume;

        setReadControlsEnabled(false);
        readButton.setEnabled(false);
        new SwingWorker<Void, ProgressUpdate>() {
            @Override
            protected Void doInBackground() throws Exception {
                readAndDownload(output, resume, update -> publish(update));
                return null;
            }

            @Override
            protected void process(List<ProgressUpdate> chunks) {
                ProgressUpdate update = chunks.get(chunks.size() - 1);
                progress.setValue(update.percentTenths());
                progress.setString(String.format("%.1f%%", update.percentTenths() / 10.0));
                transferStatus.setText(update.status());
            }

            @Override
            protected void done() {
                setReadControlsEnabled(true);
                readButton.setEnabled(serial != null);
                try {
                    get();
                    log("Download complete");
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    log("Read error: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void setReadControlsEnabled(boolean enabled) {
        portBox.setEnabled(enabled);
        refreshButton.setEnabled(enabled);
        connectButton.setEnabled(enabled);
        browseButton.setEnabled(enabled);
        outputField.setEnabled(enabled);
    }

    private record ProgressUpdate(int percentTenths, String status) {}

    private void readAndDownload(
            Path output,
            boolean resume,
            Consumer<ProgressUpdate> progressUpdates) throws Exception {
        log("Sending cartridge reset and identification sequence");
        log("Running ROM handshake");
        RomHandshake.Result result = RomHandshake.perform(serial);
        byte[] initialData = result.initialData();
        long cartridgeSize = CartridgeCli.ncsdImageSizeBytes(result.romBlock());
        long firstPartitionOffset =
                CartridgeCli.ncsdFirstPartitionOffsetBytes(result.romBlock());

        updateMetadata(initialData, cartridgeSize);

        SmdhMetadataScanner metadataScanner = new SmdhMetadataScanner(
                name -> {
                    SwingUtilities.invokeLater(() -> nameLabel.setText("Name: " + name));
                    log("Cartridge name ready: " + name);
                },
                publisher -> SwingUtilities.invokeLater(
                        () -> productLabel.setText("Publisher: " + publisher)),
                icon -> {
                    SwingUtilities.invokeLater(() -> {
                        iconLabel.setText("");
                        iconLabel.setIcon(new ImageIcon(icon));
                    });
                    log("Cartridge icon ready");
                });
        CartridgeCli.ResumeState resumeState = CartridgeCli.prepareResume(
                serial, output, resume, result, cartridgeSize, firstPartitionOffset);
        result = resumeState.handshake();
        if (resumeState.discardedBytes() > 0) {
            log("Discarded " + resumeState.discardedBytes() +
                    " incomplete or invalid trailing bytes");
        }
        long offset = resumeState.offset();
        if (offset > 0) {
            log("Resuming at ROM offset 0x" + Long.toHexString(offset).toUpperCase());
            scanExistingForMetadata(output, offset, metadataScanner);
        }

        long startingOffset = offset;
        long startedAt = System.nanoTime();
        long lastLoggedMiB = offset / (1024 * 1024);
        StandardOpenOption outputMode =
                resume ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING;
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(
                output, StandardOpenOption.CREATE, StandardOpenOption.WRITE, outputMode))) {
            long remaining = cartridgeSize - offset;
            if (offset == 0) {
                log("Reading first ROM block at address 0");
                byte[] firstBlock = result.romBlock();
                writeAndScan(out, metadataScanner, firstBlock, 512);
                offset = 512;
                remaining -= 512;
            }
            progressUpdates.accept(progressUpdate(
                    offset, cartridgeSize, startingOffset, startedAt));

            while (remaining > 0) {
                if (offset == 0x1000) {
                    byte[] liveInitialData = CartridgeCli.liveInitialDataBlock(result);
                    writeAndScan(out, metadataScanner, liveInitialData, liveInitialData.length);
                    offset += liveInitialData.length;
                    remaining -= liveInitialData.length;
                } else if (offset >= 0x1200 && offset < firstPartitionOffset) {
                    int count = (int) Math.min(512, firstPartitionOffset - offset);
                    byte[] reserved = new byte[count];
                    writeAndScan(out, metadataScanner, reserved, reserved.length);
                    offset += count;
                    remaining -= count;
                } else {
                    CartridgeCli.RomBlockRead block =
                            CartridgeCli.readVerifiedRomBlock(
                                    serial, result, offset, this::log);
                    result = block.handshake();
                    byte[] decrypted = block.plaintext();
                    int count = (int) Math.min(512, remaining);
                    writeAndScan(out, metadataScanner, decrypted, count);
                    offset += count;
                    remaining -= count;
                }

                progressUpdates.accept(progressUpdate(
                        offset, cartridgeSize, startingOffset, startedAt));
                long completedMiB = offset / (1024 * 1024);
                if (completedMiB > lastLoggedMiB) {
                    log(String.format("Downloaded %d / %d MiB",
                            completedMiB, cartridgeSize / (1024 * 1024)));
                    lastLoggedMiB = completedMiB;
                }
            }
        }
        log("Saved " + output);
        if (!metadataScanner.found()) {
            log("SMDH name and icon were not found in the downloaded data");
        } else {
            if (!metadataScanner.nameReady()) {
                log("Cartridge title was not available in the SMDH data");
            }
            if (!metadataScanner.iconReady()) {
                log("Cartridge icon data was incomplete");
            }
        }
    }

    private void scanExistingForMetadata(
            Path output,
            long length,
            SmdhMetadataScanner scanner) throws IOException {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(output))) {
            byte[] buffer = new byte[16 * 1024];
            long remaining = length;
            while (remaining > 0 && !(scanner.nameReady() && scanner.iconReady())) {
                int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (count < 0) {
                    break;
                }
                scanner.accept(buffer, count);
                remaining -= count;
            }
        }
    }

    private void writeAndScan(
            OutputStream out,
            SmdhMetadataScanner scanner,
            byte[] data,
            int length) throws IOException {
        out.write(data, 0, length);
        scanner.accept(data, length);
    }

    private static ProgressUpdate progressUpdate(
            long completed,
            long total,
            long startingOffset,
            long startedAt) {
        int percentTenths = (int) Math.min(1000, completed * 1000 / total);
        double elapsedSeconds = Math.max(0.001, (System.nanoTime() - startedAt) / 1_000_000_000.0);
        double mebibytesPerSecond =
                (completed - startingOffset) / (1024.0 * 1024.0) / elapsedSeconds;
        long remainingSeconds = mebibytesPerSecond > 0
                ? (long) ((total - completed) / (mebibytesPerSecond * 1024.0 * 1024.0))
                : 0;
        return new ProgressUpdate(
                percentTenths,
                String.format("%.2f MiB/s | ETA %s",
                        mebibytesPerSecond, formatDuration(remainingSeconds)));
    }

    private static String formatDuration(long seconds) {
        long hours = seconds / 3600;
        long minutes = seconds % 3600 / 60;
        long remainingSeconds = seconds % 60;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, remainingSeconds)
                : String.format("%02d:%02d", minutes, remainingSeconds);
    }

    static final class SmdhMetadataScanner {
        private long rollingMagic;
        private byte[] smdh;
        private int capturedBytes;
        private String displayedName;
        private String displayedPublisher;
        private boolean iconReady;
        private final Consumer<String> nameReadyCallback;
        private final Consumer<String> publisherReadyCallback;
        private final Consumer<BufferedImage> iconReadyCallback;

        SmdhMetadataScanner(
                Consumer<String> nameReadyCallback,
                Consumer<String> publisherReadyCallback,
                Consumer<BufferedImage> iconReadyCallback) {
            this.nameReadyCallback = nameReadyCallback;
            this.publisherReadyCallback = publisherReadyCallback;
            this.iconReadyCallback = iconReadyCallback;
        }

        void accept(byte[] bytes, int length) {
            for (int i = 0; i < length; i++) {
                int value = bytes[i] & 0xFF;
                if (smdh == null) {
                    rollingMagic = ((rollingMagic << 8) | value) & 0xFFFFFFFFL;
                    if (rollingMagic == SMDH_MAGIC) {
                        smdh = new byte[SMDH_IMAGE_END];
                        smdh[0] = 'S';
                        smdh[1] = 'M';
                        smdh[2] = 'D';
                        smdh[3] = 'H';
                        capturedBytes = 4;
                    }
                    continue;
                }

                if (capturedBytes < smdh.length) {
                    smdh[capturedBytes++] = bytes[i];
                }
            }

            if (smdh != null) {
                updateReadyText();
                if (!iconReady && capturedBytes >= SMDH_IMAGE_END) {
                    BufferedImage icon = rgb565Icon(smdh, SMDH_ICON_OFFSET, 48);
                    if (icon != null) {
                        iconReady = true;
                        iconReadyCallback.accept(icon);
                    }
                }
            }
        }

        private void updateReadyText() {
            String name = localizedSmdhText(smdh, capturedBytes, false);
            if (!name.isBlank() && !name.equals(displayedName)) {
                displayedName = name;
                nameReadyCallback.accept(name);
            }

            String publisher = localizedSmdhText(smdh, capturedBytes, true);
            if (!publisher.isBlank() && !publisher.equals(displayedPublisher)) {
                displayedPublisher = publisher;
                publisherReadyCallback.accept(publisher);
            }
        }

        boolean found() {
            return smdh != null;
        }

        boolean nameReady() {
            return displayedName != null;
        }

        boolean iconReady() {
            return iconReady;
        }
    }

    private static String localizedSmdhText(byte[] smdh, int availableBytes, boolean publisher) {
        for (int locale = 0; locale < 16; locale++) {
            int index = locale == 1 ? 0 : locale == 0 ? 1 : locale;
            int localeOffset = 0x08 + index * SMDH_LOCALE_SIZE;
            int textOffset = localeOffset + (publisher ? 0x180 : 0);
            if (availableBytes < textOffset + SMDH_NAME_BYTES) {
                continue;
            }
            String text = utf16(smdh, textOffset, SMDH_NAME_BYTES);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static String utf16(byte[] data, int offset, int maxBytes) {
        int length = Math.min(maxBytes, data.length - offset);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < length; i += 2) {
            char c = (char) ((data[offset + i] & 0xff) | ((data[offset + i + 1] & 0xff) << 8));
            if (c == 0) break;
            sb.append(c);
        }
        return sb.toString();
    }

    private static BufferedImage rgb565Icon(byte[] data, int offset, int size) {
        if (offset + size * size * 2 > data.length) return null;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        int index = offset;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int value = (data[index++] & 0xff) | ((data[index++] & 0xff) << 8);
                int r = ((value >> 11) & 0x1f) * 255 / 31;
                int g = ((value >> 5) & 0x3f) * 255 / 63;
                int b = (value & 0x1f) * 255 / 31;
                image.setRGB(x, y, (0xff << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return image;
    }

    private void updateMetadata(byte[] initialData, long size) {
        String titleId = initialData.length >= 0x10
                ? hexLittleEndian(initialData, 0x00, 4)
                : "-";
        String product = initialData.length >= 0x150
                ? ascii(initialData, 0x150, 10)
                : "CTR-P-AMKE";

        SwingUtilities.invokeLater(() -> {
            titleIdLabel.setText("Title ID: " + titleId);
            productLabel.setText("Product: " + product);
            sizeLabel.setText("Size: " + formatSize(size));
            nameLabel.setText("Name: Cartridge " + titleId);
        });
    }

    private static String toHex(byte[] data) {
        return HexFormat.of().formatHex(data).toUpperCase();
    }

    private static String ascii(byte[] data, int offset, int length) {
        int end = Math.min(data.length, offset + length);
        StringBuilder sb = new StringBuilder();
        for (int i = offset; i < end; i++) {
            if (data[i] == 0) break;
            sb.append((char) data[i]);
        }
        return sb.toString();
    }

    private static String hexLittleEndian(byte[] data, int offset, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = offset + length - 1; i >= offset; i--) {
            sb.append(String.format("%02X", data[i] & 0xff));
        }
        return sb.toString();
    }

    private static String formatSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) {
            return String.format("%.2f GiB", bytes / (1024.0 * 1024 * 1024));
        }
        return String.format("%.1f MiB", bytes / (1024.0 * 1024));
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            CartridgeDownloaderApp app = new CartridgeDownloaderApp();
            if (args.length > 0) {
                app.portBox.setSelectedItem(args[0]);
            }
            app.setVisible(true);
        });
    }
}
